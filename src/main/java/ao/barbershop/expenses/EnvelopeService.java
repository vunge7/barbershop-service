package ao.barbershop.expenses;

import ao.barbershop.expenses.domain.EnvelopeMovement;
import ao.barbershop.expenses.domain.MovementType;
import ao.barbershop.expenses.domain.ReferenceType;
import ao.barbershop.expenses.infra.EnvelopeMovementRepository;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.money.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Serviço público dos envelopes: saldos e movimentos gerados pelo fecho do mês. */
@Service
@Transactional(readOnly = true)
public class EnvelopeService {

    private static final LocalDate EPOCH = LocalDate.of(1900, 1, 1);
    private static final Map<Envelope, String> LABELS = Map.of(Envelope.EXPENSES, "das despesas", Envelope.RENT, "da renda",
            Envelope.SALARIES, "dos salários");

    private final EnvelopeMovementRepository movements;
    private final Clock clock;

    public EnvelopeService(EnvelopeMovementRepository movements, Clock clock) {
        this.movements = movements;
        this.clock = clock;
    }

    public List<EnvelopeBalance> balances(YearMonth period) {
        Map<Envelope, BigDecimal> before = net(movements.totals(EPOCH, period.atDay(1).minusDays(1)));
        Map<Envelope, BigDecimal[]> during = inOut(movements.totals(period.atDay(1), period.atEndOfMonth()));
        return java.util.Arrays.stream(Envelope.values()).map(envelope -> {
            BigDecimal opening = before.getOrDefault(envelope, Money.ZERO);
            BigDecimal[] io = during.getOrDefault(envelope, new BigDecimal[]{Money.ZERO, Money.ZERO});
            BigDecimal balance = opening.add(io[0]).subtract(io[1]);
            return new EnvelopeBalance(envelope, period, opening, io[0], io[1], balance, balance.signum() < 0);
        }).toList();
    }

    /**
     * Substitui os movimentos de um fecho (recalcular nunca duplica): apaga os anteriores desse fecho
     * e grava uma entrada por envelope com o valor indicado e a saída dos salários do mês.
     */
    @Transactional
    public void replaceClosingMovements(UUID closingId, LocalDate date, Map<Envelope, BigDecimal> amounts,
                                        BigDecimal salaries) {
        movements.deleteAll(movements.findAllByReferenceTypeAndReferenceId(ReferenceType.CLOSING, closingId));
        movements.deleteAll(movements.findAllByReferenceTypeAndReferenceId(ReferenceType.SALARY, closingId));
        movements.flush();
        amounts.forEach((envelope, amount) -> {
            MovementType type = amount.signum() >= 0 ? MovementType.IN : MovementType.OUT;
            movements.save(new EnvelopeMovement(envelope, type, Money.normalize(amount.abs()), date,
                    ReferenceType.CLOSING, closingId));
        });
        if (salaries.signum() > 0) {
            movements.save(new EnvelopeMovement(Envelope.SALARIES, MovementType.OUT, Money.normalize(salaries), date,
                    ReferenceType.SALARY, closingId));
        }
    }

    /** O envelope dos salários é gerido só pelo fecho do mês: recusa-o em despesas e empréstimos. */
    static void checkNotSalaries(Envelope envelope) {
        if (envelope == Envelope.SALARIES) {
            throw new BusinessRuleException("O envelope dos salários só serve para pagar os salários do mês.");
        }
    }

    /**
     * Valor que uma nova saída com esta data pode tirar do envelope: o menor saldo de fim de mês desde o mês
     * da data até ao mês actual (uma saída num mês anterior também reduz os saldos transportados).
     */
    public BigDecimal available(Envelope envelope, LocalDate date) {
        return available(envelope, date, null);
    }

    // Movimentos das despesas (usado só pelo ExpenseService)
    /** Regista ou actualiza a saída de uma despesa; recusa tirar mais do que o saldo do envelope. */
    @Transactional
    void recordExpense(UUID expenseId, Envelope envelope, BigDecimal amount, LocalDate date) {
        checkNotSalaries(envelope);
        Optional<EnvelopeMovement> previous = movements.findByReferenceTypeAndReferenceId(ReferenceType.EXPENSE, expenseId);
        // Uma alteração que não aumenta a saída em nenhum mês (ex.: só a descrição) passa sempre
        if (previous.map(m -> increases(m, envelope, amount, date)).orElse(true)) {
            checkAvailable(envelope, amount, available(envelope, date, previous.orElse(null)));
        }
        previous.ifPresentOrElse(m -> m.update(envelope, amount, date),
                () -> movements.save(new EnvelopeMovement(envelope, MovementType.OUT, amount, date,
                        ReferenceType.EXPENSE, expenseId)));
    }

