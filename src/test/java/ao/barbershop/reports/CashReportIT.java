package ao.barbershop.reports;

import ao.barbershop.support.ApiTest;
import ao.barbershop.support.TenantFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CashReportIT extends ApiTest {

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
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CASH","visitedAt":"%s"}"""
                .formatted(professionalId, serviceId, when)).andExpect(status().isCreated());
    }

    @Test
    void cashIsCumulativeAndSplitsIntoEnvelopesAndWhatIsOwed() throws Exception {
        // Outubro: receita 500 000; despesa 30 000; adiantamento 20 000; mês fechado e profissional pago
        visit(f.cashier(), f.professional1Id(), bigServiceId, "2026-10-10T10:00:00+01:00");
        postJson("/api/v1/expenses", f.manager(), """
                {"categoryId":"%s","description":"Produtos","amount":"30000","expenseDate":"2026-10-20"}"""
                .formatted(f.productsCategoryId())).andExpect(status().isCreated());
        postJson("/api/v1/advances", f.manager(), """
                {"professionalId":"%s","amount":"20000","advanceDate":"2026-10-15"}"""
                .formatted(f.professional1Id())).andExpect(status().isCreated());
        postJson("/api/v1/closings/2026-10/submit", f.manager(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-10/approve", f.partner1(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-10/approve", f.partner2(), "")
                .andExpect(jsonPath("$.status").value("CLOSED"));
        String professionalLine = read(getJson("/api/v1/closings/2026-10", f.manager())
                .andExpect(jsonPath("$.lines[0].netAmount").value("180000.00")), "$.lines[0].id");

        // Novembro: receita 1 000 000 (fecho em aberto)
        visit(f.cashier(), f.professional2Id(), hugeServiceId, "2026-11-10T10:00:00+01:00");

        // Fim de Outubro: envelopes 75 000 - 30 000 + 25 000; por pagar 180 000 + 100 000 + 100 000
        getJson("/api/v1/reports/cash?period=2026-10", f.partner1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-10-31"))
                .andExpect(jsonPath("$.revenue").value("500000.00"))
                .andExpect(jsonPath("$.expenses").value("30000.00"))
                .andExpect(jsonPath("$.advances").value("20000.00"))
                .andExpect(jsonPath("$.paidToPeople").value("0.00"))
                .andExpect(jsonPath("$.cash").value("450000.00"))
                .andExpect(jsonPath("$.envelopes").value("70000.00"))
                .andExpect(jsonPath("$.owedToPeople").value("380000.00"));

        // O pagamento é registado hoje: só entra no caixa do mês actual
        postJson("/api/v1/closings/2026-10/lines/" + professionalLine + "/pay", f.manager(), "")
                .andExpect(status().isOk());
        getJson("/api/v1/reports/cash?period=2026-11", f.manager())
                .andExpect(jsonPath("$.revenue").value("1500000.00"))
                .andExpect(jsonPath("$.cash").value("1450000.00"))
                .andExpect(jsonPath("$.envelopes").value("270000.00"))
                .andExpect(jsonPath("$.owedToPeople").value("1180000.00"));
        // Mês actual: Novembro 800 000 + sócios de Outubro 200 000 ainda por pagar
        getJson("/api/v1/reports/cash", f.manager())
                .andExpect(jsonPath("$.paidToPeople").value("180000.00"))
                .andExpect(jsonPath("$.cash").value("1270000.00"))
                .andExpect(jsonPath("$.envelopes").value("270000.00"))
                .andExpect(jsonPath("$.owedToPeople").value("1000000.00"));
    }

    @Test
    void anotherTenantDoesNotSeeThisCash() throws Exception {
        visit(f.cashier(), f.professional1Id(), bigServiceId, "2026-10-10T10:00:00+01:00");
        getJson("/api/v1/reports/cash?period=2026-10", f.manager()).andExpect(jsonPath("$.cash").value("500000.00"));

        TenantFixture other = fixture();
        getJson("/api/v1/reports/cash?period=2026-10", other.manager())
                .andExpect(jsonPath("$.revenue").value("0.00"))
                .andExpect(jsonPath("$.cash").value("0.00"))
                .andExpect(jsonPath("$.envelopes").value("0.00"));
    }

    @Test
    void onlyPartnersAndManagersSeeTheCash() throws Exception {
        getJson("/api/v1/reports/cash", f.cashier()).andExpect(status().isForbidden());
        getJson("/api/v1/reports/cash", f.professionalUser()).andExpect(status().isForbidden());
    }

    @Test
    void salaryLeavesTheEnvelopeAndIsOwedUntilPaid() throws Exception {
        postJson("/api/v1/split-rules", f.manager(), """
                {"validFrom":"2026-10-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"40"},
                  {"destination":"SALARIES","professionalId":"%s","amount":"150000"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"EXPENSES","percentage":"15"},
                  {"destination":"RENT","percentage":"5"}]}"""
                .formatted(f.professional1Id(), f.partner1Id(), f.partner2Id())).andExpect(status().isCreated());
        visit(f.cashier(), f.professional1Id(), bigServiceId, "2026-10-10T10:00:00+01:00");
        postJson("/api/v1/advances", f.manager(), """
                {"professionalId":"%s","amount":"20000","advanceDate":"2026-10-15"}"""
                .formatted(f.professional1Id())).andExpect(status().isCreated());
        postJson("/api/v1/closings/2026-10/submit", f.manager(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-10/approve", f.partner1(), "").andExpect(status().isOk());
        postJson("/api/v1/closings/2026-10/approve", f.partner2(), "").andExpect(status().isOk());

        // Envelopes 75 000 + 25 000 + (200 000 - 150 000); por pagar 200 000 (sócios) + 130 000 (salário líquido)
        getJson("/api/v1/reports/cash?period=2026-10", f.manager())
                .andExpect(jsonPath("$.cash").value("480000.00"))
                .andExpect(jsonPath("$.envelopes").value("150000.00"))
                .andExpect(jsonPath("$.owedToPeople").value("330000.00"));

        String salaryLine = read(getJson("/api/v1/closings/2026-10", f.manager()), "$.salaries[0].id");
        postJson("/api/v1/closings/2026-10/lines/" + salaryLine + "/pay", f.manager(), "").andExpect(status().isOk());
        // Mês actual (sem atendimentos): o salário de Outubro foi pago e o deste mês já conta como devido
        getJson("/api/v1/reports/cash", f.manager())
                .andExpect(jsonPath("$.paidToPeople").value("130000.00"))
                .andExpect(jsonPath("$.cash").value("350000.00"))
                .andExpect(jsonPath("$.envelopes").value("0.00"))
                .andExpect(jsonPath("$.owedToPeople").value("350000.00"));
    }
}
