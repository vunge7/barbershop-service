package ao.barbershop.company.infra;

import ao.barbershop.company.domain.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenantJpaRepository extends JpaRepository<Tenant, UUID> {

    List<Tenant> findByStatus(String status);
}
