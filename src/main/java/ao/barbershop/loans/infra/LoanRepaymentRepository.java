package ao.barbershop.loans.infra;

import ao.barbershop.loans.domain.LoanRepayment;
import ao.barbershop.shared.persistence.TenantRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface LoanRepaymentRepository extends TenantRepository<LoanRepayment> {

    List<LoanRepayment> findAllByOrderByRepaymentDateAscCreatedAtAsc();

    List<LoanRepayment> findByLoanId(UUID loanId);

    List<LoanRepayment> findByRepaymentDateOrderByCreatedAtAsc(LocalDate repaymentDate);

    boolean existsByLoanId(UUID loanId);

    /** Total reembolsado até uma data (inclusive); null se não houver nenhum. */
    @Query("select sum(r.amount) from LoanRepayment r where r.repaymentDate <= :to")
    BigDecimal totalUntil(@Param("to") LocalDate to);
}
