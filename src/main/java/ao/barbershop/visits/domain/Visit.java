package ao.barbershop.visits.domain;

import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Atendimento: um cliente servido por um profissional. O total é sempre a soma dos itens. */
@Entity
@Table(name = "visit")
public class Visit extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "professional_id", nullable = false)
    private UUID professionalId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "visited_at", nullable = false)
    private Instant visitedAt;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal total = Money.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VisitStatus status = VisitStatus.COMPLETED;

    @Column(name = "void_reason")
    private String voidReason;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @Column(name = "receipt_key")
    private String receiptKey;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Version
    private int version;

    @OneToMany(mappedBy = "visit", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("price desc")
    private List<VisitItem> items = new ArrayList<>();

    protected Visit() {
    }

    public Visit(UUID createdBy) {
        this.createdBy = createdBy;
    }

    /**
     * Define (ou redefine) os dados do atendimento.
     * @param itemPrices pares (serviço, preço copiado do catálogo); o mesmo serviço pode repetir-se
     */
    public void define(UUID professionalId, UUID customerId, Instant visitedAt, PaymentMethod paymentMethod,
                       List<Map.Entry<UUID, BigDecimal>> itemPrices) {
        ensureNotVoided();
        if (itemPrices.isEmpty()) {
            throw new BusinessRuleException("O atendimento tem de ter pelo menos um serviço.");
        }
        this.professionalId = professionalId;
        this.customerId = customerId;
        this.visitedAt = visitedAt;
        this.paymentMethod = paymentMethod;
        this.items.clear();
        itemPrices.forEach(e -> items.add(new VisitItem(this, e.getKey(), Money.normalize(e.getValue()))));
        this.total = items.stream().map(VisitItem::getPrice).reduce(Money.ZERO, BigDecimal::add);
    }

    public void voidVisit(String reason, UUID by, Instant at) {
        ensureNotVoided();
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("Indique o motivo da anulação.");
        }
        this.status = VisitStatus.VOIDED;
        this.voidReason = reason.trim();
        this.voidedBy = by;
        this.voidedAt = at;
    }

    public void setReceiptKey(String receiptKey) {
        this.receiptKey = receiptKey;
    }

    private void ensureNotVoided() {
        if (status == VisitStatus.VOIDED) {
            throw new BusinessRuleException("Este atendimento está anulado e não pode ser alterado.");
        }
    }

    public UUID getId() { return id; }
    public UUID getProfessionalId() { return professionalId; }
    public UUID getCustomerId() { return customerId; }
    public Instant getVisitedAt() { return visitedAt; }
    public BigDecimal getTotal() { return total; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public VisitStatus getStatus() { return status; }
    public String getVoidReason() { return voidReason; }
    public Instant getVoidedAt() { return voidedAt; }
    public UUID getVoidedBy() { return voidedBy; }
    public String getReceiptKey() { return receiptKey; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public List<VisitItem> getItems() { return List.copyOf(items); }
}
