package ao.barbershop.expenses.domain;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Despesa paga. Debita o envelope indicado (por omissão, o da categoria). */
@Entity
@Table(name = "expense")
public class Expense extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Envelope envelope;

    @Column(name = "in_cash", nullable = false)
    private boolean inCash;

    @Column(name = "receipt_key")
    private String receiptKey;

    @Column(name = "recurring_expense_id", updatable = false)
    private UUID recurringExpenseId;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    protected Expense() {
    }

    public Expense(UUID createdBy, UUID recurringExpenseId) {
        this.createdBy = createdBy;
        this.recurringExpenseId = recurringExpenseId;
    }

    public void define(UUID categoryId, String description, BigDecimal amount, LocalDate expenseDate, Envelope envelope,
                       boolean inCash) {
        this.categoryId = categoryId;
        this.description = description;
        this.amount = Money.normalize(amount);
        this.expenseDate = expenseDate;
        this.envelope = envelope;
        this.inCash = inCash;
    }

    public void setReceiptKey(String receiptKey) {
        this.receiptKey = receiptKey;
    }

    public UUID getId() { return id; }
    public UUID getCategoryId() { return categoryId; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public Envelope getEnvelope() { return envelope; }
    public boolean isInCash() { return inCash; }
    public String getReceiptKey() { return receiptKey; }
    public UUID getRecurringExpenseId() { return recurringExpenseId; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
