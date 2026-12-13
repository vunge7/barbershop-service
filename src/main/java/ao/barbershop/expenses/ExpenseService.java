package ao.barbershop.expenses;

import ao.barbershop.company.CurrentUserService;
import ao.barbershop.company.UserService;
import ao.barbershop.expenses.domain.Expense;
import ao.barbershop.expenses.domain.ExpenseCategory;
import ao.barbershop.expenses.infra.ExpenseRepository;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.period.PeriodGuard;
import ao.barbershop.shared.storage.ReceiptFiles;
import ao.barbershop.shared.storage.ReceiptLink;
import ao.barbershop.shared.storage.ReceiptStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Despesas pagas: cada despesa gera (e mantém actualizada) uma saída no envelope indicado. */
@Service
@Transactional(readOnly = true)
public class ExpenseService {

    public static final String AUDIT_ENTITY = "Expense";

    private static final Logger log = LoggerFactory.getLogger(ExpenseService.class);

    /** inCash: paga em numerário (sai da gaveta do caixa diário). */
    public record ExpenseInput(UUID categoryId, String description, BigDecimal amount, LocalDate expenseDate,
                               Envelope envelope, boolean inCash) {
    }

    private final ExpenseRepository expenses;
    private final ExpenseCategoryService categories;
    private final EnvelopeService envelopes;
    private final ReceiptStorage storage;
    private final CurrentUserService currentUser;
    private final UserService users;
    private final AuditService audit;
    private final PeriodGuard periods;

    public ExpenseService(ExpenseRepository expenses, ExpenseCategoryService categories, EnvelopeService envelopes,
                          ReceiptStorage storage, CurrentUserService currentUser, UserService users,
                          AuditService audit, PeriodGuard periods) {
        this.expenses = expenses;
        this.categories = categories;
        this.envelopes = envelopes;
        this.storage = storage;
        this.currentUser = currentUser;
        this.users = users;
        this.audit = audit;
        this.periods = periods;
    }

    public List<ExpenseView> list(LocalDate from, LocalDate to, UUID categoryId, Envelope envelope) {
        if (to.isBefore(from)) {
            throw new BusinessRuleException("A data final é anterior à data inicial.");
        }
        return toViews(expenses.search(from, to, categoryId, envelope));
    }

    public ExpenseView get(UUID id) {
        return toViews(List.of(load(id))).get(0);
    }

    /** Total pago em despesas desde o início até ao fim do mês, para o caixa. */
    public BigDecimal totalUntil(YearMonth period) {
        return Money.normalize(expenses.totalUntil(period.atEndOfMonth()));
    }

    @Transactional
    public ExpenseView create(ExpenseInput input) {
        return create(input, currentUser.currentUserId().orElse(null), null);
    }

    /** Usado também pela geração das despesas recorrentes (sem utilizador). */
    @Transactional
    public ExpenseView create(ExpenseInput input, UUID createdBy, UUID recurringExpenseId) {
        if (recurringExpenseId == null) {
            periods.checkOpen(input.expenseDate());
        } else {
            // As recorrentes (sem numerário) podem ser geradas com atraso para um dia já com o caixa fechado
            periods.checkOpen(YearMonth.from(input.expenseDate()));
        }
        ExpenseCategory category = categories.get(input.categoryId());
        Expense expense = new Expense(createdBy, recurringExpenseId);
        expense.define(category.getId(), input.description().trim(), input.amount(), input.expenseDate(),
                input.envelope() == null ? category.getDefaultEnvelope() : input.envelope(), input.inCash());
        expenses.save(expense);
        envelopes.recordExpense(expense.getId(), expense.getEnvelope(), expense.getAmount(), expense.getExpenseDate());
        ExpenseView view = get(expense.getId());
        audit.record(AUDIT_ENTITY, expense.getId(), AuditAction.CREATE, null, view);
        return view;
    }

    @Transactional
    public ExpenseView update(UUID id, ExpenseInput input) {
        Expense expense = load(id);
        ExpenseView before = get(id);
        periods.checkOpen(expense.getExpenseDate());
        periods.checkOpen(input.expenseDate());
        ExpenseCategory category = categories.get(input.categoryId());
        expense.define(category.getId(), input.description().trim(), input.amount(), input.expenseDate(),
                input.envelope() == null ? category.getDefaultEnvelope() : input.envelope(), input.inCash());
        envelopes.recordExpense(expense.getId(), expense.getEnvelope(), expense.getAmount(), expense.getExpenseDate());
        ExpenseView after = get(id);
        audit.record(AUDIT_ENTITY, expense.getId(), AuditAction.UPDATE, before, after);
        return after;
    }

    @Transactional
    public void delete(UUID id) {
        Expense expense = load(id);
        periods.checkOpen(expense.getExpenseDate());
        ExpenseView before = get(id);
        envelopes.removeExpense(id);
        expenses.delete(expense);
        audit.record(AUDIT_ENTITY, id, AuditAction.DELETE, before, null);
        if (expense.getReceiptKey() != null) {
            deleteQuietly(expense.getReceiptKey());
        }
    }

    /** Guarda o recibo no MinIO com o prefixo do tenant: {tenant}/receipts/{despesa}/{uuid}-{nome}. */
    @Transactional
    public ExpenseView attachReceipt(UUID id, String filename, String contentType, long size, InputStream content)
            throws IOException {
        Expense expense = load(id);
        periods.checkOpen(expense.getExpenseDate());
        ReceiptFiles.check(contentType, size);
        String key = ReceiptFiles.key("receipts", id, filename);
        storage.put(key, content, size, contentType);
        String previous = expense.getReceiptKey();
        expense.setReceiptKey(key);
        if (previous != null) {
            deleteQuietly(previous);
        }
        ExpenseView view = get(id);
        audit.record(AUDIT_ENTITY, id, AuditAction.UPDATE, Map.of("receipt", String.valueOf(previous)), Map.of("receipt", key));
        return view;
    }

    public ReceiptLink receiptLink(UUID id) {
        Expense expense = load(id);
        if (expense.getReceiptKey() == null) {
            throw new NotFoundException("Esta despesa não tem recibo.");
        }
        return new ReceiptLink(storage.presignedGetUrl(expense.getReceiptKey(), ReceiptFiles.URL_VALIDITY),
                ReceiptFiles.URL_VALIDITY);
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("Não foi possível apagar o recibo {}: {}", key, e.getMessage());
        }
    }

    private Expense load(UUID id) {
        return expenses.findById(id).orElseThrow(() -> new NotFoundException("Despesa não encontrada."));
    }

    private List<ExpenseView> toViews(List<Expense> found) {
        Map<UUID, String> names = categories.list().stream()
                .collect(Collectors.toMap(ExpenseCategory::getId, ExpenseCategory::getName));
        // Quem registou a despesa; as geradas pelas despesas recorrentes não têm utilizador
        Map<UUID, String> userNames = users.namesById(found.stream().map(Expense::getCreatedBy)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        return found.stream().map(e -> new ExpenseView(e.getId(), e.getCategoryId(),
                names.getOrDefault(e.getCategoryId(), "—"), e.getDescription(), e.getAmount(), e.getExpenseDate(),
                e.getEnvelope(), e.isInCash(), e.getReceiptKey() != null, e.getRecurringExpenseId(), e.getCreatedBy(),
                e.getCreatedBy() == null ? null : userNames.get(e.getCreatedBy()))).toList();
    }
}
