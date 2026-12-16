package ao.barbershop.closing.domain;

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
@Table(name = "split_rule")
public class SplitRule extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SplitDestination destination;

    @Column(name = "partner_id")
    private UUID partnerId;

    /**
     * Em PROFESSIONALS: percentagem própria deste profissional (sem ele, é a percentagem base).
     * Em SALARIES: o profissional que recebe o salário (obrigatório).
     */
    @Column(name = "professional_id")
    private UUID professionalId;

    /** Nula só em SALARIES. */
    @Column(precision = 5, scale = 2)
    private BigDecimal percentage;

    /** Só em SALARIES: salário mensal. */
    @Column(precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    protected SplitRule() {
    }

    public SplitRule(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal percentage,
                     BigDecimal amount, LocalDate validFrom) {
        this.destination = destination;
        this.partnerId = partnerId;
        this.professionalId = professionalId;
        this.percentage = percentage;
        this.amount = amount;
        this.validFrom = validFrom;
    }

    public void endOn(LocalDate validTo) {
        this.validTo = validTo;
    }

    public UUID getId() { return id; }
    public SplitDestination getDestination() { return destination; }
    public UUID getPartnerId() { return partnerId; }
    public UUID getProfessionalId() { return professionalId; }
    public BigDecimal getPercentage() { return percentage; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
}
