package ao.barbershop.expenses;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ExpenseView(UUID id, UUID categoryId, String categoryName, String description, BigDecimal amount,
                          LocalDate expenseDate, Envelope envelope, boolean inCash, boolean hasReceipt, UUID recurringExpenseId,
                          UUID createdBy, String createdByName) {
}
