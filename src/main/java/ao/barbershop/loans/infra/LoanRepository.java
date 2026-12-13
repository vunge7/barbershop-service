package ao.barbershop.loans.infra;

import ao.barbershop.loans.domain.Loan;
import ao.barbershop.shared.persistence.TenantRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoanRepository extends TenantRepository<Loan> {

    List<Loan> findAllByOrderByLoanDateDescCreatedAtDesc();

    /** Bloqueia o empréstimo até ao fim da transacção: dois reembolsos em simultâneo não excedem a dívida. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Loan l where l.id = :id")
    Optional<Loan> lockById(@Param("id") UUID id);

    /** Total recebido em empréstimos até uma data (inclusive); null se não houver nenhum. */
    @Query("select sum(l.amount) from Loan l where l.loanDate <= :to")
    BigDecimal totalUntil(@Param("to") LocalDate to);
}
