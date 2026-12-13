package ao.barbershop.partners.infra;

import ao.barbershop.partners.domain.Partner;
import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PartnerRepository extends TenantRepository<Partner> {

    Optional<Partner> findByUserId(UUID userId);

    boolean existsByUserId(UUID userId);

    List<Partner> findByActiveTrue();
}
