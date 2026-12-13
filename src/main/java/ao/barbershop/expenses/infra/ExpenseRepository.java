package ao.barbershop.expenses.infra;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.domain.Expense;
import ao.barbershop.shared.persistence.TenantRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ExpenseRepository extends TenantRepository<Expense> {

    @Query("""
            select e from Expense e
            where e.expenseDate >= :from and e.expenseDate <= :to
              and (:categoryId is null or e.categoryId = :categoryId)
              and (:envelope is null or e.envelope = :envelope)
            order by e.expenseDate desc, e.createdAt desc""")
    List<Expense> search(@Param("from") LocalDate from, @Param("to") LocalDate to,
                         @Param("categoryId") UUID categoryId, @Param("envelope") Envelope envelope);

    /** Total das despesas até uma data (inclusive); null se não houver nenhuma. */
    @Query("select sum(e.amount) from Expense e where e.expenseDate <= :to")
    BigDecimal totalUntil(@Param("to") LocalDate to);

    boolean existsByRecurringExpenseIdAndExpenseDateBetween(UUID recurringExpenseId, LocalDate from, LocalDate to);
}
