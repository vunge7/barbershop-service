package ao.barbershop.company.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A empresa cliente do SaaS. Não estende TenantEntity: é o próprio tenant. */
@Entity
@Table(name = "tenant")
public class Tenant {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "tax_id")
    private String taxId;

    private String phone;

    @Column(nullable = false)
    private String plan;

    @Column(nullable = false)
    private String status;

    @Enumerated(EnumType.STRING)
    @Column(name = "business_type", nullable = false)
    private BusinessType businessType;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected Tenant() {
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getTaxId() { return taxId; }
    public String getPhone() { return phone; }
    public String getPlan() { return plan; }
    public String getStatus() { return status; }
    public BusinessType getBusinessType() { return businessType; }
    public Instant getCreatedAt() { return createdAt; }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public void changeBusinessType(BusinessType businessType) {
        this.businessType = businessType;
    }
}
