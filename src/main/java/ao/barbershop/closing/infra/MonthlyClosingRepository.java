package ao.barbershop.closing.infra;

import ao.barbershop.closing.domain.ClosingStatus;
import ao.barbershop.closing.domain.MonthlyClosing;
import ao.barbershop.shared.persistence.TenantRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

public interface MonthlyClosingRepository extends TenantRepository<MonthlyClosing> {

    Optional<MonthlyClosing> findByPeriod(YearMonth period);

    boolean existsByPeriodAndStatus(YearMonth period, ClosingStatus status);

    List<MonthlyClosing> findAllByOrderByPeriodDesc();

    Optional<MonthlyClosing> findFirstByStatusOrderByPeriodDesc(ClosingStatus status);

    /** Valor líquido das linhas de sócios e profissionais marcadas como pagas antes de um instante. */
    @Query("""
            select sum(l.netAmount) from MonthlyClosing c join c.lines l
            where l.paidAt < :to
              and l.destination in (ao.barbershop.closing.domain.SplitDestination.PARTNER,
                                    ao.barbershop.closing.domain.SplitDestination.PROFESSIONALS)""")
    BigDecimal paidBefore(@Param("to") Instant to);
}
