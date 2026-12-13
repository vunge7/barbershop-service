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

import java.util.UUID;

@Entity
@Table(name = "expense_category")
public class ExpenseCategory extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategoryType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_envelope", nullable = false)
    private Envelope defaultEnvelope;

    protected ExpenseCategory() {
    }

    public ExpenseCategory(String name, CategoryType type, Envelope defaultEnvelope) {
        update(name, type, defaultEnvelope);
    }

    public void update(String name, CategoryType type, Envelope defaultEnvelope) {
        this.name = name;
        this.type = type;
        this.defaultEnvelope = defaultEnvelope;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public CategoryType getType() { return type; }
    public Envelope getDefaultEnvelope() { return defaultEnvelope; }
}
