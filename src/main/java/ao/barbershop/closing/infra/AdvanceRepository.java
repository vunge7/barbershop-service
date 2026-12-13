package ao.barbershop.closing.infra;

import ao.barbershop.closing.domain.Advance;
import ao.barbershop.shared.persistence.TenantRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface AdvanceRepository extends TenantRepository<Advance> {

    List<Advance> findByAdvanceDateBetweenOrderByAdvanceDateAsc(LocalDate from, LocalDate to);

    /** Total dos adiantamentos até uma data (inclusive); null se não houver nenhum. */
    @Query("select sum(a.amount) from Advance a where a.advanceDate <= :to")
    BigDecimal totalUntil(@Param("to") LocalDate to);
}
