package ao.barbershop.cashregister.domain;

import ao.barbershop.shared.error.BusinessRuleException;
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

/**
 * Caixa de um dia: abre com o fundo de troco e fecha com a contagem do numerário.
 * A diferença (contado − esperado) fica registada; negativa é quebra, positiva é sobra.
 */
@Entity
@Table(name = "cash_session")
public class CashSession extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "business_date", nullable = false, updatable = false)
    private LocalDate businessDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CashSessionStatus status;

    @Column(name = "opening_float", nullable = false, precision = 14, scale = 2)
    private BigDecimal openingFloat;

    @Column(name = "opened_by")
    private UUID openedBy;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "counted_cash", precision = 14, scale = 2)
    private BigDecimal countedCash;

    @Column(name = "expected_cash", precision = 14, scale = 2)
    private BigDecimal expectedCash;

    @Column(precision = 14, scale = 2)
    private BigDecimal difference;

    @Column(name = "closing_notes")
    private String closingNotes;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    private int version;

    protected CashSession() {
    }

    public CashSession(LocalDate businessDate, BigDecimal openingFloat, UUID openedBy, Instant openedAt) {
        if (openingFloat == null || openingFloat.signum() < 0) {
            throw new BusinessRuleException("O fundo de troco não pode ser negativo.");
        }
        this.businessDate = businessDate;
        this.status = CashSessionStatus.OPEN;
        this.openingFloat = Money.normalize(openingFloat);
        this.openedBy = openedBy;
        this.openedAt = openedAt;
    }

    /** Fecha o caixa; com diferença entre o contado e o esperado, as observações são obrigatórias. */
    public void close(BigDecimal counted, BigDecimal expected, String notes, UUID by, Instant at) {
        if (status != CashSessionStatus.OPEN) {
            throw new BusinessRuleException("O caixa deste dia já está fechado.");
        }
        if (counted == null || counted.signum() < 0) {
            throw new BusinessRuleException("O numerário contado não pode ser negativo.");
        }
        BigDecimal diff = Money.normalize(counted).subtract(Money.normalize(expected));
        String cleanNotes = notes == null || notes.isBlank() ? null : notes.trim();
        if (diff.signum() != 0 && cleanNotes == null) {
            throw new BusinessRuleException("O numerário contado difere do esperado em " + Money.format(diff)
                    + ". Explique a diferença nas observações.");
        }
        this.countedCash = Money.normalize(counted);
        this.expectedCash = Money.normalize(expected);
        this.difference = diff;
        this.closingNotes = cleanNotes;
        this.closedBy = by;
        this.closedAt = at;
        this.status = CashSessionStatus.CLOSED;
    }

    /** Reabre um caixa fechado; a contagem anterior fica só na auditoria. */
    public void reopen() {
        if (status != CashSessionStatus.CLOSED) {
            throw new BusinessRuleException("O caixa deste dia não está fechado.");
        }
        this.status = CashSessionStatus.OPEN;
        this.countedCash = null;
        this.expectedCash = null;
        this.difference = null;
        this.closingNotes = null;
        this.closedBy = null;
        this.closedAt = null;
    }

    public UUID getId() { return id; }
    public LocalDate getBusinessDate() { return businessDate; }
    public CashSessionStatus getStatus() { return status; }
    public BigDecimal getOpeningFloat() { return openingFloat; }
    public UUID getOpenedBy() { return openedBy; }
    public Instant getOpenedAt() { return openedAt; }
    public BigDecimal getCountedCash() { return countedCash; }
    public BigDecimal getExpectedCash() { return expectedCash; }
    public BigDecimal getDifference() { return difference; }
    public String getClosingNotes() { return closingNotes; }
    public UUID getClosedBy() { return closedBy; }
    public Instant getClosedAt() { return closedAt; }
}
