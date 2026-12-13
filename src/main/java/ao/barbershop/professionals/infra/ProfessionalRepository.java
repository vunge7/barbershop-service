package ao.barbershop.professionals.infra;

import ao.barbershop.professionals.domain.Professional;
import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfessionalRepository extends TenantRepository<Professional> {

    List<Professional> findAllByOrderByNameAsc();

    List<Professional> findByActiveTrueOrderByNameAsc();

    Optional<Professional> findByUserId(UUID userId);
}
