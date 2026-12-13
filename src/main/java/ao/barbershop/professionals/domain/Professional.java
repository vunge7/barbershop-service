package ao.barbershop.professionals.domain;

import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "professional")
public class Professional extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false)
    private String name;

    private String specialty;

    @Enumerated(EnumType.STRING)
    @Column(name = "pay_type", nullable = false)
    private PayType payType = PayType.COMMISSION;

    @Column(nullable = false)
    private boolean active = true;

    protected Professional() {
    }

    public Professional(String name, String specialty, PayType payType, UUID userId) {
        update(name, specialty, payType, userId, true);
    }

    public void update(String name, String specialty, PayType payType, UUID userId, boolean active) {
        this.name = name;
        this.specialty = specialty;
        this.payType = payType == null ? PayType.COMMISSION : payType;
        this.userId = userId;
        this.active = active;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public String getSpecialty() { return specialty; }
    public PayType getPayType() { return payType; }
    public boolean isActive() { return active; }
}
