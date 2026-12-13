package ao.barbershop.catalog.domain;

import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Serviço oferecido pelo salão (corte, barba, tranças, ...). Tabela "service". */
@Entity
@Table(name = "service")
public class OfferedService extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    private String category;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal price;

    @Column(name = "duration_min")
    private Integer durationMin;

    @Column(nullable = false)
    private boolean active = true;

    protected OfferedService() {
    }

    public OfferedService(String name, String category, BigDecimal price, Integer durationMin) {
        update(name, category, price, durationMin, true);
    }

    public void update(String name, String category, BigDecimal price, Integer durationMin, boolean active) {
        this.name = name;
        this.category = category;
        this.price = Money.normalize(price);
        this.durationMin = durationMin;
        this.active = active;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public BigDecimal getPrice() { return price; }
    public Integer getDurationMin() { return durationMin; }
    public boolean isActive() { return active; }
}
