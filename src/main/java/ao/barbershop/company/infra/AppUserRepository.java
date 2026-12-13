package ao.barbershop.company.infra;

import ao.barbershop.company.domain.AppUser;
import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends TenantRepository<AppUser> {

    Optional<AppUser> findByAuthId(String authId);

    List<AppUser> findAllByOrderByNameAsc();
}
