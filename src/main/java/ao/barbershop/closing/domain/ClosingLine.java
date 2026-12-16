package ao.barbershop.closing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "closing_line")
public class ClosingLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "closing_id")
    private MonthlyClosing closing;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SplitDestination destination;

    @Column(name = "partner_id")
    private UUID partnerId;

    @Column(name = "professional_id")
    private UUID professionalId;

    @Column(name = "base_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal baseAmount;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal percentage;

    @Column(name = "gross_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal grossAmount;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal advances;

    @Column(name = "net_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "paid_at")
    private Instant paidAt;

    protected ClosingLine() {
    }

    ClosingLine(MonthlyClosing closing, SplitCalculator.Line line) {
        this.closing = closing;
        this.destination = line.destination();
        this.partnerId = line.partnerId();
        this.professionalId = line.professionalId();
        this.baseAmount = line.baseAmount();
        this.percentage = line.percentage();
        this.grossAmount = line.grossAmount();
        this.advances = line.advances();
        this.netAmount = line.netAmount();
    }

    public void markPaid(Instant when) {
        this.paidAt = when;
    }

    /** Mesmos valores que uma linha calculada (para detectar dados desactualizados). */
    boolean sameAs(SplitCalculator.Line line) {
        return destination == line.destination()
                && java.util.Objects.equals(partnerId, line.partnerId())
                && java.util.Objects.equals(professionalId, line.professionalId())
                && grossAmount.compareTo(line.grossAmount()) == 0
                && advances.compareTo(line.advances()) == 0;
    }

    /** Salário de um profissional: pago pelo envelope dos salários, fora da divisão da receita. */
    public boolean isSalary() {
        return destination == SplitDestination.SALARIES && professionalId != null;
    }

    public UUID getId() { return id; }
    public SplitDestination getDestination() { return destination; }
    public UUID getPartnerId() { return partnerId; }
    public UUID getProfessionalId() { return professionalId; }
    public BigDecimal getBaseAmount() { return baseAmount; }
    public BigDecimal getPercentage() { return percentage; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public BigDecimal getAdvances() { return advances; }
    public BigDecimal getNetAmount() { return netAmount; }
    public Instant getPaidAt() { return paidAt; }
}
