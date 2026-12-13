package ao.barbershop.expenses.domain;

import ao.barbershop.expenses.Envelope;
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
import java.util.UUID;

@Entity
@Table(name = "envelope_movement")
public class EnvelopeMovement extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Envelope envelope;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MovementType type;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "reference_type", nullable = false)
    private ReferenceType referenceType;

    @Column(name = "reference_id", nullable = false)
    private UUID referenceId;

    protected EnvelopeMovement() {
    }

    public EnvelopeMovement(Envelope envelope, MovementType type, BigDecimal amount, LocalDate movementDate,
                            ReferenceType referenceType, UUID referenceId) {
        this.envelope = envelope;
        this.type = type;
        this.amount = amount;
        this.movementDate = movementDate;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
    }

    public void update(Envelope envelope, BigDecimal amount, LocalDate movementDate) {
        this.envelope = envelope;
        this.amount = amount;
        this.movementDate = movementDate;
    }

    public UUID getId() { return id; }
    public Envelope getEnvelope() { return envelope; }
    public MovementType getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getMovementDate() { return movementDate; }
    public ReferenceType getReferenceType() { return referenceType; }
    public UUID getReferenceId() { return referenceId; }
}
