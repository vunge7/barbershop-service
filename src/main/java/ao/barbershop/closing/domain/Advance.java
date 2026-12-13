package ao.barbershop.closing.domain;

import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Adiantamento pago a um sócio ou a um profissional durante o mês. */
@Entity
@Table(name = "advance")
public class Advance extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "partner_id", updatable = false)
    private UUID partnerId;

    @Column(name = "professional_id", updatable = false)
    private UUID professionalId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "advance_date", nullable = false)
    private LocalDate advanceDate;

    private String description;

    @Column(name = "in_cash", nullable = false, updatable = false)
    private boolean inCash;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    protected Advance() {
    }

    public Advance(UUID partnerId, UUID professionalId, BigDecimal amount, LocalDate advanceDate, String description,
                   boolean inCash, UUID createdBy) {
        this.partnerId = partnerId;
        this.professionalId = professionalId;
        this.amount = Money.normalize(amount);
        this.advanceDate = advanceDate;
        this.description = description;
        this.inCash = inCash;
        this.createdBy = createdBy;
    }

    public UUID getId() { return id; }
    public UUID getPartnerId() { return partnerId; }
    public UUID getProfessionalId() { return professionalId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getAdvanceDate() { return advanceDate; }
    public String getDescription() { return description; }
    public boolean isInCash() { return inCash; }
    public UUID getCreatedBy() { return createdBy; }
}