    @Transactional
    void removeExpense(UUID expenseId) {
        movements.findByReferenceTypeAndReferenceId(ReferenceType.EXPENSE, expenseId).ifPresent(movements::delete);
    }

    // Movimentos dos empréstimos (usados pelo módulo loans)
    /** Entrada no envelope com o dinheiro de um empréstimo. */
    @Transactional
    public void recordLoan(UUID loanId, Envelope envelope, BigDecimal amount, LocalDate date) {
        checkNotSalaries(envelope);
        movements.save(new EnvelopeMovement(envelope, MovementType.IN, Money.normalize(amount), date,
                ReferenceType.LOAN, loanId));
    }

    /** Retira a entrada de um empréstimo; recusa se o dinheiro já foi gasto (o envelope ficaria sem saldo). */
    @Transactional
    public void removeLoan(UUID loanId, Envelope envelope, BigDecimal amount, LocalDate date) {
        BigDecimal available = available(envelope, date);
        if (amount.compareTo(available) > 0) {
            throw new BusinessRuleException("O dinheiro deste empréstimo já foi usado: o envelope " + LABELS.get(envelope)
                    + " só tem " + Money.format(available.max(Money.ZERO)) + " disponíveis.");
        }
        movements.findByReferenceTypeAndReferenceId(ReferenceType.LOAN, loanId).ifPresent(movements::delete);
    }

    /** Saída do envelope para reembolsar um empréstimo; recusa tirar mais do que o saldo disponível. */
    @Transactional
    public void recordLoanRepayment(UUID repaymentId, Envelope envelope, BigDecimal amount, LocalDate date) {
        checkAvailable(envelope, amount, available(envelope, date));
        movements.save(new EnvelopeMovement(envelope, MovementType.OUT, Money.normalize(amount), date,
                ReferenceType.LOAN_REPAYMENT, repaymentId));
    }

    @Transactional
    public void removeLoanRepayment(UUID repaymentId) {
        movements.findByReferenceTypeAndReferenceId(ReferenceType.LOAN_REPAYMENT, repaymentId)
                .ifPresent(movements::delete);
    }

    private static void checkAvailable(Envelope envelope, BigDecimal amount, BigDecimal available) {
        if (amount.compareTo(available) > 0) {
            throw new BusinessRuleException("Saldo insuficiente no envelope " + LABELS.get(envelope)
                    + ": disponível " + Money.format(available.max(Money.ZERO)) + ".");
        }
    }

    /** Como available(envelope, date), mas devolvendo ao saldo a saída anterior da mesma despesa. */
    private BigDecimal available(Envelope envelope, LocalDate date, EnvelopeMovement previous) {
        YearMonth from = YearMonth.from(date);
        YearMonth now = YearMonth.now(clock);
        YearMonth to = from.isAfter(now) ? from : now;
        BigDecimal min = null;
        for (YearMonth period = from; !period.isAfter(to); period = period.plusMonths(1)) {
            BigDecimal balance = net(movements.totals(EPOCH, period.atEndOfMonth())).getOrDefault(envelope, Money.ZERO);
            if (previous != null && previous.getEnvelope() == envelope
                    && !YearMonth.from(previous.getMovementDate()).isAfter(period)) {
                balance = balance.add(previous.getAmount());
            }
            min = min == null ? balance : min.min(balance);
        }
        return min;
    }

    private static boolean increases(EnvelopeMovement previous, Envelope envelope, BigDecimal amount, LocalDate date) {
        return previous.getEnvelope() != envelope
                || amount.compareTo(previous.getAmount()) > 0
                || YearMonth.from(date).isBefore(YearMonth.from(previous.getMovementDate()));
    }

    private static Map<Envelope, BigDecimal> net(List<Object[]> rows) {
        Map<Envelope, BigDecimal> result = new EnumMap<>(Envelope.class);
        for (Object[] row : rows) {
            BigDecimal amount = (BigDecimal) row[2];
            BigDecimal signed = row[1] == MovementType.IN ? amount : amount.negate();
            result.merge((Envelope) row[0], Money.normalize(signed), BigDecimal::add);
        }
        return result;
    }

    private static Map<Envelope, BigDecimal[]> inOut(List<Object[]> rows) {
        Map<Envelope, BigDecimal[]> result = new EnumMap<>(Envelope.class);
        for (Object[] row : rows) {
            BigDecimal[] io = result.computeIfAbsent((Envelope) row[0], e -> new BigDecimal[]{Money.ZERO, Money.ZERO});
            int index = row[1] == MovementType.IN ? 0 : 1;
            io[index] = io[index].add(Money.normalize((BigDecimal) row[2]));
        }
        return result;
    }
}
