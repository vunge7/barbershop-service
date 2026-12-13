package ao.barbershop.cashregister;

import ao.barbershop.support.ApiTest;
import ao.barbershop.support.TenantFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CashRegisterIT extends ApiTest {

    /** A anulação conta no dia em que é feita (relógio real), por isso o cenário principal usa o dia de hoje. */
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Africa/Luanda"));

    TenantFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = fixture();
    }

    private String url(LocalDate date) {
        return "/api/v1/cash-sessions/" + date;
    }

    private ResultActions open(LocalDate date, RequestPostProcessor user, String openingFloat) throws Exception {
        return postJson(url(date) + "/open", user, "{\"openingFloat\":\"%s\"}".formatted(openingFloat));
    }

    private ResultActions close(LocalDate date, RequestPostProcessor user, String counted, String notes) throws Exception {
        String body = notes == null ? "{\"countedCash\":\"%s\"}".formatted(counted)
                : "{\"countedCash\":\"%s\",\"notes\":\"%s\"}".formatted(counted, notes);
        return postJson(url(date) + "/close", user, body);
    }

    private ResultActions reopen(LocalDate date, RequestPostProcessor user, String reason) throws Exception {
        return postJson(url(date) + "/reopen", user, "{\"reason\":\"%s\"}".formatted(reason));
    }

    private ResultActions visit(LocalDate date, String professionalId, String paymentMethod, String... serviceIds)
            throws Exception {
        return postJson("/api/v1/visits", f.cashier(), """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"%s","visitedAt":"%sT09:00:00+01:00"}"""
                .formatted(professionalId, String.join("\",\"", serviceIds), paymentMethod, date));
    }

    private ResultActions expense(LocalDate date, String amount, boolean inCash) throws Exception {
        return postJson("/api/v1/expenses", f.manager(), """
                {"categoryId":"%s","description":"Produtos","amount":"%s","expenseDate":"%s","inCash":%s}"""
                .formatted(f.productsCategoryId(), amount, date, inCash));
    }

    private ResultActions advance(LocalDate date, String person, String amount, boolean inCash) throws Exception {
        return postJson("/api/v1/advances", f.manager(), """
                {%s,"amount":"%s","advanceDate":"%s","inCash":%s}""".formatted(person, amount, date, inCash));
    }

    private ResultActions loan(LocalDate date, String lender, String amount, String envelope, boolean inCash)
            throws Exception {
        return postJson("/api/v1/loans", f.manager(), """
                {%s,"amount":"%s","loanDate":"%s","envelope":"%s","inCash":%s}"""
                .formatted(lender, amount, date, envelope, inCash));
    }

    private ResultActions repay(LocalDate date, String loanId, String amount, boolean inCash) throws Exception {
        return postJson("/api/v1/loans/" + loanId + "/repayments", f.manager(), """
                {"amount":"%s","repaymentDate":"%s","inCash":%s}""".formatted(amount, date, inCash));
    }

    @Test
    void dayReportShowsEverythingAndTheDrawerCountsOnlyCash() throws Exception {
        getJson(url(TODAY), f.cashier())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_OPENED"))
                .andExpect(jsonPath("$.session").doesNotExist());
        open(TODAY, f.cashier(), "5000")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.session.openingFloat").value("5000.00"))
                .andExpect(jsonPath("$.session.openedByName").exists());

        visit(TODAY, f.professional1Id(), "CASH", f.haircutId()).andExpect(status().isCreated());
        visit(TODAY, f.professional1Id(), "CARD", f.beardId()).andExpect(status().isCreated());
        visit(TODAY, f.professional2Id(), "CASH", f.haircutId(), f.beardId()).andExpect(status().isCreated());
        String voided = read(visit(TODAY, f.professional2Id(), "CASH", f.haircutId()), "$.id");
        postJson("/api/v1/visits/" + voided + "/void", f.manager(), "{\"reason\":\"Registado em duplicado\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.voidedAt").exists())
                .andExpect(jsonPath("$.voidedByName").exists());

        String bankLoan = read(loan(TODAY, "\"lenderName\":\"Banco BAI\"", "80000", "EXPENSES", true)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.inCash").value(true)), "$.id");
        loan(TODAY, "\"partnerId\":\"" + f.partner1Id() + "\"", "20000", "RENT", false)
                .andExpect(status().isCreated());
        expense(TODAY, "1500", true).andExpect(status().isCreated()).andExpect(jsonPath("$.inCash").value(true));
        expense(TODAY, "4000", false).andExpect(status().isCreated());
        advance(TODAY, "\"professionalId\":\"" + f.professional1Id() + "\"", "1000", true)
                .andExpect(status().isCreated());
        advance(TODAY, "\"partnerId\":\"" + f.partner2Id() + "\"", "2000", false).andExpect(status().isCreated());
        repay(TODAY, bankLoan, "10000", true).andExpect(status().isCreated());

        getJson(url(TODAY), f.cashier())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.received").value("10000.00"))
                .andExpect(jsonPath("$.totals.expenses").value("5500.00"))
                .andExpect(jsonPath("$.totals.advances").value("3000.00"))
                .andExpect(jsonPath("$.totals.loans").value("100000.00"))
                .andExpect(jsonPath("$.totals.repayments").value("10000.00"))
                .andExpect(jsonPath("$.totals.voided").value("3000.00"))
                // Serviços atendidos (sem o anulado)
                .andExpect(jsonPath("$.visits", hasSize(3)))
                .andExpect(jsonPath("$.services", hasSize(2)))
                .andExpect(jsonPath("$.services[0].serviceName").value("Corte"))
                .andExpect(jsonPath("$.services[0].quantity").value(2))
                .andExpect(jsonPath("$.services[0].total").value("6000.00"))
                .andExpect(jsonPath("$.services[1].serviceName").value("Barba"))
                .andExpect(jsonPath("$.services[1].quantity").value(2))
                // Entradas por método de pagamento
                .andExpect(jsonPath("$.byPaymentMethod.total").value("10000.00"))
                .andExpect(jsonPath("$.byPaymentMethod.rows[?(@.paymentMethod=='CASH')].total").value(hasItem("8000.00")))
                .andExpect(jsonPath("$.byPaymentMethod.rows[?(@.paymentMethod=='CARD')].total").value(hasItem("2000.00")))
                // Produção por profissional, com o adiantamento do dia
                .andExpect(jsonPath("$.professionals", hasSize(2)))
                .andExpect(jsonPath("$.professionals[?(@.name=='Profissional Um')].visits").value(hasItem(2)))
                .andExpect(jsonPath("$.professionals[?(@.name=='Profissional Um')].produced").value(hasItem("5000.00")))
                .andExpect(jsonPath("$.professionals[?(@.name=='Profissional Um')].advances").value(hasItem("1000.00")))
                .andExpect(jsonPath("$.professionals[?(@.name=='Profissional Dois')].advances").value(hasItem("0.00")))
                .andExpect(jsonPath("$.advances", hasSize(2)))
                .andExpect(jsonPath("$.loans", hasSize(2)))
                .andExpect(jsonPath("$.repayments", hasSize(1)))
                .andExpect(jsonPath("$.repayments[0].lenderName").value("Banco BAI"))
                .andExpect(jsonPath("$.expenses", hasSize(2)))
                .andExpect(jsonPath("$.voids", hasSize(1)))
                .andExpect(jsonPath("$.voids[0].voidReason").value("Registado em duplicado"))
                // 5 000 + 8 000 − 1 500 − 1 000 + 80 000 − 10 000
                .andExpect(jsonPath("$.drawer.openingFloat").value("5000.00"))
                .andExpect(jsonPath("$.drawer.cashRevenue").value("8000.00"))
                .andExpect(jsonPath("$.drawer.cashExpenses").value("1500.00"))
                .andExpect(jsonPath("$.drawer.cashAdvances").value("1000.00"))
                .andExpect(jsonPath("$.drawer.cashLoans").value("80000.00"))
                .andExpect(jsonPath("$.drawer.cashRepayments").value("10000.00"))
                .andExpect(jsonPath("$.drawer.expected").value("80500.00"));

        // Com diferença, as observações são obrigatórias
        close(TODAY, f.cashier(), "80000", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("observações")));
        close(TODAY, f.cashier(), "80000", "Faltam 500 Kz de troco")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.session.countedCash").value("80000.00"))
                .andExpect(jsonPath("$.session.expectedCash").value("80500.00"))
                .andExpect(jsonPath("$.session.difference").value("-500.00"))
                .andExpect(jsonPath("$.session.closingNotes").value("Faltam 500 Kz de troco"))
                .andExpect(jsonPath("$.session.closedByName").exists());
        close(TODAY, f.manager(), "80500", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("já está fechado")));

        Integer audited = jdbc.queryForObject("""
                select count(*) from audit_log where tenant_id = ? and entity = 'CashSession'
                  and action in ('OPEN', 'CLOSE')""", Integer.class, f.tenantId());
        assertThat(audited).isEqualTo(2);
    }

    @Test
    void closedDayRefusesChangesUntilAManagerReopensIt() throws Exception {
        LocalDate day = LocalDate.of(2026, 4, 15);
        String visitId = read(visit(day, f.professional1Id(), "CASH", f.haircutId()), "$.id");
        String loanId = read(loan(day, "\"lenderName\":\"Tio João\"", "50000", "EXPENSES", true), "$.id");
        String expenseId = read(expense(day, "1000", true), "$.id");
        String advanceId = read(advance(day, "\"professionalId\":\"" + f.professional1Id() + "\"", "500", true), "$.id");
        String repaymentId = read(repay(day, loanId, "1000", true), "$.id");

        open(day, f.manager(), "0").andExpect(status().isOk());
        // 0 + 3 000 + 50 000 − 1 000 − 500 − 1 000
        close(day, f.cashier(), "50500", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.difference").value("0.00"));

        String locked = "caixa do dia 15/04/2026 já está fechado";
        visit(day, f.professional1Id(), "CASH", f.haircutId())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString(locked)));
        putJson("/api/v1/visits/" + visitId, f.cashier(), """
                {"professionalId":"%s","serviceIds":["%s"],"paymentMethod":"CARD"}"""
                .formatted(f.professional1Id(), f.haircutId()))
                .andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/visits/" + visitId + "/void", f.manager(), "{\"reason\":\"Erro\"}")
                .andExpect(status().isUnprocessableEntity());
        expense(day, "100", true).andExpect(status().isUnprocessableEntity());
        deleteJson("/api/v1/expenses/" + expenseId, f.manager()).andExpect(status().isUnprocessableEntity());
        advance(day, "\"professionalId\":\"" + f.professional1Id() + "\"", "100", true)
                .andExpect(status().isUnprocessableEntity());
        deleteJson("/api/v1/advances/" + advanceId, f.manager()).andExpect(status().isUnprocessableEntity());
        loan(day, "\"lenderName\":\"Outro\"", "100", "EXPENSES", true).andExpect(status().isUnprocessableEntity());
        repay(day, loanId, "100", true).andExpect(status().isUnprocessableEntity());
        deleteJson("/api/v1/loans/" + loanId + "/repayments/" + repaymentId, f.manager())
                .andExpect(status().isUnprocessableEntity());

        // Só o gerente ou o sócio reabre, e com motivo
        reopen(day, f.cashier(), "Esqueci um atendimento").andExpect(status().isForbidden());
        postJson(url(day) + "/reopen", f.manager(), "{}").andExpect(status().isBadRequest());
        reopen(day, f.manager(), "Esqueci um atendimento")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.session.countedCash").doesNotExist());
        visit(day, f.professional1Id(), "CASH", f.haircutId()).andExpect(status().isCreated());
        getJson(url(day), f.cashier()).andExpect(jsonPath("$.drawer.expected").value("53500.00"));

        Integer reopened = jdbc.queryForObject("""
                select count(*) from audit_log where tenant_id = ? and entity = 'CashSession' and action = 'REOPEN'
                  and after ->> 'reason' = 'Esqueci um atendimento'""", Integer.class, f.tenantId());
        assertThat(reopened).isEqualTo(1);
    }

    @Test
    void voidCountsOnTheDayItIsMadeAndNeedsThatDayOpen() throws Exception {
        LocalDate yesterday = TODAY.minusDays(1);
        String visitId = read(visit(yesterday, f.professional1Id(), "CASH", f.haircutId()), "$.id");

        open(TODAY, f.cashier(), "0").andExpect(status().isOk());
        close(TODAY, f.cashier(), "0", null).andExpect(status().isOk());
        postJson("/api/v1/visits/" + visitId + "/void", f.manager(), "{\"reason\":\"Erro\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("já está fechado")));

        reopen(TODAY, f.partner1(), "Anular atendimento de ontem").andExpect(status().isOk());
        postJson("/api/v1/visits/" + visitId + "/void", f.manager(), "{\"reason\":\"Erro\"}")
                .andExpect(status().isOk());
        getJson(url(TODAY), f.cashier())
                .andExpect(jsonPath("$.voids", hasSize(1)))
                .andExpect(jsonPath("$.totals.voided").value("3000.00"));
        getJson(url(yesterday), f.cashier())
                .andExpect(jsonPath("$.voids", hasSize(0)))
                .andExpect(jsonPath("$.visits", hasSize(0)));
    }

    @Test
    void openingRules() throws Exception {
        open(TODAY.plusDays(1), f.manager(), "0")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("futuro")));
        open(TODAY, f.manager(), "-1").andExpect(status().isBadRequest());
        close(TODAY, f.manager(), "0", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("ainda não foi aberto")));

        LocalDate day = LocalDate.of(2026, 4, 10);
        open(day, f.manager(), "2500").andExpect(status().isOk());
        open(day, f.cashier(), "2500").andExpect(status().isConflict());
        close(day, f.manager(), "3000", "Troco a mais").andExpect(status().isOk());

        // A contagem do último caixa fechado sugere o fundo de troco seguinte
        getJson(url(day.plusDays(1)), f.cashier()).andExpect(jsonPath("$.suggestedFloat").value("3000.00"));
        getJson(url(day), f.cashier()).andExpect(jsonPath("$.suggestedFloat").value("0.00"));
    }

    @Test
    void recurringExpensesAreStillGeneratedOnAClosedDay() throws Exception {
        postJson("/api/v1/recurring-expenses", f.manager(), """
                {"categoryId":"%s","description":"Renda da loja","amount":"60000","dayOfMonth":20}"""
                .formatted(f.rentCategoryId())).andExpect(status().isCreated());
        jdbc.update("""
                insert into envelope_movement (id, tenant_id, envelope, type, amount, movement_date, reference_type, reference_id)
                values (?, ?, 'RENT', 'IN', 60000, '2026-03-01', 'ADJUSTMENT', ?)""",
                UUID.randomUUID(), f.tenantId(), UUID.randomUUID());
        LocalDate day = LocalDate.of(2026, 3, 20);
        open(day, f.manager(), "0").andExpect(status().isOk());
        close(day, f.manager(), "0", null).andExpect(status().isOk());

        postJson("/api/v1/recurring-expenses/generate?period=2026-03", f.manager(), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1));
        // Não é numerário: a gaveta do dia não muda
        getJson(url(day), f.manager())
                .andExpect(jsonPath("$.expenses", hasSize(1)))
                .andExpect(jsonPath("$.expenses[0].inCash").value(false))
                .andExpect(jsonPath("$.drawer.expected").value("0.00"));
    }

    @Test
    void onlyCashierManagerAndPartnerUseTheRegister() throws Exception {
        getJson(url(TODAY), f.professionalUser()).andExpect(status().isForbidden());
        open(TODAY, f.professionalUser(), "0").andExpect(status().isForbidden());
        getJson(url(TODAY), f.partner2()).andExpect(status().isOk());
    }

    @Test
    void tenantCannotSeeAnotherTenantsRegister() throws Exception {
        LocalDate day = LocalDate.of(2026, 4, 12);
        visit(day, f.professional1Id(), "CASH", f.haircutId()).andExpect(status().isCreated());
        open(day, f.cashier(), "1000").andExpect(status().isOk());

        TenantFixture other = fixture();
        getJson(url(day), other.manager())
                .andExpect(jsonPath("$.status").value("NOT_OPENED"))
                .andExpect(jsonPath("$.visits", hasSize(0)))
                .andExpect(jsonPath("$.drawer.expected").value("0.00"));
        // O dia aberto no outro tenant não impede abrir o mesmo dia aqui
        postJson(url(day) + "/open", other.manager(), "{\"openingFloat\":\"0\"}").andExpect(status().isOk());
    }
}
