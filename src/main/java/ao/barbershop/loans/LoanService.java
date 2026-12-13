package ao.barbershop.loans;

import ao.barbershop.company.CurrentUserService;
import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.EnvelopeService;
import ao.barbershop.loans.domain.Loan;
import ao.barbershop.loans.domain.LoanRepayment;
import ao.barbershop.loans.infra.LoanRepaymentRepository;
import ao.barbershop.loans.infra.LoanRepository;
import ao.barbershop.partners.PartnerService;
import ao.barbershop.partners.PartnerSummary;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.period.PeriodGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Serviço público do módulo loans: empréstimos para reforço do caixa. O dinheiro emprestado entra no envelope
 * escolhido e cada reembolso sai desse envelope, sem nunca tirar mais do que o saldo disponível.
 */
@Service
@Transactional(readOnly = true)
public class LoanService {

    public static final String AUDIT_ENTITY = "Loan";
    public static final String AUDIT_ENTITY_REPAYMENT = "LoanRepayment";

    /** inCash: o dinheiro entrou na gaveta do caixa diário. */
    public record LoanInput(UUID partnerId, String lenderName, BigDecimal amount, LocalDate loanDate,
                            Envelope envelope, String description, boolean inCash) {
    }

    public record RepaymentView(UUID id, UUID loanId, BigDecimal amount, LocalDate repaymentDate, String description,
                                boolean inCash) {
    }

    public record LoanView(UUID id, UUID partnerId, String lenderName, String name, BigDecimal amount,
                           LocalDate loanDate, Envelope envelope, String description, boolean inCash, BigDecimal repaid,
                           BigDecimal outstanding, LoanStatus status, List<RepaymentView> repayments) {
    }

    /** Totais acumulados até ao fim de um mês, para o caixa. */
    public record LoanTotals(BigDecimal received, BigDecimal repaid) {
    }

    private final LoanRepository loans;
    private final LoanRepaymentRepository repayments;
    private final EnvelopeService envelopes;
    private final PartnerService partners;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final PeriodGuard periods;

    public LoanService(LoanRepository loans, LoanRepaymentRepository repayments, EnvelopeService envelopes,
                       PartnerService partners, CurrentUserService currentUser, AuditService audit,
                       PeriodGuard periods) {
        this.loans = loans;
        this.repayments = repayments;
        this.envelopes = envelopes;
        this.partners = partners;
        this.currentUser = currentUser;
        this.audit = audit;
        this.periods = periods;
    }

    /** Empréstimos (todos, ou só os do estado indicado): primeiro os em dívida, depois os mais recentes. */
    public List<LoanView> list(LoanStatus status) {
        Map<UUID, List<RepaymentView>> byLoan = repayments.findAllByOrderByRepaymentDateAscCreatedAtAsc().stream()
                .map(LoanService::toView)
                .collect(Collectors.groupingBy(RepaymentView::loanId));
        Map<UUID, String> partnerNames = partnerNames();
        return loans.findAllByOrderByLoanDateDescCreatedAtDesc().stream()
                .map(l -> toView(l, byLoan.getOrDefault(l.getId(), List.of()), partnerNames))
                .filter(v -> status == null || v.status() == status)
                .sorted(Comparator.comparing(LoanView::status))
                .toList();
    }

    public LoanView get(UUID id) {
        return toView(load(id), repaymentsOf(id), partnerNames());
    }

    /** Empréstimos recebidos num dia, para o caixa diário. */
    public List<LoanView> loansOn(LocalDate date) {
        return list(null).stream().filter(l -> l.loanDate().equals(date)).toList();
    }

    /** Reembolsos feitos num dia, para o caixa diário. */
    public List<RepaymentView> repaymentsOn(LocalDate date) {
        return repayments.findByRepaymentDateOrderByCreatedAtAsc(date).stream().map(LoanService::toView).toList();
    }

    public LoanTotals totalsUntil(YearMonth period) {
        LocalDate end = period.atEndOfMonth();
        return new LoanTotals(Money.normalize(loans.totalUntil(end)), Money.normalize(repayments.totalUntil(end)));
    }

    @Transactional
    public LoanView create(LoanInput input) {
        String lenderName = input.lenderName() == null || input.lenderName().isBlank() ? null : input.lenderName().trim();
        if ((input.partnerId() == null) == (lenderName == null)) {
            throw new BusinessRuleException("Indique o sócio ou o nome do credor (só um).");
        }
        periods.checkOpen(input.loanDate());
        if (input.partnerId() != null) {
            partners.get(input.partnerId());
        }
        Envelope envelope = input.envelope() == null ? Envelope.EXPENSES : input.envelope();
        Loan loan = loans.save(new Loan(input.partnerId(), lenderName, input.amount(), input.loanDate(), envelope,
                blankToNull(input.description()), input.inCash(), currentUser.currentUserId().orElse(null)));
        envelopes.recordLoan(loan.getId(), envelope, loan.getAmount(), loan.getLoanDate());
        LoanView view = get(loan.getId());
        audit.record(AUDIT_ENTITY, loan.getId(), AuditAction.CREATE, null, view);
        return view;
    }

