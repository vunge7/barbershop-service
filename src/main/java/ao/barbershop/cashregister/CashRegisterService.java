package ao.barbershop.cashregister;

import ao.barbershop.cashregister.CashDayView.DayStatus;
import ao.barbershop.cashregister.CashDayView.Drawer;
import ao.barbershop.cashregister.CashDayView.ProfessionalRow;
import ao.barbershop.cashregister.CashDayView.RepaymentRow;
import ao.barbershop.cashregister.CashDayView.ServiceRow;
import ao.barbershop.cashregister.CashDayView.Session;
import ao.barbershop.cashregister.CashDayView.Totals;
import ao.barbershop.cashregister.domain.CashSession;
import ao.barbershop.cashregister.domain.CashSessionStatus;
import ao.barbershop.cashregister.infra.CashSessionRepository;
import ao.barbershop.closing.AdvanceService;
import ao.barbershop.closing.AdvanceService.AdvanceView;
import ao.barbershop.company.CurrentUserService;
import ao.barbershop.company.UserService;
import ao.barbershop.expenses.ExpenseService;
import ao.barbershop.expenses.ExpenseView;
import ao.barbershop.loans.LoanService;
import ao.barbershop.loans.LoanService.LoanView;
import ao.barbershop.loans.LoanService.RepaymentView;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.period.PeriodGuard;
import ao.barbershop.visits.PaymentSummary;
import ao.barbershop.visits.VisitService;
import ao.barbershop.visits.VisitView;
import ao.barbershop.visits.domain.PaymentMethod;
import ao.barbershop.visits.domain.VisitStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Serviço público do módulo cashregister: abertura, fecho e reabertura do caixa diário, e o relatório do dia.
 * Lê os outros módulos só pelos seus serviços públicos.
 */
@Service
@Transactional(readOnly = true)
public class CashRegisterService {

    public static final String AUDIT_ENTITY = "CashSession";

    private final CashSessionRepository sessions;
    private final VisitService visits;
    private final ExpenseService expenses;
    private final AdvanceService advances;
    private final LoanService loans;
    private final CurrentUserService currentUser;
    private final UserService users;
    private final AuditService audit;
    private final PeriodGuard periods;
    private final Clock clock;

    public CashRegisterService(CashSessionRepository sessions, VisitService visits, ExpenseService expenses,
                               AdvanceService advances, LoanService loans, CurrentUserService currentUser,
                               UserService users, AuditService audit, PeriodGuard periods, Clock clock) {
        this.sessions = sessions;
        this.visits = visits;
        this.expenses = expenses;
        this.advances = advances;
        this.loans = loans;
        this.currentUser = currentUser;
        this.users = users;
        this.audit = audit;
        this.periods = periods;
        this.clock = clock;
    }

    public CashDayView day(LocalDate date) {
        CashSession session = sessions.findByBusinessDate(date).orElse(null);

        List<VisitView> completed = visits.list(date, date, null, VisitStatus.COMPLETED);
        PaymentSummary byPaymentMethod = visits.paymentSummary(date, date);
        List<VisitView> voids = visits.voidedOn(date);
        List<ExpenseView> dayExpenses = expenses.list(date, date, null, null);
        List<AdvanceView> dayAdvances = advances.listBetween(date, date);
        List<LoanView> dayLoans = loans.loansOn(date);
        List<RepaymentRow> dayRepayments = repaymentRows(loans.repaymentsOn(date));

        Totals totals = new Totals(byPaymentMethod.total(),
                sum(dayAdvances.stream().map(AdvanceView::amount)),
                sum(dayLoans.stream().map(LoanView::amount)),
                sum(dayRepayments.stream().map(RepaymentRow::amount)),
                sum(dayExpenses.stream().map(ExpenseView::amount)),
                sum(voids.stream().map(VisitView::total)));

        Drawer drawer = drawer(session == null ? Money.ZERO : session.getOpeningFloat(), byPaymentMethod,
                dayExpenses, dayAdvances, dayLoans, dayRepayments);

        DayStatus status = session == null ? DayStatus.NOT_OPENED
                : session.getStatus() == CashSessionStatus.CLOSED ? DayStatus.CLOSED : DayStatus.OPEN;
        BigDecimal suggestedFloat = sessions
                .findFirstByStatusAndBusinessDateBeforeOrderByBusinessDateDesc(CashSessionStatus.CLOSED, date)
                .map(CashSession::getCountedCash).orElse(Money.ZERO);

        return new CashDayView(date, status, session == null ? null : sessionView(session), totals,
                services(completed), completed, byPaymentMethod, professionals(completed, dayAdvances), dayAdvances,
                dayLoans, dayRepayments, dayExpenses, voids, drawer, suggestedFloat);
    }

    @Transactional
    public CashDayView open(LocalDate date, BigDecimal openingFloat) {
        if (date.isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException("Não é possível abrir o caixa de um dia futuro.");
        }
        periods.checkOpen(YearMonth.from(date));
        if (sessions.findByBusinessDate(date).isPresent()) {
            throw new ConflictException("O caixa deste dia já foi aberto.");
        }
        CashSession session = sessions.save(new CashSession(date, openingFloat,
                currentUser.currentUserId().orElse(null), clock.instant()));
        audit.record(AUDIT_ENTITY, session.getId(), AuditAction.OPEN, null, sessionView(session));
        return day(date);
    }

