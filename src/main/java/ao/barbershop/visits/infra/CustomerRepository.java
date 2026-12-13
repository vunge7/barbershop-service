package ao.barbershop.visits.infra;

import ao.barbershop.shared.persistence.TenantRepository;
import ao.barbershop.visits.domain.Customer;
import org.springframework.data.domain.Limit;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends TenantRepository<Customer> {

    Optional<Customer> findByPhone(String phone);

    List<Customer> findByNameContainingIgnoreCaseOrPhoneContainingOrderByNameAsc(String name, String phone, Limit limit);
}
