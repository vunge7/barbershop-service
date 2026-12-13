package ao.barbershop.expenses.api;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.domain.CategoryType;
import ao.barbershop.expenses.domain.ExpenseCategory;

import java.util.UUID;

public record ExpenseCategoryResponse(UUID id, String name, CategoryType type, Envelope defaultEnvelope) {

    static ExpenseCategoryResponse of(ExpenseCategory c) {
        return new ExpenseCategoryResponse(c.getId(), c.getName(), c.getType(), c.getDefaultEnvelope());
    }
}
