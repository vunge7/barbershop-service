package ao.barbershop.loans.domain;

import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Reembolso (parcial ou total) de um empréstimo; debita o envelope do empréstimo. */
@Entity
@Table(name = "loan_repayment")
public class LoanRepayment extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "loan_id", nullable = false, updatable = false)
    private UUID loanId;

    @Column(nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "repayment_date", nullable = false, updatable = false)
    private LocalDate repaymentDate;

    private String description;

    @Column(name = "in_cash", nullable = false, updatable = false)
    private boolean inCash;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected LoanRepayment() {
    }

    public LoanRepayment(UUID loanId, BigDecimal amount, LocalDate repaymentDate, String description, boolean inCash,
                         UUID createdBy) {
        this.loanId = loanId;
        this.amount = Money.normalize(amount);
        this.repaymentDate = repaymentDate;
        this.description = description;
        this.inCash = inCash;
        this.createdBy = createdBy;
    }

    public UUID getId() { return id; }
    public UUID getLoanId() { return loanId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getRepaymentDate() { return repaymentDate; }
    public String getDescription() { return description; }
    public boolean isInCash() { return inCash; }
    public UUID getCreatedBy() { return createdBy; }
}
