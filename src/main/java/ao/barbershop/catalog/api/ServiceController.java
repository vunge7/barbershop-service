package ao.barbershop.catalog.api;

import ao.barbershop.catalog.CatalogService;
import ao.barbershop.catalog.CatalogService.ServiceData;
import ao.barbershop.catalog.ServiceSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceController {

    public record ServiceRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 60) String category,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal price,
            @Positive Integer durationMin,
            Boolean active) {

        ServiceData toData() {
            return new ServiceData(name, category, price, durationMin, active == null || active);
        }
    }

    private final CatalogService service;

    public ServiceController(CatalogService service) {
        this.service = service;
    }

    /** Todos os papéis podem ler o catálogo. */
    @GetMapping
    public List<ServiceSummary> list(@RequestParam(defaultValue = "false") boolean active) {
        return service.list(active);
    }

    @GetMapping("/{id}")
    public ServiceSummary get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ServiceSummary create(@Valid @RequestBody ServiceRequest request) {
        return service.create(request.toData());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ServiceSummary update(@PathVariable UUID id, @Valid @RequestBody ServiceRequest request) {
        return service.update(id, request.toData());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
