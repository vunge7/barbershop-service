package ao.barbershop.loans;

import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditLog;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.tenant.TenantContext;
import ao.barbershop.support.ApiTest;
import ao.barbershop.support.TenantFixture;
import ao.barbershop.support.TestPeriodLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LoanIT extends ApiTest {

    @Autowired
    TestPeriodLock periodLock;
    @Autowired
    AuditService auditService;

    TenantFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = fixture();
    }

    private ResultActions thirdPartyLoan(String lender, String amount, String date, String envelope) throws Exception {
        return postJson("/api/v1/loans", f.manager(), """
                {"lenderName":"%s","amount":"%s","loanDate":"%s","envelope":"%s","description":"Reforço do caixa"}"""
                .formatted(lender, amount, date, envelope));
    }

    private ResultActions repay(String loanId, String amount, String date) throws Exception {
        return postJson("/api/v1/loans/" + loanId + "/repayments", f.manager(), """
                {"amount":"%s","repaymentDate":"%s"}""".formatted(amount, date));
    }

    private ResultActions expense(String amount, String date) throws Exception {
        return postJson("/api/v1/expenses", f.manager(), """
                {"categoryId":"%s","description":"Produtos","amount":"%s","expenseDate":"%s"}"""
                .formatted(f.productsCategoryId(), amount, date));
    }

    /** Entrada de ajuste inserida directamente num envelope. */
    private void credit(String envelope, String amount, String date) {
        jdbc.update("""
                insert into envelope_movement (id, tenant_id, envelope, type, amount, movement_date, reference_type, reference_id)
                values (?, ?, ?, 'IN', ?::numeric, ?::date, 'ADJUSTMENT', ?)""",
                UUID.randomUUID(), f.tenantId(), envelope, amount, date, UUID.randomUUID());
    }

    @Test
    void loanCreditsTheEnvelopeAndRepaymentsDebitItUntilRepaid() throws Exception {
        // Sem saldo, a despesa é recusada; o empréstimo reforça o envelope e desbloqueia-a
        expense("50000", "2026-06-10").andExpect(status().isUnprocessableEntity());
        String loanId = read(thirdPartyLoan("Banco BAI", "80000", "2026-06-05", "EXPENSES")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Banco BAI"))
                .andExpect(jsonPath("$.amount").value("80000.00"))
                .andExpect(jsonPath("$.outstanding").value("80000.00"))
                .andExpect(jsonPath("$.status").value("OUTSTANDING")), "$.id");
        getJson("/api/v1/envelopes?period=2026-06", f.manager())
                .andExpect(jsonPath("$[0].envelope").value("EXPENSES"))
                .andExpect(jsonPath("$[0].ins").value("80000.00"))
                .andExpect(jsonPath("$[0].balance").value("80000.00"));
        expense("50000", "2026-06-10").andExpect(status().isCreated());

        // O reembolso não tira mais do que o saldo do envelope, nem mais do que a dívida
        repay(loanId, "40000", "2026-06-20")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("Saldo insuficiente no envelope das despesas")));
        deleteJson("/api/v1/loans/" + loanId, f.manager())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("já foi usado")));
        repay(loanId, "30000", "2026-06-20").andExpect(status().isCreated());
        credit("EXPENSES", "100000.00", "2026-06-25");
        repay(loanId, "50000.01", "2026-06-26")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("excede o valor em dívida")));
        repay(loanId, "2000", "2026-06-01")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("anterior à data do empréstimo")));
        getJson("/api/v1/loans/" + loanId, f.manager())
                .andExpect(jsonPath("$.repaid").value("30000.00"))
                .andExpect(jsonPath("$.outstanding").value("50000.00"))
                .andExpect(jsonPath("$.repayments", hasSize(1)));

        repay(loanId, "50000", "2026-06-26").andExpect(status().isCreated());
        getJson("/api/v1/loans/" + loanId, f.manager())
                .andExpect(jsonPath("$.status").value("REPAID"))
                .andExpect(jsonPath("$.outstanding").value("0.00"));
        getJson("/api/v1/loans?status=OUTSTANDING", f.manager()).andExpect(jsonPath("$", hasSize(0)));
        getJson("/api/v1/loans?status=REPAID", f.partner1()).andExpect(jsonPath("$", hasSize(1)));
        // 80 000 + 100 000 - 50 000 - 30 000 - 50 000
        getJson("/api/v1/envelopes?period=2026-06", f.manager())
                .andExpect(jsonPath("$[0].balance").value("50000.00"));

        deleteJson("/api/v1/loans/" + loanId, f.manager())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("reembolsos")));
    }

    @Test
    void lenderIsEitherAPartnerOrAThirdParty() throws Exception {
        String loanId = read(postJson("/api/v1/loans", f.manager(), """
                {"partnerId":"%s","amount":"20000","loanDate":"2026-05-02","envelope":"RENT"}"""
                .formatted(f.partner1Id()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name", containsString("(sócio)")))
                .andExpect(jsonPath("$.envelope").value("RENT")), "$.id");
        getJson("/api/v1/envelopes?period=2026-05", f.manager()).andExpect(jsonPath("$[1].balance").value("20000.00"));

        postJson("/api/v1/loans", f.manager(), """
                {"partnerId":"%s","lenderName":"Tio João","amount":"100","loanDate":"2026-05-02"}"""
                .formatted(f.partner1Id())).andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/loans", f.manager(), """
                {"lenderName":"  ","amount":"100","loanDate":"2026-05-02"}""").andExpect(status().isUnprocessableEntity());
        postJson("/api/v1/loans", f.manager(), """
                {"partnerId":"%s","amount":"100","loanDate":"2026-05-02"}""".formatted(UUID.randomUUID()))
                .andExpect(status().isNotFound());
        postJson("/api/v1/loans", f.manager(), """
                {"lenderName":"Tio João","amount":"0","loanDate":"2026-05-02"}""").andExpect(status().isBadRequest());
        // Sem envelope, vai para o das despesas
        postJson("/api/v1/loans", f.manager(), """
                {"lenderName":"Tio João","amount":"100","loanDate":"2026-05-02"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.envelope").value("EXPENSES"));

        // Um empréstimo ainda por usar pode ser apagado: o envelope volta ao saldo anterior
        deleteJson("/api/v1/loans/" + loanId, f.manager()).andExpect(status().isNoContent());
        getJson("/api/v1/envelopes?period=2026-05", f.manager()).andExpect(jsonPath("$[1].balance").value("0.00"));

        List<AuditLog> history = TenantContext.callAs(f.tenantId(),
                () -> auditService.history(LoanService.AUDIT_ENTITY, UUID.fromString(loanId)));
        assertThat(history).extracting(AuditLog::getAction).containsExactly(AuditAction.CREATE, AuditAction.DELETE);
    }

    @Test
    void closedPeriodBlocksLoansAndRepayments() throws Exception {
        String loanId = read(thirdPartyLoan("Banco BFA", "10000", "2026-07-03", "EXPENSES"), "$.id");
        String repaymentId = read(repay(loanId, "4000", "2026-07-20").andExpect(status().isCreated()), "$.id");
        periodLock.close(f.tenantId(), YearMonth.of(2026, 7));

        thirdPartyLoan("Banco BFA", "10000", "2026-07-04", "EXPENSES").andExpect(status().isUnprocessableEntity());
        repay(loanId, "1000", "2026-07-25").andExpect(status().isUnprocessableEntity());
        deleteJson("/api/v1/loans/" + loanId + "/repayments/" + repaymentId, f.manager())
                .andExpect(status().isUnprocessableEntity());
        deleteJson("/api/v1/loans/" + loanId, f.manager()).andExpect(status().isUnprocessableEntity());

        // Num mês aberto o reembolso continua possível
        String later = read(repay(loanId, "1000", "2026-08-02").andExpect(status().isCreated()), "$.id");
        deleteJson("/api/v1/loans/" + loanId + "/repayments/" + later, f.manager()).andExpect(status().isNoContent());
        List<AuditLog> history = TenantContext.callAs(f.tenantId(),
                () -> auditService.history(LoanService.AUDIT_ENTITY_REPAYMENT, UUID.fromString(later)));
        assertThat(history).extracting(AuditLog::getAction).containsExactly(AuditAction.CREATE, AuditAction.DELETE);
    }

    @Test
    void cashReportCountsLoansAndRepayments() throws Exception {
        String loanId = read(thirdPartyLoan("Banco BAI", "80000", "2026-05-02", "EXPENSES"), "$.id");
        expense("30000", "2026-05-10").andExpect(status().isCreated());
        repay(loanId, "20000", "2026-05-20").andExpect(status().isCreated());

        getJson("/api/v1/reports/cash?period=2026-05", f.partner1())
                .andExpect(jsonPath("$.loans").value("80000.00"))
                .andExpect(jsonPath("$.loanRepayments").value("20000.00"))
                .andExpect(jsonPath("$.loansOutstanding").value("60000.00"))
                .andExpect(jsonPath("$.cash").value("30000.00"))
                .andExpect(jsonPath("$.envelopes").value("30000.00"))
                .andExpect(jsonPath("$.owedToPeople").value("0.00"));
        getJson("/api/v1/reports/cash?period=2026-04", f.partner1())
                .andExpect(jsonPath("$.loans").value("0.00"))
                .andExpect(jsonPath("$.cash").value("0.00"));
    }

    @Test
    void anotherTenantDoesNotSeeTheLoans() throws Exception {
        String loanId = read(thirdPartyLoan("Banco BAI", "1000", "2026-05-02", "EXPENSES"), "$.id");
        TenantFixture other = fixture();
        getJson("/api/v1/loans", other.manager()).andExpect(jsonPath("$", hasSize(0)));
        getJson("/api/v1/loans/" + loanId, other.manager()).andExpect(status().isNotFound());
        postJson("/api/v1/loans/" + loanId + "/repayments", other.manager(), """
                {"amount":"100","repaymentDate":"2026-05-03"}""").andExpect(status().isNotFound());
        deleteJson("/api/v1/loans/" + loanId, other.manager()).andExpect(status().isNotFound());
        getJson("/api/v1/loans", f.manager()).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void onlyPartnersAndManagersHandleLoans() throws Exception {
        getJson("/api/v1/loans", f.cashier()).andExpect(status().isForbidden());
        getJson("/api/v1/loans", f.professionalUser()).andExpect(status().isForbidden());
        postJson("/api/v1/loans", f.cashier(), """
                {"lenderName":"X","amount":"100","loanDate":"2026-05-02"}""").andExpect(status().isForbidden());
        postJson("/api/v1/loans", f.partner2(), """
                {"lenderName":"X","amount":"100","loanDate":"2026-05-02"}""").andExpect(status().isCreated());
    }

    @Test
    void loanCannotGoToTheSalariesEnvelope() throws Exception {
        thirdPartyLoan("Banco BAI", "1000", "2026-06-05", "SALARIES")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("O envelope dos salários só serve para pagar os salários do mês."));
        getJson("/api/v1/loans", f.manager()).andExpect(jsonPath("$", hasSize(0)));
    }
}
