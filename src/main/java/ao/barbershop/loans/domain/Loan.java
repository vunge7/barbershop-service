package ao.barbershop.loans.domain;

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

/** Empréstimo para reforço do caixa, feito por um sócio ou por um terceiro, creditado num envelope. */
@Entity
@Table(name = "loan")
public class Loan extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "partner_id", updatable = false)
    private UUID partnerId;

    @Column(name = "lender_name", updatable = false)
    private String lenderName;

    @Column(nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "loan_date", nullable = false, updatable = false)
    private LocalDate loanDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Envelope envelope;

    private String description;

    @Column(name = "in_cash", nullable = false, updatable = false)
    private boolean inCash;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    protected Loan() {
    }

    public Loan(UUID partnerId, String lenderName, BigDecimal amount, LocalDate loanDate, Envelope envelope,
                String description, boolean inCash, UUID createdBy) {
        this.partnerId = partnerId;
        this.lenderName = lenderName;
        this.amount = Money.normalize(amount);
        this.loanDate = loanDate;
        this.envelope = envelope;
        this.description = description;
        this.inCash = inCash;
        this.createdBy = createdBy;
    }

    public UUID getId() { return id; }
    public UUID getPartnerId() { return partnerId; }
    public String getLenderName() { return lenderName; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getLoanDate() { return loanDate; }
    public Envelope getEnvelope() { return envelope; }
    public String getDescription() { return description; }
    public boolean isInCash() { return inCash; }
    public UUID getCreatedBy() { return createdBy; }
}
