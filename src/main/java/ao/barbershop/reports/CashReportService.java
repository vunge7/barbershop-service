package ao.barbershop.reports;

import ao.barbershop.closing.AdvanceService;
import ao.barbershop.closing.MonthlyClosingService;
import ao.barbershop.expenses.EnvelopeBalance;
import ao.barbershop.expenses.ExpenseService;
import ao.barbershop.loans.LoanService;
import ao.barbershop.loans.LoanService.LoanTotals;
import ao.barbershop.shared.money.Money;
import ao.barbershop.visits.VisitService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Serviço público do módulo reports. */
@Service
@Transactional(readOnly = true)
public class CashReportService {

    private final VisitService visits;
    private final ExpenseService expenses;
    private final AdvanceService advances;
    private final MonthlyClosingService closings;
    private final LoanService loans;

    public CashReportService(VisitService visits, ExpenseService expenses, AdvanceService advances,
                             MonthlyClosingService closings, LoanService loans) {
        this.visits = visits;
        this.expenses = expenses;
        this.advances = advances;
        this.closings = closings;
        this.loans = loans;
    }

    /** Caixa acumulado até ao fim do mês (os envelopes, as dívidas e os empréstimos transitam de mês para mês). */
    public CashReport cash(YearMonth period) {
        BigDecimal revenue = visits.revenueUntil(period);
        BigDecimal spent = expenses.totalUntil(period);
        BigDecimal advanced = advances.totalUntil(period);
        BigDecimal paid = closings.paidUntil(period);
        LoanTotals loaned = loans.totalsUntil(period);
        BigDecimal cash = revenue.subtract(spent).subtract(advanced).subtract(paid)
                .add(loaned.received()).subtract(loaned.repaid());
        BigDecimal envelopes = closings.envelopeBalances(period).stream()
                .map(EnvelopeBalance::balance).reduce(Money.ZERO, BigDecimal::add);
        return new CashReport(period, period.atEndOfMonth(), revenue, spent, advanced, paid, loaned.received(),
                loaned.repaid(), loaned.received().subtract(loaned.repaid()), cash, envelopes, cash.subtract(envelopes));
    }
}
