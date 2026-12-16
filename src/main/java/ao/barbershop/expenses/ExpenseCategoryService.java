package ao.barbershop.expenses;

import ao.barbershop.expenses.domain.CategoryType;
import ao.barbershop.expenses.domain.ExpenseCategory;
import ao.barbershop.expenses.infra.ExpenseCategoryRepository;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ExpenseCategoryService {

    private final ExpenseCategoryRepository categories;

    public ExpenseCategoryService(ExpenseCategoryRepository categories) {
        this.categories = categories;
    }

    public List<ExpenseCategory> list() {
        return categories.findAllByOrderByNameAsc();
    }

    public ExpenseCategory get(UUID id) {
        return categories.findById(id).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
    }

    @Transactional
    public ExpenseCategory create(String name, CategoryType type, Envelope defaultEnvelope) {
        EnvelopeService.checkNotSalaries(defaultEnvelope);
        if (categories.existsByNameIgnoreCase(name.trim())) {
            throw new ConflictException("Já existe uma categoria com este nome.");
        }
        return categories.save(new ExpenseCategory(name.trim(), type, defaultEnvelope));
    }

    @Transactional
    public ExpenseCategory update(UUID id, String name, CategoryType type, Envelope defaultEnvelope) {
        EnvelopeService.checkNotSalaries(defaultEnvelope);
        ExpenseCategory category = get(id);
        if (!category.getName().equalsIgnoreCase(name.trim()) && categories.existsByNameIgnoreCase(name.trim())) {
            throw new ConflictException("Já existe uma categoria com este nome.");
        }
        category.update(name.trim(), type, defaultEnvelope);
        return category;
    }

    @Transactional
    public void delete(UUID id) {
        categories.delete(get(id));
        // Categoria com despesas não pode ser apagada (chave estrangeira)
        categories.flush();
    }
}
