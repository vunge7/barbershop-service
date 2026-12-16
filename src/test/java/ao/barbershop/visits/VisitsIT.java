package ao.barbershop.visits;

import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditLog;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.tenant.TenantContext;
import ao.barbershop.support.ApiTest;
import ao.barbershop.support.InMemoryReceiptStorage;
import ao.barbershop.support.TenantFixture;
import ao.barbershop.support.TestPeriodLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static ao.barbershop.support.TestUsers.managerA;
import static ao.barbershop.support.TestUsers.managerB;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VisitsIT extends ApiTest {

    @Autowired
    TestPeriodLock periodLock;
    @Autowired
    AuditService auditService;
    @Autowired
    InMemoryReceiptStorage storage;

    TenantFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = fixture();
    }

    private String visit(String professionalId, String visitedAt, String... serviceIds) {
        String services = String.join("\",\"", serviceIds);
        return """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CASH","visitedAt":"%s"}"""
                .formatted(professionalId, services, visitedAt);
    }

    private String create(RequestPostProcessor user, String body) throws Exception {
        return read(postJson("/api/v1/visits", user, body).andExpect(status().isCreated()), "$.id");
    }

    @Test
    void totalIsTheSumOfServicePricesCopiedAtTheTime() throws Exception {
        String id = read(postJson("/api/v1/visits", f.cashier(), """
                {"professionalId":"%s","serviceIds":["%s","%s"],"paymentMethod":"MULTICAIXA_EXPRESS",
                 "visitedAt":"2026-03-10T10:00:00+01:00","customerName":"Manuel","customerPhone":"923111222"}"""
                .formatted(f.professional1Id(), f.haircutId(), f.beardId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value("5000.00"))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].serviceName").value("Corte"))
                .andExpect(jsonPath("$.items[0].price").value("3000.00"))
                .andExpect(jsonPath("$.customerName").value("Manuel"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.visitedAt").value("2026-03-10T10:00:00+01:00")), "$.id");

        // O preço muda no catálogo: o atendimento já registado mantém o preço antigo
        putJson("/api/v1/services/" + f.haircutId(), f.manager(), "{\"name\":\"Corte\",\"price\":\"3500.00\"}")
                .andExpect(status().isOk());
        getJson("/api/v1/visits/" + id, f.manager()).andExpect(jsonPath("$.total").value("5000.00"));

        // Na alteração, o corte mantém o preço original e o serviço novo copia o preço actual
        putJson("/api/v1/visits/" + id, f.manager(), visit(f.professional1Id(), "2026-03-10T10:00:00+01:00",
                f.haircutId(), f.haircutId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value("6500.00"));

        List<AuditLog> history = TenantContext.callAs(f.tenantId(),
                () -> auditService.history("Visit", UUID.fromString(id)));
        assertThat(history).extracting(AuditLog::getAction).containsExactly(AuditAction.CREATE, AuditAction.UPDATE);
    }

    @Test
    void visitShowsTheUserWhoRegisteredIt() throws Exception {
        var me = getJson("/api/v1/me", f.cashier()).andExpect(status().isOk());
        String cashierId = read(me, "$.id");
        String cashierName = read(me, "$.name");

        String id = read(postJson("/api/v1/visits", f.cashier(),
                visit(f.professional1Id(), "2026-05-10T10:00:00+01:00", f.haircutId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value(cashierId))
                .andExpect(jsonPath("$.createdByName").value(cashierName)), "$.id");

        // A alteração por outro utilizador não muda quem registou
        putJson("/api/v1/visits/" + id, f.manager(), visit(f.professional1Id(), "2026-05-10T10:00:00+01:00",
                f.beardId()))
                .andExpect(status().isOk());
        getJson("/api/v1/visits?from=2026-05-10&to=2026-05-10", f.manager())
                .andExpect(jsonPath("$[0].createdBy").value(cashierId))
                .andExpect(jsonPath("$[0].createdByName").value(cashierName));
    }

    @Test
    void sameCustomerPhoneReusesCustomer() throws Exception {
        String body = """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CARD",
                 "visitedAt":"2026-03-11T10:00:00+01:00","customerName":"Rosa","customerPhone":"924000000"}"""
                .formatted(f.professional1Id(), f.beardId());
        String first = read(postJson("/api/v1/visits", f.cashier(), body), "$.customerId");
        String second = read(postJson("/api/v1/visits", f.cashier(), body), "$.customerId");
        assertThat(second).isEqualTo(first);
        getJson("/api/v1/customers?q=Ros", f.cashier()).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void visitNeedsAtLeastOneServiceAndAnActiveProfessional() throws Exception {
        postJson("/api/v1/visits", f.cashier(), """
                {"professionalId":"%s","serviceIds":[],"paymentMethod":"CASH"}""".formatted(f.professional1Id()))
                .andExpect(status().isBadRequest());
        putJson("/api/v1/professionals/" + f.professional2Id(), f.manager(), "{\"name\":\"Profissional Dois\",\"active\":false}");
        postJson("/api/v1/visits", f.cashier(), visit(f.professional2Id(), "2026-03-12T10:00:00+01:00", f.haircutId()))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void voidingKeepsTheVisitRequiresAReasonAndIsAudited() throws Exception {
        String id = create(f.cashier(), visit(f.professional1Id(), "2026-04-02T09:00:00+01:00", f.haircutId()));

        postJson("/api/v1/visits/" + id + "/void", f.manager(), "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        postJson("/api/v1/visits/" + id + "/void", f.cashier(), "{\"reason\":\"Erro\"}").andExpect(status().isForbidden());
        postJson("/api/v1/visits/" + id + "/void", f.manager(), "{\"reason\":\"Registado em duplicado\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOIDED"))
                .andExpect(jsonPath("$.voidReason").value("Registado em duplicado"));

        // Continua a existir, não conta para a receita e não pode ser alterado nem anulado de novo
        getJson("/api/v1/visits?from=2026-04-01&to=2026-04-30", f.manager()).andExpect(jsonPath("$", hasSize(1)));
        getJson("/api/v1/visits?from=2026-04-01&to=2026-04-30&status=COMPLETED", f.manager())
                .andExpect(jsonPath("$", hasSize(0)));
        getJson("/api/v1/visits/summary?period=2026-04", f.manager()).andExpect(jsonPath("$.total").value("0.00"));
        putJson("/api/v1/visits/" + id, f.manager(), visit(f.professional1Id(), "2026-04-02T09:00:00+01:00", f.beardId()))
                .andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/visits/" + id + "/void", f.manager(), "{\"reason\":\"De novo\"}")
                .andExpect(status().isUnprocessableEntity());

        List<AuditLog> history = TenantContext.callAs(f.tenantId(),
                () -> auditService.history("Visit", UUID.fromString(id)));
        assertThat(history).extracting(AuditLog::getAction).containsExactly(AuditAction.CREATE, AuditAction.VOID);
        assertThat(history.get(1).getAfter()).contains("Registado em duplicado");
    }

    @Test
    void closedPeriodBlocksCreatingChangingAndVoiding() throws Exception {
        String id = create(f.cashier(), visit(f.professional1Id(), "2026-05-20T15:00:00+01:00", f.haircutId()));
        periodLock.close(f.tenantId(), YearMonth.of(2026, 5));

        postJson("/api/v1/visits", f.cashier(), visit(f.professional1Id(), "2026-05-21T10:00:00+01:00", f.haircutId()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("2026-05 já está fechado")));
        putJson("/api/v1/visits/" + id, f.manager(), visit(f.professional1Id(), "2026-05-20T15:00:00+01:00", f.beardId()))
                .andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/visits/" + id + "/void", f.manager(), "{\"reason\":\"Tarde demais\"}")
                .andExpect(status().isUnprocessableEntity());
        // Também não se pode mover um atendimento de um mês aberto para o mês fechado
        String june = create(f.cashier(), visit(f.professional1Id(), "2026-06-01T10:00:00+01:00", f.haircutId()));
        putJson("/api/v1/visits/" + june, f.manager(), visit(f.professional1Id(), "2026-05-31T10:00:00+01:00", f.haircutId()))
                .andExpect(status().isUnprocessableEntity());
        // O período é calculado no fuso de Luanda: 31/05 23:30 em Luanda ainda é Maio
        postJson("/api/v1/visits", f.cashier(), visit(f.professional1Id(), "2026-05-31T22:30:00Z", f.haircutId()))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void professionalSeesOnlyOwnVisitsAndAmounts() throws Exception {
        String own = create(f.cashier(), visit(f.professional1Id(), "2026-07-03T10:00:00+01:00", f.haircutId(), f.beardId()));
        String other = create(f.cashier(), visit(f.professional2Id(), "2026-07-03T11:00:00+01:00", f.haircutId()));

        getJson("/api/v1/visits?from=2026-07-01&to=2026-07-31", f.professionalUser())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(own));
        // Mesmo pedindo o filtro de outro profissional, só recebe os seus
        getJson("/api/v1/visits?from=2026-07-01&to=2026-07-31&professionalId=" + f.professional2Id(), f.professionalUser())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(own));
        getJson("/api/v1/visits/" + other, f.professionalUser()).andExpect(status().isNotFound());

        getJson("/api/v1/visits/summary?period=2026-07", f.professionalUser())
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0].total").value("5000.00"))
                .andExpect(jsonPath("$.total").doesNotExist());
        postJson("/api/v1/visits", f.professionalUser(), visit(f.professional1Id(), "2026-07-04T10:00:00+01:00", f.haircutId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void monthSummaryPerProfessionalWithEstimatedShare() throws Exception {
        create(f.cashier(), visit(f.professional1Id(), "2026-08-01T00:30:00+01:00", f.haircutId(), f.beardId()));
        create(f.cashier(), visit(f.professional1Id(), "2026-08-15T10:00:00+01:00", f.haircutId()));
        create(f.cashier(), visit(f.professional2Id(), "2026-08-31T23:00:00+01:00", f.beardId()));
        create(f.cashier(), visit(f.professional2Id(), "2026-09-01T00:10:00+01:00", f.beardId()));

        // Sem regras de divisão no tenant novo: estimativa com os 40% por omissão
        getJson("/api/v1/visits/summary?period=2026-08", f.manager())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professionalsRate").value("40.00"))
                .andExpect(jsonPath("$.total").value("10000.00"))
                .andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0].professionalId").value(f.professional1Id()))
                .andExpect(jsonPath("$.rows[0].visits").value(2))
                .andExpect(jsonPath("$.rows[0].total").value("8000.00"))
                .andExpect(jsonPath("$.rows[0].estimatedShare").value("3200.00"))
                .andExpect(jsonPath("$.rows[1].total").value("2000.00"))
                .andExpect(jsonPath("$.rows[1].estimatedShare").value("800.00"));
    }

    @Test
    void summaryUsesTheProfessionalsRateFromSplitRules() throws Exception {
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"50"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"EXPENSES","percentage":"10"}]}""".formatted(f.partner1Id(), f.partner2Id()))
                .andExpect(status().isCreated());
        create(f.cashier(), visit(f.professional1Id(), "2026-10-05T10:00:00+01:00", f.haircutId()));
        getJson("/api/v1/visits/summary?period=2026-10", f.manager())
                .andExpect(jsonPath("$.professionalsRate").value("50.00"))
                .andExpect(jsonPath("$.rows[0].estimatedShare").value("1500.00"));
    }

    @Test
    void summaryUsesTheProfessionalsOwnRate() throws Exception {
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"50"},
                  {"destination":"PROFESSIONALS","professionalId":"%s","percentage":"60"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"EXPENSES","percentage":"10"}]}"""
                .formatted(f.professional1Id(), f.partner1Id(), f.partner2Id()))
                .andExpect(status().isCreated());
        create(f.cashier(), visit(f.professional1Id(), "2026-10-05T10:00:00+01:00", f.haircutId()));
        create(f.cashier(), visit(f.professional2Id(), "2026-10-06T10:00:00+01:00", f.haircutId()));
        getJson("/api/v1/visits/summary?period=2026-10", f.manager())
                .andExpect(jsonPath("$.professionalsRate").value("50.00"))
                .andExpect(jsonPath("$.rows[?(@.professionalId == '%s')].rate".formatted(f.professional1Id())).value("60.00"))
                .andExpect(jsonPath("$.rows[?(@.professionalId == '%s')].estimatedShare".formatted(f.professional1Id())).value("1800.00"))
                .andExpect(jsonPath("$.rows[?(@.professionalId == '%s')].estimatedShare".formatted(f.professional2Id())).value("1500.00"));
    }

    @Test
    void incomeByPaymentMethodCountsOnlyCompletedVisitsInTheRange() throws Exception {
        String paid = """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"%s","visitedAt":"%s"}""";
        create(f.cashier(), paid.formatted(f.professional1Id(), f.haircutId(), "CASH", "2026-11-03T09:00:00+01:00"));
        create(f.cashier(), paid.formatted(f.professional2Id(), f.beardId(), "CASH", "2026-11-03T10:00:00+01:00"));
        create(f.cashier(), paid.formatted(f.professional1Id(), f.haircutId(), "MULTICAIXA_EXPRESS", "2026-11-03T11:00:00+01:00"));
        String voided = create(f.cashier(), paid.formatted(f.professional1Id(), f.haircutId(), "CARD", "2026-11-03T12:00:00+01:00"));
        postJson("/api/v1/visits/" + voided + "/void", f.manager(), "{\"reason\":\"Erro\"}").andExpect(status().isOk());
        create(f.cashier(), paid.formatted(f.professional1Id(), f.haircutId(), "CARD", "2026-11-04T09:00:00+01:00"));

        getJson("/api/v1/visits/by-payment-method?from=2026-11-03&to=2026-11-03", f.cashier())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value("8000.00"))
                .andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0].paymentMethod").value("CASH"))
                .andExpect(jsonPath("$.rows[0].visits").value(2))
                .andExpect(jsonPath("$.rows[0].total").value("5000.00"))
                .andExpect(jsonPath("$.rows[1].paymentMethod").value("MULTICAIXA_EXPRESS"))
                .andExpect(jsonPath("$.rows[1].total").value("3000.00"));
        getJson("/api/v1/visits/by-payment-method?from=2026-11-01&to=2026-11-30", f.manager())
                .andExpect(jsonPath("$.total").value("11000.00"))
                .andExpect(jsonPath("$.rows", hasSize(3)));
        getJson("/api/v1/visits/by-payment-method?from=2026-11-01&to=2026-11-30", f.professionalUser())
                .andExpect(status().isForbidden());
        // Outro tenant não vê nada deste
        getJson("/api/v1/visits/by-payment-method?from=2026-11-03&to=2026-11-03", managerB())
                .andExpect(jsonPath("$.total").value("0.00"));
    }

    private ResultActions uploadReceipt(String visitId, RequestPostProcessor user, MockMultipartFile file) throws Exception {
        return mvc.perform(multipart("/api/v1/visits/" + visitId + "/receipt").file(file).with(user));
    }

    @Test
    void receiptPhotoIsStoredUnderTheTenantPrefixAndServedWithAPresignedUrl() throws Exception {
        String id = create(f.cashier(), visit(f.professional1Id(), "2026-12-01T10:00:00+01:00", f.haircutId()));
        getJson("/api/v1/visits/" + id, f.manager()).andExpect(jsonPath("$.hasReceipt").value(false));
        getJson("/api/v1/visits/" + id + "/receipt", f.manager()).andExpect(status().isNotFound());

        uploadReceipt(id, f.cashier(), new MockMultipartFile("file", "talão multicaixa.jpg", "image/jpeg", new byte[]{1, 2, 3}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasReceipt").value(true));
        assertThat(storage.objects.keySet()).anySatisfy(key -> assertThat(key)
                .startsWith(f.tenantId() + "/visit-receipts/" + id + "/").endsWith("talao_multicaixa.jpg"));

        getJson("/api/v1/visits/" + id + "/receipt", f.cashier())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url", startsWith("http://storage.test/" + f.tenantId())))
                .andExpect(jsonPath("$.expiresInSeconds").value(300));
        getJson("/api/v1/visits?from=2026-12-01&to=2026-12-01", f.manager()).andExpect(jsonPath("$[0].hasReceipt").value(true));

        // Uma foto nova substitui a anterior
        uploadReceipt(id, f.manager(), new MockMultipartFile("file", "outra.png", "image/png", new byte[]{4}))
                .andExpect(status().isOk());
        assertThat(storage.objects.keySet()).filteredOn(key -> key.contains("/visit-receipts/" + id + "/")).hasSize(1);

        uploadReceipt(id, f.manager(), new MockMultipartFile("file", "virus.exe", "application/octet-stream", new byte[]{1}))
                .andExpect(status().isUnprocessableEntity());
        uploadReceipt(id, f.professionalUser(), new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1}))
                .andExpect(status().isForbidden());
        getJson("/api/v1/visits/" + id + "/receipt", f.professionalUser()).andExpect(status().isForbidden());
        // Outro tenant não vê nem altera a foto
        getJson("/api/v1/visits/" + id + "/receipt", managerB()).andExpect(status().isNotFound());
        uploadReceipt(id, managerB(), new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1}))
                .andExpect(status().isNotFound());

        List<AuditLog> history = TenantContext.callAs(f.tenantId(),
                () -> auditService.history("Visit", UUID.fromString(id)));
        assertThat(history).extracting(AuditLog::getAction)
                .containsExactly(AuditAction.CREATE, AuditAction.UPDATE, AuditAction.UPDATE);
    }

    @Test
    void tenantCannotSeeOrChangeAnotherTenantsVisits() throws Exception {
        String visitOfA = create(managerA(), visit("a2000000-0000-0000-0000-000000000002", "2026-02-02T10:00:00+01:00",
                "a4000000-0000-0000-0000-000000000001"));

        getJson("/api/v1/visits/" + visitOfA, managerB()).andExpect(status().isNotFound());
        getJson("/api/v1/visits?from=2026-02-01&to=2026-02-28", managerB())
                .andExpect(jsonPath("$[?(@.id == '" + visitOfA + "')]", hasSize(0)));
        postJson("/api/v1/visits/" + visitOfA + "/void", managerB(), "{\"reason\":\"x\"}").andExpect(status().isNotFound());
        // Tenant B não pode registar um atendimento com um profissional ou serviço de A
        postJson("/api/v1/visits", managerB(), visit("a2000000-0000-0000-0000-000000000002", "2026-02-02T10:00:00+01:00",
                "b4000000-0000-0000-0000-000000000001")).andExpect(status().isNotFound());
        postJson("/api/v1/visits", managerB(), visit("b2000000-0000-0000-0000-000000000001", "2026-02-02T10:00:00+01:00",
                "a4000000-0000-0000-0000-000000000001")).andExpect(status().isNotFound());
        getJson("/api/v1/visits/" + visitOfA, managerA()).andExpect(status().isOk());
    }

    @Test
    void salariedProfessionalHasNoEstimatedCommissionInTheSummary() throws Exception {
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"40"},
                  {"destination":"SALARIES","professionalId":"%s","amount":"150000"},
                  {"destination":"EXPENSES","percentage":"60"}]}""".formatted(f.professional1Id()))
                .andExpect(status().isCreated());
        create(f.cashier(), visit(f.professional1Id(), "2026-10-05T10:00:00+01:00", f.haircutId()));
        create(f.cashier(), visit(f.professional2Id(), "2026-10-06T10:00:00+01:00", f.beardId()));

        getJson("/api/v1/visits/summary?period=2026-10", f.manager())
                .andExpect(jsonPath("$.rows[0].professionalId").value(f.professional1Id()))
                .andExpect(jsonPath("$.rows[0].salaried").value(true))
                .andExpect(jsonPath("$.rows[0].total").value("3000.00"))
                .andExpect(jsonPath("$.rows[0].rate").value("0.00"))
                .andExpect(jsonPath("$.rows[0].estimatedShare").value("0.00"))
                .andExpect(jsonPath("$.rows[1].salaried").value(false))
                .andExpect(jsonPath("$.rows[1].estimatedShare").value("800.00"));
    }
}
