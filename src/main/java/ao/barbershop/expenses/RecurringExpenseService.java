package ao.barbershop.expenses;

import ao.barbershop.expenses.domain.ExpenseCategory;
import ao.barbershop.expenses.domain.RecurringExpense;
import ao.barbershop.expenses.infra.ExpenseRepository;
import ao.barbershop.expenses.infra.RecurringExpenseRepository;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.period.PeriodGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class RecurringExpenseService {

    public record RecurringInput(UUID categoryId, String description, BigDecimal amount, int dayOfMonth,
                                 Envelope envelope, boolean active) {
    }

    /** created: despesas criadas; skipped: por gerar por falta de saldo no envelope. */
    public record GenerateResult(int created, int skipped) {
    }

    private final RecurringExpenseRepository recurring;
    private final ExpenseRepository expenses;
    private final ExpenseCategoryService categories;
    private final ExpenseService expenseService;
    private final EnvelopeService envelopes;
    private final PeriodGuard periods;

    public RecurringExpenseService(RecurringExpenseRepository recurring, ExpenseRepository expenses,
                                   ExpenseCategoryService categories, ExpenseService expenseService,
                                   EnvelopeService envelopes, PeriodGuard periods) {
        this.recurring = recurring;
        this.expenses = expenses;
        this.categories = categories;
        this.expenseService = expenseService;
        this.envelopes = envelopes;
        this.periods = periods;
    }

    public List<RecurringExpense> list() {
        return recurring.findAllByOrderByDayOfMonthAscDescriptionAsc();
    }

    public RecurringExpense get(UUID id) {
        return recurring.findById(id).orElseThrow(() -> new NotFoundException("Despesa recorrente não encontrada."));
    }

    @Transactional
    public RecurringExpense create(RecurringInput input) {
        ExpenseCategory category = categories.get(input.categoryId());
        RecurringExpense item = new RecurringExpense(category.getId(), input.description().trim(), input.amount(),
                input.dayOfMonth(), envelopeOf(input, category));
        item.update(item.getCategoryId(), item.getDescription(), item.getAmount(), item.getDayOfMonth(),
                item.getEnvelope(), input.active());
        return recurring.save(item);
    }

    @Transactional
    public RecurringExpense update(UUID id, RecurringInput input) {
        RecurringExpense item = get(id);
        ExpenseCategory category = categories.get(input.categoryId());
        item.update(category.getId(), input.description().trim(), input.amount(), input.dayOfMonth(),
                envelopeOf(input, category), input.active());
        return item;
    }

    /**
     * Cria as despesas do mês a partir das recorrências activas do tenant actual.
     * Idempotente: uma recorrência que já tem despesa no mês é ignorada (e há um índice único na base).
     * Uma recorrência sem saldo suficiente no envelope fica por gerar e é tentada de novo na próxima execução.
     */
    @Transactional
    public GenerateResult generate(YearMonth period) {
        if (periods.isClosed(period)) {
            return new GenerateResult(0, 0);
        }
        int created = 0;
        int skipped = 0;
        for (RecurringExpense item : recurring.findByActiveTrue()) {
            if (expenses.existsByRecurringExpenseIdAndExpenseDateBetween(item.getId(), period.atDay(1),
                    period.atEndOfMonth())) {
                continue;
            }
            // Verifica antes de criar: uma excepção dentro da transacção desfaria também as outras despesas
            if (envelopes.available(item.getEnvelope(), item.dateIn(period)).compareTo(item.getAmount()) < 0) {
                skipped++;
                continue;
            }
            expenseService.create(new ExpenseService.ExpenseInput(item.getCategoryId(), item.getDescription(),
                    item.getAmount(), item.dateIn(period), item.getEnvelope(), false), null, item.getId());
            created++;
        }
        return new GenerateResult(created, skipped);
    }

    private static Envelope envelopeOf(RecurringInput input, ExpenseCategory category) {
        Envelope envelope = input.envelope() == null ? category.getDefaultEnvelope() : input.envelope();
        EnvelopeService.checkNotSalaries(envelope);
        return envelope;
    }
}
