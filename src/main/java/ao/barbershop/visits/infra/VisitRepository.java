package ao.barbershop.visits.infra;

import ao.barbershop.shared.persistence.TenantRepository;
import ao.barbershop.visits.domain.Visit;
import ao.barbershop.visits.domain.VisitStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface VisitRepository extends TenantRepository<Visit> {

    @Query("""
            select v from Visit v
            where v.visitedAt >= :from and v.visitedAt < :to
              and (:professionalId is null or v.professionalId = :professionalId)
              and (:status is null or v.status = :status)
            order by v.visitedAt desc""")
    List<Visit> search(@Param("from") Instant from, @Param("to") Instant to,
                       @Param("professionalId") UUID professionalId, @Param("status") VisitStatus status);

    /** Atendimentos anulados num intervalo (pela data da anulação, não do atendimento). */
    @Query("""
            select v from Visit v
            where v.status = ao.barbershop.visits.domain.VisitStatus.VOIDED
              and v.voidedAt >= :from and v.voidedAt < :to
            order by v.voidedAt desc""")
    List<Visit> voidedBetween(@Param("from") Instant from, @Param("to") Instant to);

    /** Receita (atendimentos COMPLETED) por profissional num intervalo: linhas [professionalId, total, count]. */
    @Query("""
            select v.professionalId, sum(v.total), count(v) from Visit v
            where v.status = ao.barbershop.visits.domain.VisitStatus.COMPLETED
              and v.visitedAt >= :from and v.visitedAt < :to
            group by v.professionalId""")
    List<Object[]> revenueByProfessional(@Param("from") Instant from, @Param("to") Instant to);

    /** Receita (atendimentos COMPLETED) por método de pagamento num intervalo: linhas [paymentMethod, total, count]. */
    @Query("""
            select v.paymentMethod, sum(v.total), count(v) from Visit v
            where v.status = ao.barbershop.visits.domain.VisitStatus.COMPLETED
              and v.visitedAt >= :from and v.visitedAt < :to
            group by v.paymentMethod""")
    List<Object[]> revenueByPaymentMethod(@Param("from") Instant from, @Param("to") Instant to);

    /** Receita (atendimentos COMPLETED) antes de um instante; null se não houver nenhum. */
    @Query("""
            select sum(v.total) from Visit v
            where v.status = ao.barbershop.visits.domain.VisitStatus.COMPLETED and v.visitedAt < :to""")
    BigDecimal revenueBefore(@Param("to") Instant to);
}
