package ao.barbershop.expenses.infra;

import ao.barbershop.expenses.domain.EnvelopeMovement;
import ao.barbershop.expenses.domain.ReferenceType;
import ao.barbershop.shared.persistence.TenantRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnvelopeMovementRepository extends TenantRepository<EnvelopeMovement> {

    Optional<EnvelopeMovement> findByReferenceTypeAndReferenceId(ReferenceType referenceType, UUID referenceId);

    List<EnvelopeMovement> findAllByReferenceTypeAndReferenceId(ReferenceType referenceType, UUID referenceId);

    /** Totais por envelope e tipo num intervalo de datas: linhas [envelope, type, sum]. */
    @Query("""
            select m.envelope, m.type, sum(m.amount) from EnvelopeMovement m
            where m.movementDate >= :from and m.movementDate <= :to
            group by m.envelope, m.type""")
    List<Object[]> totals(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
