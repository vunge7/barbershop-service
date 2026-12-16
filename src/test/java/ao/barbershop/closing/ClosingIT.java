package ao.barbershop.closing;

import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditLog;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.tenant.TenantContext;
import ao.barbershop.support.ApiTest;
import ao.barbershop.support.TenantFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static ao.barbershop.support.TestUsers.managerA;
import static ao.barbershop.support.TestUsers.managerB;
import static ao.barbershop.support.TestUsers.partnerA;
import static ao.barbershop.support.TestUsers.partnerA2;
import static ao.barbershop.support.TestUsers.professionalA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ClosingIT extends ApiTest {

    @Autowired
    AuditService auditService;

    TenantFixture f;
    String bigServiceId;     // 500 000,00
    String hugeServiceId;    // 1 000 000,00

    @BeforeEach
    void setUp() throws Exception {
        f = fixture();
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"40"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"EXPENSES","percentage":"15"},
                  {"destination":"RENT","percentage":"5"}]}""".formatted(f.partner1Id(), f.partner2Id()))
                .andExpect(status().isCreated());
        bigServiceId = read(postJson("/api/v1/services", f.manager(), "{\"name\":\"Pacote noiva\",\"price\":\"500000\"}"), "$.id");
        hugeServiceId = read(postJson("/api/v1/services", f.manager(), "{\"name\":\"Pacote evento\",\"price\":\"1000000\"}"), "$.id");
    }

    private void visit(RequestPostProcessor user, String professionalId, String serviceId, String when) throws Exception {
        postJson("/api/v1/visits", user, """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"BANK_TRANSFER","visitedAt":"%s"}"""
                .formatted(professionalId, serviceId, when)).andExpect(status().isCreated());
    }

    private int countClosingMovements(String closingId) {
        return jdbc.queryForObject("select count(*) from envelope_movement where reference_type = 'CLOSING' and reference_id = ?::uuid",
                Integer.class, closingId);
    }

    @Test
    void fullMonthClosingWithTheBusinessRulesExample() throws Exception {
        visit(f.cashier(), f.professional1Id(), bigServiceId, "2026-09-10T10:00:00+01:00");
        visit(f.cashier(), f.professional2Id(), hugeServiceId, "2026-09-20T10:00:00+01:00");

        // Os atendimentos já gravaram o fecho do mês (cálculo automático)
        String closingId = read(getJson("/api/v1/closings/2026-09", f.partner1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provisional").value(false))
                .andExpect(jsonPath("$.revenue").value("1500000.00")), "$.id");

        postJson("/api/v1/closings/2026-09/calculate", f.manager(), "")
                .andExpect(jsonPath("$.id").value(closingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.revenue").value("1500000.00"))
                .andExpect(jsonPath("$.lines", hasSize(6)))
                .andExpect(jsonPath("$.lines[0].destination").value("PROFESSIONALS"))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("400000.00"))
                .andExpect(jsonPath("$.lines[1].name").value("Profissional Um"))
                .andExpect(jsonPath("$.lines[1].baseAmount").value("500000.00"))
                .andExpect(jsonPath("$.lines[1].grossAmount").value("200000.00"))
                .andExpect(jsonPath("$.lines[2].destination").value("PARTNER"))
                .andExpect(jsonPath("$.lines[2].grossAmount").value("300000.00"))
                .andExpect(jsonPath("$.lines[3].grossAmount").value("300000.00"))
                .andExpect(jsonPath("$.lines[4].destination").value("EXPENSES"))
                .andExpect(jsonPath("$.lines[4].grossAmount").value("225000.00"))
                .andExpect(jsonPath("$.lines[5].destination").value("RENT"))
                .andExpect(jsonPath("$.lines[5].grossAmount").value("75000.00"));

        // Recalcular não duplica linhas nem movimentos
        postJson("/api/v1/closings/2026-09/calculate", f.manager(), "")
                .andExpect(jsonPath("$.id").value(closingId))
                .andExpect(jsonPath("$.lines", hasSize(6)));
        assertThat(jdbc.queryForObject("select count(*) from closing_line where closing_id = ?::uuid", Integer.class, closingId))
                .isEqualTo(6);
        assertThat(countClosingMovements(closingId)).isEqualTo(2);
        getJson("/api/v1/envelopes?period=2026-09", f.manager())
                .andExpect(jsonPath("$[0].ins").value("225000.00"))
                .andExpect(jsonPath("$[1].ins").value("75000.00"));

        postJson("/api/v1/closings/2026-09/submit", f.manager(), "")
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.pendingApprovals", hasSize(2)));

        postJson("/api/v1/closings/2026-09/approve", f.manager(), "").andExpect(status().isForbidden());
        postJson("/api/v1/closings/2026-09/approve", f.partner1(), "")
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.approvals", hasSize(1)))
                .andExpect(jsonPath("$.pendingApprovals", hasSize(1)))
                .andExpect(jsonPath("$.pendingApprovals[0].partnerId").value(f.partner2Id()));
        postJson("/api/v1/closings/2026-09/approve", f.partner1(), "").andExpect(status().isConflict());
        postJson("/api/v1/closings/2026-09/approve", f.partner2(), "")
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").exists())
                .andExpect(jsonPath("$.pendingApprovals", hasSize(0)));

        String snapshot = jdbc.queryForObject("select rules_snapshot::text from monthly_closing where id = ?::uuid",
                String.class, closingId);
        assertThat(snapshot).contains("\"validFrom\": \"2026-01-01\"").contains("PROFESSIONALS").contains("40.00");

        // Mês fechado: registos bloqueados, sem recálculo; regras novas só depois do mês fechado
        postJson("/api/v1/visits", f.cashier(), """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CASH","visitedAt":"2026-09-30T18:00:00+01:00"}"""
                .formatted(f.professional1Id(), f.haircutId())).andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/expenses", f.manager(), """
                {"categoryId":"%s","description":"Tarde","amount":"10","expenseDate":"2026-09-30"}"""
                .formatted(f.productsCategoryId())).andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/advances", f.manager(), """
                {"partnerId":"%s","amount":"10","advanceDate":"2026-09-30"}""".formatted(f.partner1Id()))
                .andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/closings/2026-09/calculate", f.manager(), "").andExpect(status().isUnprocessableEntity());
        String rules = """
                {"validFrom":"%s","rules":[{"destination":"PROFESSIONALS","percentage":"50"},{"destination":"EXPENSES","percentage":"50"}]}""";
        postJson("/api/v1/split-rules", f.manager(), rules.formatted("2026-09-01")).andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/split-rules", f.manager(), rules.formatted("2026-10-01")).andExpect(status().isCreated());

        // Pagamentos e extracto
        String lineId = read(getJson("/api/v1/closings/2026-09", f.manager()), "$.lines[2].id");
        postJson("/api/v1/closings/2026-09/lines/" + lineId + "/pay", f.manager(), "")
                .andExpect(jsonPath("$.lines[2].paidAt").exists());
        postJson("/api/v1/closings/2026-09/lines/" + lineId + "/pay", f.manager(), "").andExpect(status().isConflict());

        getJson("/api/v1/closings/2026-09/statement", f.partner1())
                .andExpect(jsonPath("$.provisional").value(false))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.people", hasSize(4)))
                .andExpect(jsonPath("$.people[0].name").value("Profissional Dois"))
                .andExpect(jsonPath("$.people[0].net").value("400000.00"));
        getJson("/api/v1/closings", f.manager()).andExpect(jsonPath("$[0].status").value("CLOSED"));

        List<AuditLog> history = TenantContext.callAs(f.tenantId(),
                () -> auditService.history("MonthlyClosing", UUID.fromString(closingId)));
        assertThat(history).extracting(AuditLog::getAction).contains(AuditAction.CALCULATE, AuditAction.SUBMIT,
                AuditAction.APPROVE, AuditAction.CLOSE);
    }

    @Test
    void approvalIsRefusedWhenDataChangedAfterSubmitAndRecalculationResetsApprovals() throws Exception {
        visit(f.cashier(), f.professional1Id(), f.haircutId(), "2026-08-05T10:00:00+01:00");
        postJson("/api/v1/closings/2026-08/submit", f.manager(), "").andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
        postJson("/api/v1/closings/2026-08/approve", f.partner1(), "").andExpect(status().isOk());

        visit(f.cashier(), f.professional1Id(), f.haircutId(), "2026-08-06T10:00:00+01:00");
        postJson("/api/v1/closings/2026-08/approve", f.partner2(), "")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Recalcule")));

        postJson("/api/v1/closings/2026-08/calculate", f.manager(), "")
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.approvals", hasSize(0)))
                .andExpect(jsonPath("$.revenue").value("6000.00"));
    }

    @Test
    void envelopesAreCreditedOnTheFirstVisitWithoutManualCalculation() throws Exception {
        getJson("/api/v1/closings/2026-02", f.manager()).andExpect(jsonPath("$.provisional").value(true));
        visit(f.cashier(), f.professional1Id(), f.haircutId(), "2026-02-05T10:00:00+01:00");

        getJson("/api/v1/closings/2026-02", f.manager())
                .andExpect(jsonPath("$.provisional").value(false))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.revenue").value("3000.00"));
        getJson("/api/v1/envelopes?period=2026-02", f.manager())
                .andExpect(jsonPath("$[0].ins").value("450.00"))
                .andExpect(jsonPath("$[1].ins").value("150.00"));
    }

    @Test
    void openClosingIsRecalculatedWhenVisitsAreCreatedOrVoided() throws Exception {
        visit(f.cashier(), f.professional1Id(), f.haircutId(), "2026-03-05T10:00:00+01:00");
        postJson("/api/v1/closings/2026-03/calculate", f.manager(), "")
                .andExpect(jsonPath("$.revenue").value("3000.00"));

        String id = read(postJson("/api/v1/visits", f.cashier(), """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CASH","visitedAt":"2026-03-06T10:00:00+01:00"}"""
                .formatted(f.professional1Id(), f.haircutId())).andExpect(status().isCreated()), "$.id");
        getJson("/api/v1/closings/2026-03", f.manager())
                .andExpect(jsonPath("$.provisional").value(false))
                .andExpect(jsonPath("$.revenue").value("6000.00"))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("2400.00"));
        getJson("/api/v1/envelopes?period=2026-03", f.manager())
                .andExpect(jsonPath("$[0].ins").value("900.00"));

        postJson("/api/v1/visits/" + id + "/void", f.manager(), "{\"reason\":\"Registado em duplicado\"}")
                .andExpect(status().isOk());
        getJson("/api/v1/closings/2026-03", f.manager())
                .andExpect(jsonPath("$.revenue").value("3000.00"))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("1200.00"));
        getJson("/api/v1/envelopes?period=2026-03", f.manager())
                .andExpect(jsonPath("$[0].ins").value("450.00"));
    }

    @Test
    void partnerWhoIsAlsoProfessionalGetsBothLinesAndAdvancesAreDeducted() throws Exception {
        UUID partner1User = provision(f.partner1());
        String partnerAsProfessional = read(postJson("/api/v1/professionals", f.manager(),
                "{\"name\":\"Sócio Barbeiro\",\"userId\":\"" + partner1User + "\"}"), "$.id");
        visit(f.cashier(), partnerAsProfessional, bigServiceId, "2026-07-10T10:00:00+01:00");
        visit(f.cashier(), f.professional2Id(), bigServiceId, "2026-07-11T10:00:00+01:00");
        postJson("/api/v1/advances", f.manager(), """
                {"partnerId":"%s","amount":"50000","advanceDate":"2026-07-15","description":"Adiantamento"}"""
                .formatted(f.partner1Id())).andExpect(status().isCreated());
        postJson("/api/v1/advances", f.manager(), """
                {"professionalId":"%s","amount":"20000","advanceDate":"2026-07-16"}"""
                .formatted(partnerAsProfessional)).andExpect(status().isCreated());
        postJson("/api/v1/advances", f.manager(), """
                {"partnerId":"%s","professionalId":"%s","amount":"1","advanceDate":"2026-07-16"}"""
                .formatted(f.partner1Id(), partnerAsProfessional)).andExpect(status().isUnprocessableEntity());

        postJson("/api/v1/closings/2026-07/calculate", f.manager(), "").andExpect(status().isOk());

        // Receita 1 000 000: sócio-barbeiro 200 000 - 20 000 (profissional) + 200 000 - 50 000 (sócio)
        getJson("/api/v1/closings/2026-07/my-statement", f.partner1())
                .andExpect(jsonPath("$.people", hasSize(1)))
                .andExpect(jsonPath("$.people[0].name").value("Sócio Barbeiro"))
                .andExpect(jsonPath("$.people[0].lines", hasSize(2)))
                .andExpect(jsonPath("$.people[0].gross").value("400000.00"))
                .andExpect(jsonPath("$.people[0].advances").value("70000.00"))
                .andExpect(jsonPath("$.people[0].net").value("330000.00"));
    }

    @Test
    void advanceLargerThanTheShareRaisesAnAlert() throws Exception {
        visit(f.cashier(), f.professional1Id(), f.haircutId(), "2026-06-10T10:00:00+01:00");
        postJson("/api/v1/advances", f.manager(), """
                {"professionalId":"%s","amount":"5000","advanceDate":"2026-06-12"}""".formatted(f.professional1Id()))
                .andExpect(status().isCreated());
        postJson("/api/v1/closings/2026-06/calculate", f.manager(), "")
                .andExpect(jsonPath("$.lines[0].grossAmount").value("1200.00"))
                .andExpect(jsonPath("$.lines[0].netAmount").value("-3800.00"))
                .andExpect(jsonPath("$.alerts", hasItem(containsString("fica a dever 3 800,00 Kz"))));
    }

    @Test
    void negativeEnvelopeBalanceRaisesAnAlert() throws Exception {
        // A renda (150,00) é paga com o saldo do envelope; anular o atendimento deixa o envelope negativo
        String id = read(postJson("/api/v1/visits", f.cashier(), """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CASH","visitedAt":"2026-05-10T10:00:00+01:00"}"""
                .formatted(f.professional1Id(), f.haircutId())).andExpect(status().isCreated()), "$.id");
        postJson("/api/v1/expenses", f.manager(), """
                {"categoryId":"%s","description":"Renda","amount":"150","expenseDate":"2026-05-01"}"""
                .formatted(f.rentCategoryId())).andExpect(status().isCreated());
        postJson("/api/v1/visits/" + id + "/void", f.manager(), "{\"reason\":\"Registado por engano\"}")
                .andExpect(status().isOk());
        postJson("/api/v1/closings/2026-05/calculate", f.manager(), "")
                .andExpect(jsonPath("$.envelopes[1].envelope").value("RENT"))
                .andExpect(jsonPath("$.envelopes[1].balance").value("-150.00"))
                .andExpect(jsonPath("$.alerts", hasItem(containsString("envelope da renda fica com saldo negativo"))));
    }

    @Test
    void monthWithoutRevenueAndInvalidPeriods() throws Exception {
        postJson("/api/v1/closings/2026-04/calculate", f.manager(), "")
                .andExpect(jsonPath("$.revenue").value("0.00"))
                .andExpect(jsonPath("$.lines", hasSize(4)))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("0.00"));
        postJson("/api/v1/closings/2099-01/calculate", f.manager(), "").andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/closings/2025-06/calculate", f.manager(), "")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Não há regras de divisão em vigor em 2025-06."));
        postJson("/api/v1/closings/2026-13/calculate", f.manager(), "").andExpect(status().isBadRequest());
    }

    @Test
    void cashierAndProfessionalCannotManageClosings() throws Exception {
        getJson("/api/v1/closings/2026-09", f.cashier()).andExpect(status().isForbidden());
        postJson("/api/v1/closings/2026-09/calculate", f.professionalUser(), "").andExpect(status().isForbidden());
        getJson("/api/v1/closings/2026-09/statement", f.professionalUser()).andExpect(status().isForbidden());
        getJson("/api/v1/advances", f.cashier()).andExpect(status().isForbidden());
    }

    /** Fecho completo com os dados de seed (tenant "Barbearia Estilo") e isolamento face ao outro tenant. */
    @Test
    void endToEndWithSeedData() throws Exception {
        String edson = "a2000000-0000-0000-0000-000000000001";
        String fabio = "a2000000-0000-0000-0000-000000000002";
        String antonio = "a2000000-0000-0000-0000-000000000003"; // sócio 1 que também corta
        String cutAndBeard = "a4000000-0000-0000-0000-000000000003"; // 4 500,00
        String dye = "a4000000-0000-0000-0000-000000000004";         // 5 000,00
        String period = "2026-11";
        for (int day = 2; day <= 28; day += 2) {
            String date = "%s-%02dT10:00:00+01:00".formatted(period, day);
            visit(managerA(), edson, cutAndBeard, date);
            visit(managerA(), fabio, dye, date);
            visit(managerA(), antonio, cutAndBeard, date);
        }
        postJson("/api/v1/advances", managerA(), """
                {"professionalId":"%s","amount":"5000","advanceDate":"%s-15"}""".formatted(edson, period))
                .andExpect(status().isCreated());

        // 14 dias: Edson 63 000; Fábio 70 000; António 63 000 => 196 000
        postJson("/api/v1/closings/" + period + "/submit", managerA(), "")
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.revenue").value("196000.00"));
        postJson("/api/v1/closings/" + period + "/approve", partnerA(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/" + period + "/approve", partnerA2(), "")
                .andExpect(jsonPath("$.status").value("CLOSED"));

        getJson("/api/v1/closings/" + period + "/statement", partnerA())
                .andExpect(jsonPath("$.people[?(@.name == 'António Mendes')].lines[*]", hasSize(2)))
                .andExpect(jsonPath("$.people[?(@.name == 'António Mendes')].net", hasItem("64400.00")))
                .andExpect(jsonPath("$.people[?(@.name == 'Edson Paulo')].net", hasItem("20200.00")));

        // O profissional só vê as suas linhas
        getJson("/api/v1/closings/" + period + "/my-statement", professionalA())
                .andExpect(jsonPath("$.people", hasSize(1)))
                .andExpect(jsonPath("$.people[0].name").value("Edson Paulo"))
                .andExpect(jsonPath("$.people[0].gross").value("25200.00"))
                .andExpect(jsonPath("$.people[0].net").value("20200.00"));

        // O outro tenant não vê este fecho: tem a sua própria pré-visualização, vazia
        String closingOfA = read(getJson("/api/v1/closings/" + period, managerA()), "$.id");
        getJson("/api/v1/closings/" + period, managerB())
                .andExpect(jsonPath("$.provisional").value(true))
                .andExpect(jsonPath("$.revenue").value("0.00"))
                .andExpect(jsonPath("$.lines[*].partnerId", not(hasItem("a1000000-0000-0000-0000-000000000001"))));
        getJson("/api/v1/closings", managerB()).andExpect(jsonPath("$[*].id", not(hasItem(closingOfA))));
    }

    private void rulesWithSalary(String validFrom, String professionalId, String amount) throws Exception {
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"%s","rules":[
                  {"destination":"PROFESSIONALS","percentage":"40"},
                  {"destination":"SALARIES","professionalId":"%s","amount":"%s"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"EXPENSES","percentage":"15"},
                  {"destination":"RENT","percentage":"5"}]}"""
                .formatted(validFrom, professionalId, amount, f.partner1Id(), f.partner2Id()))
                .andExpect(status().isCreated());
    }

    private int countSalaryMovements(String closingId) {
        return jdbc.queryForObject("select count(*) from envelope_movement where reference_type = 'SALARY' and reference_id = ?::uuid",
                Integer.class, closingId);
    }

    @Test
    void salariedProfessionalIsPaidFromTheSalariesEnvelope() throws Exception {
        rulesWithSalary("2026-01-01", f.professional1Id(), "150000");
        // Pré-visualização: o salário é devido mesmo sem atendimentos
        getJson("/api/v1/closings/2026-09", f.manager())
                .andExpect(jsonPath("$.provisional").value(true))
                .andExpect(jsonPath("$.salaries[0].grossAmount").value("150000.00"))
                .andExpect(jsonPath("$.envelopes[2].envelope").value("SALARIES"))
                .andExpect(jsonPath("$.envelopes[2].balance").value("-150000.00"));

        postJson("/api/v1/advances", f.manager(), """
                {"professionalId":"%s","amount":"20000","advanceDate":"2026-09-05"}""".formatted(f.professional1Id()))
                .andExpect(status().isCreated());
        visit(f.cashier(), f.professional1Id(), bigServiceId, "2026-09-10T10:00:00+01:00");
        visit(f.cashier(), f.professional2Id(), hugeServiceId, "2026-09-20T10:00:00+01:00");

        String closingId = read(postJson("/api/v1/closings/2026-09/calculate", f.manager(), "")
                .andExpect(jsonPath("$.lines", hasSize(6)))
                .andExpect(jsonPath("$.lines[0].destination").value("PROFESSIONALS"))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("400000.00"))
                .andExpect(jsonPath("$.lines[1].destination").value("SALARIES"))
                .andExpect(jsonPath("$.lines[1].name").value("Envelope dos salários"))
                .andExpect(jsonPath("$.lines[1].professionalId").doesNotExist())
                .andExpect(jsonPath("$.lines[1].baseAmount").value("500000.00"))
                .andExpect(jsonPath("$.lines[1].grossAmount").value("200000.00"))
                .andExpect(jsonPath("$.lines[2].grossAmount").value("300000.00"))
                .andExpect(jsonPath("$.lines[4].grossAmount").value("225000.00"))
                .andExpect(jsonPath("$.lines[5].grossAmount").value("75000.00"))
                .andExpect(jsonPath("$.salaries", hasSize(1)))
                .andExpect(jsonPath("$.salaries[0].name").value("Profissional Um"))
                .andExpect(jsonPath("$.salaries[0].grossAmount").value("150000.00"))
                .andExpect(jsonPath("$.salaries[0].advances").value("20000.00"))
                .andExpect(jsonPath("$.salaries[0].netAmount").value("130000.00"))
                .andExpect(jsonPath("$.alerts", hasSize(0))), "$.id");

        // Recalcular não duplica linhas nem movimentos
        postJson("/api/v1/closings/2026-09/calculate", f.manager(), "").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from closing_line where closing_id = ?::uuid", Integer.class, closingId))
                .isEqualTo(7);
        assertThat(countClosingMovements(closingId)).isEqualTo(3);
        assertThat(countSalaryMovements(closingId)).isEqualTo(1);
        getJson("/api/v1/envelopes?period=2026-09", f.manager())
                .andExpect(jsonPath("$[2].envelope").value("SALARIES"))
                .andExpect(jsonPath("$[2].ins").value("200000.00"))
                .andExpect(jsonPath("$[2].outs").value("150000.00"))
                .andExpect(jsonPath("$[2].balance").value("50000.00"));

        postJson("/api/v1/closings/2026-09/submit", f.manager(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-09/approve", f.partner1(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-09/approve", f.partner2(), "").andExpect(jsonPath("$.status").value("CLOSED"));
        assertThat(jdbc.queryForObject("select rules_snapshot::text from monthly_closing where id = ?::uuid",
                String.class, closingId)).contains("SALARIES").contains("150000.00");

        String salaryLine = read(getJson("/api/v1/closings/2026-09", f.manager()), "$.salaries[0].id");
        postJson("/api/v1/closings/2026-09/lines/" + salaryLine + "/pay", f.manager(), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salaries[0].paidAt").exists());

        // O profissional só vê o seu salário, não a parte dos salários nem as outras pessoas
        getJson("/api/v1/closings/2026-09/statement", f.partner1()).andExpect(jsonPath("$.people", hasSize(4)));
        getJson("/api/v1/closings/2026-09/my-statement", f.professionalUser())
                .andExpect(jsonPath("$.people", hasSize(1)))
                .andExpect(jsonPath("$.people[0].lines", hasSize(1)))
                .andExpect(jsonPath("$.people[0].lines[0].destination").value("SALARIES"))
                .andExpect(jsonPath("$.people[0].gross").value("150000.00"))
                .andExpect(jsonPath("$.people[0].net").value("130000.00"));

        // Outubro: a sobra de 50 000,00 transita e não chega: 50 000 + 1 200 - 150 000
        visit(f.cashier(), f.professional1Id(), f.haircutId(), "2026-10-10T10:00:00+01:00");
        getJson("/api/v1/closings/2026-10", f.manager())
                .andExpect(jsonPath("$.envelopes[2].openingBalance").value("50000.00"))
                .andExpect(jsonPath("$.envelopes[2].balance").value("-98800.00"))
                .andExpect(jsonPath("$.alerts", hasItem(containsString("envelope dos salários fica com saldo negativo"))));

        // Outro tenant não vê estes salários
        getJson("/api/v1/closings/2026-09", managerB())
                .andExpect(jsonPath("$.salaries", hasSize(0)))
                .andExpect(jsonPath("$.envelopes[2].balance").value("0.00"));
    }

    @Test
    void salaryStartsWithItsRuleSetAndCanBeRemoved() throws Exception {
        rulesWithSalary("2026-07-01", f.professional2Id(), "1000");
        visit(f.cashier(), f.professional2Id(), f.haircutId(), "2026-06-10T10:00:00+01:00");
        visit(f.cashier(), f.professional2Id(), f.haircutId(), "2026-07-10T10:00:00+01:00");

        // Junho ainda é comissão; Julho já é salário
        getJson("/api/v1/closings/2026-06", f.manager())
                .andExpect(jsonPath("$.lines[0].destination").value("PROFESSIONALS"))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("1200.00"))
                .andExpect(jsonPath("$.salaries", hasSize(0)));
        String july = read(getJson("/api/v1/closings/2026-07", f.manager())
                .andExpect(jsonPath("$.lines[0].destination").value("SALARIES"))
                .andExpect(jsonPath("$.lines[0].grossAmount").value("1200.00"))
                .andExpect(jsonPath("$.salaries[0].grossAmount").value("1000.00")), "$.id");

        // Desactivar o profissional não retira o salário: fica um alerta. Adiantamento acima do salário: outro
        postJson("/api/v1/advances", f.manager(), """
                {"professionalId":"%s","amount":"1500","advanceDate":"2026-07-12"}""".formatted(f.professional2Id()))
                .andExpect(status().isCreated());
        putJson("/api/v1/professionals/" + f.professional2Id(), f.manager(),
                "{\"name\":\"Profissional Dois\",\"active\":false}").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-07/calculate", f.manager(), "")
                .andExpect(jsonPath("$.salaries[0].netAmount").value("-500.00"))
                .andExpect(jsonPath("$.alerts", hasItem(containsString("excedem o salário do mês; fica a dever 500,00 Kz"))))
                .andExpect(jsonPath("$.alerts", hasItem(
                        "Profissional Dois está inactivo mas continua com salário nas regras de divisão.")));

        // Regras novas na mesma data, sem salário: o recálculo retira a linha e os movimentos
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"2026-07-01","rules":[{"destination":"PROFESSIONALS","percentage":"40"},
                  {"destination":"EXPENSES","percentage":"60"}]}""").andExpect(status().isCreated());
        postJson("/api/v1/closings/2026-07/calculate", f.manager(), "")
                .andExpect(jsonPath("$.salaries", hasSize(0)))
                .andExpect(jsonPath("$.envelopes[2].balance").value("0.00"));
        assertThat(countSalaryMovements(july)).isZero();
        assertThat(countClosingMovements(july)).isEqualTo(2);
    }
}
