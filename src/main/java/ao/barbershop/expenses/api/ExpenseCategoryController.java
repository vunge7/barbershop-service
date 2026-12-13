package ao.barbershop.expenses.api;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.ExpenseCategoryService;
import ao.barbershop.expenses.domain.CategoryType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/expense-categories")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class ExpenseCategoryController {

    public record CategoryRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull CategoryType type,
            @NotNull Envelope defaultEnvelope) {
    }

    private final ExpenseCategoryService service;

    public ExpenseCategoryController(ExpenseCategoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<ExpenseCategoryResponse> list() {
        return service.list().stream().map(ExpenseCategoryResponse::of).toList();
    }

    @GetMapping("/{id}")
    public ExpenseCategoryResponse get(@PathVariable UUID id) {
        return ExpenseCategoryResponse.of(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseCategoryResponse create(@Valid @RequestBody CategoryRequest request) {
        return ExpenseCategoryResponse.of(service.create(request.name(), request.type(), request.defaultEnvelope()));
    }

    @PutMapping("/{id}")
    public ExpenseCategoryResponse update(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
        return ExpenseCategoryResponse.of(
                service.update(id, request.name(), request.type(), request.defaultEnvelope()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
