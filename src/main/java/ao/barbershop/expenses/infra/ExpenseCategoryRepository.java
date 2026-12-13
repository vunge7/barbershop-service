package ao.barbershop.expenses.infra;

import ao.barbershop.expenses.domain.ExpenseCategory;
import ao.barbershop.shared.persistence.TenantRepository;

import java.util.List;

public interface ExpenseCategoryRepository extends TenantRepository<ExpenseCategory> {

    List<ExpenseCategory> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
