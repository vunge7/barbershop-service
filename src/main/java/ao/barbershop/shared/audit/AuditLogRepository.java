package ao.barbershop.shared.audit;

import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends TenantRepository<AuditLog> {

    List<AuditLog> findByEntityAndEntityIdOrderByCreatedAtAsc(String entity, UUID entityId);
}
