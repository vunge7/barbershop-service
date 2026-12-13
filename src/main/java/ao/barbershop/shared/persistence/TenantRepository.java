package ao.barbershop.shared.persistence;

import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.tenant.TenantEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/**
 * Repositório base das entidades com tenant. O findById por omissão (EntityManager.find) ignora os
 * filtros Hibernate, por isso é substituído por uma consulta JPQL, à qual o "tenantFilter" se aplica.
 */
@NoRepositoryBean
public interface TenantRepository<T extends TenantEntity> extends JpaRepository<T, UUID> {

    @Override
    @Query("select e from #{#entityName} e where e.id = :id")
    Optional<T> findById(@Param("id") UUID id);

    default T getRequired(UUID id) {
        return findById(id).orElseThrow(() -> new NotFoundException("Registo não encontrado."));
    }
}
