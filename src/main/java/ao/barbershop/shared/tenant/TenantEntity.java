package ao.barbershop.shared.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;

import java.util.UUID;

/**
 * Base das entidades de negócio: o tenant_id é preenchido a partir do TenantContext ao gravar
 * e todas as consultas são filtradas pelo filtro Hibernate "tenantFilter".
 */
@MappedSuperclass
@FilterDef(name = TenantEntity.FILTER, parameters = @ParamDef(name = TenantEntity.PARAM, type = UUID.class),
        defaultCondition = "tenant_id = :" + TenantEntity.PARAM)
@Filter(name = TenantEntity.FILTER)
public abstract class TenantEntity {

    public static final String FILTER = "tenantFilter";
    public static final String PARAM = "tenantId";

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @PrePersist
    void assignTenant() {
        tenantId = TenantContext.require();
    }

    public UUID getTenantId() {
        return tenantId;
    }
}
