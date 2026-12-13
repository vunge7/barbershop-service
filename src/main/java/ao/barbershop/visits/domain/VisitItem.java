package ao.barbershop.visits.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Serviço prestado num atendimento; o preço é copiado do catálogo no momento do registo. */
@Entity
@Table(name = "visit_item")
public class VisitItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "visit_id")
    private Visit visit;

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal price;

    protected VisitItem() {
    }

    VisitItem(Visit visit, UUID serviceId, BigDecimal price) {
        this.visit = visit;
        this.serviceId = serviceId;
        this.price = price;
    }

    public UUID getId() { return id; }
    public UUID getServiceId() { return serviceId; }
    public BigDecimal getPrice() { return price; }
}
