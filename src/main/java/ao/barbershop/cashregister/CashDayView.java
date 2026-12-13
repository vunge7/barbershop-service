package ao.barbershop.cashregister;

import ao.barbershop.closing.AdvanceService.AdvanceView;
import ao.barbershop.expenses.ExpenseView;
import ao.barbershop.loans.LoanService.LoanView;
import ao.barbershop.visits.PaymentSummary;
import ao.barbershop.visits.VisitView;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Relatório do caixa de um dia: serviços atendidos, entradas por método de pagamento, produção por profissional,
 * adiantamentos, empréstimos e reembolsos, despesas, anulações e a conferência da gaveta (numerário).
 */
public record CashDayView(LocalDate date, DayStatus status, Session session, Totals totals,
                          List<ServiceRow> services, List<VisitView> visits, PaymentSummary byPaymentMethod,
                          List<ProfessionalRow> professionals, List<AdvanceView> advances, List<LoanView> loans,
                          List<RepaymentRow> repayments, List<ExpenseView> expenses, List<VisitView> voids,
                          Drawer drawer, BigDecimal suggestedFloat) {

    public enum DayStatus {
        NOT_OPENED,
        OPEN,
        CLOSED
    }

    /** Abertura e fecho; os campos do fecho ficam vazios enquanto o caixa está aberto. */
    public record Session(BigDecimal openingFloat, String openedByName, OffsetDateTime openedAt,
                          BigDecimal countedCash, BigDecimal expectedCash, BigDecimal difference,
                          String closingNotes, String closedByName, OffsetDateTime closedAt) {
    }

    /** Totais do dia (todos os métodos de pagamento, numerário ou não). */
    public record Totals(BigDecimal received, BigDecimal advances, BigDecimal loans, BigDecimal repayments,
                         BigDecimal expenses, BigDecimal voided) {
    }

    public record ServiceRow(UUID serviceId, String serviceName, long quantity, BigDecimal total) {
    }

    /** Produção de um profissional no dia e o que lhe foi adiantado no mesmo dia. */
    public record ProfessionalRow(UUID professionalId, String name, long visits, BigDecimal produced,
                                  BigDecimal advances) {
    }

    public record RepaymentRow(UUID id, UUID loanId, String lenderName, BigDecimal amount, String description,
                               boolean inCash) {
    }

    /** Esperado na gaveta = fundo + numerário recebido − despesas − adiantamentos + empréstimos − reembolsos. */
    public record Drawer(BigDecimal openingFloat, BigDecimal cashRevenue, BigDecimal cashExpenses,
                         BigDecimal cashAdvances, BigDecimal cashLoans, BigDecimal cashRepayments,
                         BigDecimal expected) {
    }
}
