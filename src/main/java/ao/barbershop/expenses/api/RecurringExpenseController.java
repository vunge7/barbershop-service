package ao.barbershop.expenses.api;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.RecurringExpenseService;
import ao.barbershop.expenses.RecurringExpenseService.RecurringInput;
import ao.barbershop.expenses.domain.RecurringExpense;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recurring-expenses")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class RecurringExpenseController {

    public record RecurringRequest(
            @NotNull UUID categoryId,
            @NotBlank @Size(max = 200) String description,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull @Min(1) @Max(31) Integer dayOfMonth,
            Envelope envelope,
            Boolean active) {

        RecurringInput toInput() {
            return new RecurringInput(categoryId, description, amount, dayOfMonth, envelope, active == null || active);
        }
    }

    public record RecurringResponse(UUID id, UUID categoryId, String description, BigDecimal amount, int dayOfMonth,
                                    Envelope envelope, boolean active) {

        static RecurringResponse of(RecurringExpense r) {
            return new RecurringResponse(r.getId(), r.getCategoryId(), r.getDescription(), r.getAmount(),
                    r.getDayOfMonth(), r.getEnvelope(), r.isActive());
        }
    }

    public record GenerateResponse(YearMonth period, int created, int skipped) {
    }

    private final RecurringExpenseService service;
    private final Clock clock;

    public RecurringExpenseController(RecurringExpenseService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @GetMapping
    public List<RecurringResponse> list() {
        return service.list().stream().map(RecurringResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecurringResponse create(@Valid @RequestBody RecurringRequest request) {
        return RecurringResponse.of(service.create(request.toInput()));
    }

    @PutMapping("/{id}")
    public RecurringResponse update(@PathVariable UUID id, @Valid @RequestBody RecurringRequest request) {
        return RecurringResponse.of(service.update(id, request.toInput()));
    }

    /** Gera já as despesas do mês (o mesmo que a tarefa diária); pode correr várias vezes. */
    @PostMapping("/generate")
    public GenerateResponse generate(@RequestParam(required = false) YearMonth period) {
        YearMonth target = period == null ? YearMonth.now(clock) : period;
        RecurringExpenseService.GenerateResult result = service.generate(target);
        return new GenerateResponse(target, result.created(), result.skipped());
    }
}
