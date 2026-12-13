package ao.barbershop.expenses.infra;

import ao.barbershop.expenses.domain.RecurringExpense;
import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;

public interface RecurringExpenseRepository extends TenantRepository<RecurringExpense> {

    List<RecurringExpense> findAllByOrderByDayOfMonthAscDescriptionAsc();

    List<RecurringExpense> findByActiveTrue();
}
