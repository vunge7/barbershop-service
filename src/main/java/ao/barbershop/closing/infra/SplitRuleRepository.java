package ao.barbershop.closing.infra;

import ao.barbershop.closing.domain.SplitRule;
import ao.barbershop.shared.persistence.TenantRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface SplitRuleRepository extends TenantRepository<SplitRule> {

    @Query("""
            select r from SplitRule r
            where r.validFrom <= :date and (r.validTo is null or r.validTo >= :date)""")
    List<SplitRule> findInForce(@Param("date") LocalDate date);

    List<SplitRule> findByValidFrom(LocalDate validFrom);

    List<SplitRule> findAllByOrderByValidFromDesc();

    @Query("select max(r.validFrom) from SplitRule r")
    LocalDate findLatestValidFrom();
}
