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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/** Despesa que se repete todos os meses (renda, internet, ...). */
@Entity
@Table(name = "recurring_expense")
public class RecurringExpense extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "day_of_month", nullable = false)
    private int dayOfMonth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Envelope envelope;

    @Column(nullable = false)
    private boolean active = true;

    protected RecurringExpense() {
    }

    public RecurringExpense(UUID categoryId, String description, BigDecimal amount, int dayOfMonth, Envelope envelope) {
        update(categoryId, description, amount, dayOfMonth, envelope, true);
    }

    public void update(UUID categoryId, String description, BigDecimal amount, int dayOfMonth, Envelope envelope,
                       boolean active) {
        this.categoryId = categoryId;
        this.description = description;
        this.amount = Money.normalize(amount);
        this.dayOfMonth = dayOfMonth;
        this.envelope = envelope;
        this.active = active;
    }

    /** Data da despesa num mês; o dia 31 num mês de 30 dias passa para o último dia. */
    public LocalDate dateIn(YearMonth period) {
        return period.atDay(Math.min(dayOfMonth, period.lengthOfMonth()));
    }

    public UUID getId() { return id; }
    public UUID getCategoryId() { return categoryId; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public int getDayOfMonth() { return dayOfMonth; }
    public Envelope getEnvelope() { return envelope; }
    public boolean isActive() { return active; }
}
