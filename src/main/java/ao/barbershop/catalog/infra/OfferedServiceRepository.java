package ao.barbershop.catalog.infra;

import ao.barbershop.catalog.domain.OfferedService;
import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;

public interface OfferedServiceRepository extends TenantRepository<OfferedService> {

    List<OfferedService> findAllByOrderByCategoryAscNameAsc();

    List<OfferedService> findByActiveTrueOrderByCategoryAscNameAsc();
}