    @Transactional
    public void delete(UUID id) {
        Loan loan = loans.lockById(id).orElseThrow(LoanService::notFound);
        if (repayments.existsByLoanId(id)) {
            throw new BusinessRuleException("Este empréstimo já tem reembolsos: apague-os primeiro.");
        }
        periods.checkOpen(loan.getLoanDate());
        LoanView before = get(id);
        envelopes.removeLoan(id, loan.getEnvelope(), loan.getAmount(), loan.getLoanDate());
        loans.delete(loan);
        audit.record(AUDIT_ENTITY, id, AuditAction.DELETE, before, null);
    }

    @Transactional
    public RepaymentView repay(UUID loanId, BigDecimal amount, LocalDate date, String description, boolean inCash) {
        Loan loan = loans.lockById(loanId).orElseThrow(LoanService::notFound);
        periods.checkOpen(date);
        if (date.isBefore(loan.getLoanDate())) {
            throw new BusinessRuleException("O reembolso não pode ser anterior à data do empréstimo.");
        }
        BigDecimal value = Money.normalize(amount);
        BigDecimal outstanding = outstanding(loan, repaymentsOf(loanId));
        if (value.compareTo(outstanding) > 0) {
            throw new BusinessRuleException("O reembolso excede o valor em dívida: " + Money.format(outstanding) + ".");
        }
        LoanRepayment repayment = repayments.save(new LoanRepayment(loanId, value, date, blankToNull(description),
                inCash, currentUser.currentUserId().orElse(null)));
        envelopes.recordLoanRepayment(repayment.getId(), loan.getEnvelope(), value, date);
        RepaymentView view = toView(repayment);
        audit.record(AUDIT_ENTITY_REPAYMENT, repayment.getId(), AuditAction.CREATE, null, view);
        return view;
    }

    @Transactional
    public void deleteRepayment(UUID loanId, UUID repaymentId) {
        LoanRepayment repayment = repayments.findById(repaymentId)
                .filter(r -> r.getLoanId().equals(loanId))
                .orElseThrow(() -> new NotFoundException("Reembolso não encontrado."));
        periods.checkOpen(repayment.getRepaymentDate());
        envelopes.removeLoanRepayment(repaymentId);
        repayments.delete(repayment);
        audit.record(AUDIT_ENTITY_REPAYMENT, repaymentId, AuditAction.DELETE, toView(repayment), null);
    }

    private Loan load(UUID id) {
        return loans.findById(id).orElseThrow(LoanService::notFound);
    }

    private List<RepaymentView> repaymentsOf(UUID loanId) {
        return repayments.findByLoanId(loanId).stream()
                .sorted(Comparator.comparing(LoanRepayment::getRepaymentDate))
                .map(LoanService::toView).toList();
    }

    private Map<UUID, String> partnerNames() {
        return partners.list().stream().collect(Collectors.toMap(PartnerSummary::id, PartnerSummary::name));
    }

    private static BigDecimal outstanding(Loan loan, List<RepaymentView> paid) {
        return loan.getAmount().subtract(paid.stream().map(RepaymentView::amount).reduce(Money.ZERO, BigDecimal::add));
    }

    private static LoanView toView(Loan l, List<RepaymentView> paid, Map<UUID, String> partnerNames) {
        BigDecimal outstanding = outstanding(l, paid);
        BigDecimal repaid = l.getAmount().subtract(outstanding);
        String name = l.getPartnerId() != null
                ? partnerNames.getOrDefault(l.getPartnerId(), "—") + " (sócio)"
                : l.getLenderName();
        return new LoanView(l.getId(), l.getPartnerId(), l.getLenderName(), name, l.getAmount(), l.getLoanDate(),
                l.getEnvelope(), l.getDescription(), l.isInCash(), repaid, outstanding,
                outstanding.signum() > 0 ? LoanStatus.OUTSTANDING : LoanStatus.REPAID, paid);
    }

    private static RepaymentView toView(LoanRepayment r) {
        return new RepaymentView(r.getId(), r.getLoanId(), r.getAmount(), r.getRepaymentDate(), r.getDescription(),
                r.isInCash());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static NotFoundException notFound() {
        return new NotFoundException("Empréstimo não encontrado.");
    }
}