    @Transactional
    public CashDayView close(LocalDate date, BigDecimal countedCash, String notes) {
        CashSession session = load(date);
        Session before = sessionView(session);
        BigDecimal expected = day(date).drawer().expected();
        session.close(countedCash, expected, notes, currentUser.currentUserId().orElse(null), clock.instant());
        audit.record(AUDIT_ENTITY, session.getId(), AuditAction.CLOSE, before, sessionView(session));
        return day(date);
    }

    @Transactional
    public CashDayView reopen(LocalDate date, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("Indique o motivo da reabertura.");
        }
        periods.checkOpen(YearMonth.from(date));
        CashSession session = load(date);
        Session before = sessionView(session);
        session.reopen();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("session", sessionView(session));
        after.put("reason", reason.trim());
        audit.record(AUDIT_ENTITY, session.getId(), AuditAction.REOPEN, before, after);
        return day(date);
    }

    // ---------------------------------------------------------------------------------------------

    private CashSession load(LocalDate date) {
        return sessions.findByBusinessDate(date)
                .orElseThrow(() -> new BusinessRuleException("O caixa deste dia ainda não foi aberto."));
    }

    private Drawer drawer(BigDecimal openingFloat, PaymentSummary byPaymentMethod, List<ExpenseView> dayExpenses,
                          List<AdvanceView> dayAdvances, List<LoanView> dayLoans, List<RepaymentRow> dayRepayments) {
        BigDecimal cashRevenue = byPaymentMethod.rows().stream()
                .filter(r -> r.paymentMethod() == PaymentMethod.CASH)
                .map(PaymentSummary.Row::total).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal cashExpenses = sum(dayExpenses.stream().filter(ExpenseView::inCash).map(ExpenseView::amount));
        BigDecimal cashAdvances = sum(dayAdvances.stream().filter(AdvanceView::inCash).map(AdvanceView::amount));
        BigDecimal cashLoans = sum(dayLoans.stream().filter(LoanView::inCash).map(LoanView::amount));
        BigDecimal cashRepayments = sum(dayRepayments.stream().filter(RepaymentRow::inCash).map(RepaymentRow::amount));
        BigDecimal expected = openingFloat.add(cashRevenue).subtract(cashExpenses).subtract(cashAdvances)
                .add(cashLoans).subtract(cashRepayments);
        return new Drawer(openingFloat, cashRevenue, cashExpenses, cashAdvances, cashLoans, cashRepayments,
                Money.normalize(expected));
    }

    /** Quantidade e valor de cada serviço atendido, do mais vendido para o menos vendido. */
    private static List<ServiceRow> services(List<VisitView> completed) {
        Map<UUID, ServiceRow> byService = new LinkedHashMap<>();
        for (VisitView visit : completed) {
            for (VisitView.Item item : visit.items()) {
                byService.merge(item.serviceId(), new ServiceRow(item.serviceId(), item.serviceName(), 1, item.price()),
                        (a, b) -> new ServiceRow(a.serviceId(), a.serviceName(), a.quantity() + 1,
                                a.total().add(b.total())));
            }
        }
        return byService.values().stream()
                .sorted(Comparator.comparing(ServiceRow::total).reversed().thenComparing(ServiceRow::serviceName))
                .toList();
    }

    /** Produção de cada profissional no dia, incluindo quem só recebeu um adiantamento. */
    private static List<ProfessionalRow> professionals(List<VisitView> completed, List<AdvanceView> dayAdvances) {
        Map<UUID, ProfessionalRow> rows = new LinkedHashMap<>();
        for (VisitView visit : completed) {
            rows.merge(visit.professionalId(),
                    new ProfessionalRow(visit.professionalId(), visit.professionalName(), 1, visit.total(), Money.ZERO),
                    (a, b) -> new ProfessionalRow(a.professionalId(), a.name(), a.visits() + 1,
                            a.produced().add(b.produced()), a.advances()));
        }
        for (AdvanceView advance : dayAdvances) {
            if (advance.professionalId() == null) {
                continue;
            }
            rows.merge(advance.professionalId(),
                    new ProfessionalRow(advance.professionalId(), advance.name(), 0, Money.ZERO, advance.amount()),
                    (a, b) -> new ProfessionalRow(a.professionalId(), a.name(), a.visits(), a.produced(),
                            a.advances().add(b.advances())));
        }
        return rows.values().stream()
                .sorted(Comparator.comparing(ProfessionalRow::produced).reversed().thenComparing(ProfessionalRow::name))
                .toList();
    }

    private List<RepaymentRow> repaymentRows(List<RepaymentView> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> lenders = loans.list(null).stream()
                .collect(Collectors.toMap(LoanView::id, LoanView::name, (a, b) -> a));
        List<RepaymentRow> rows = new ArrayList<>();
        for (RepaymentView r : found) {
            rows.add(new RepaymentRow(r.id(), r.loanId(), lenders.getOrDefault(r.loanId(), "—"), r.amount(),
                    r.description(), r.inCash()));
        }
        return rows;
    }

    private Session sessionView(CashSession s) {
        Map<UUID, String> names = users.namesById(Stream.of(s.getOpenedBy(), s.getClosedBy())
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        Function<UUID, String> name = id -> id == null ? null : names.get(id);
        return new Session(s.getOpeningFloat(), name.apply(s.getOpenedBy()), at(s.getOpenedAt()),
                s.getCountedCash(), s.getExpectedCash(), s.getDifference(), s.getClosingNotes(),
                name.apply(s.getClosedBy()), at(s.getClosedAt()));
    }

    private OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atZone(periods.zone()).toOffsetDateTime();
    }

    private static BigDecimal sum(Stream<BigDecimal> values) {
        return values.reduce(Money.ZERO, BigDecimal::add);
    }
}
