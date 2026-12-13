package ao.barbershop.professionals.api;

import ao.barbershop.professionals.ProfessionalService;
import ao.barbershop.professionals.ProfessionalService.ProfessionalData;
import ao.barbershop.professionals.ProfessionalSummary;
import ao.barbershop.professionals.domain.PayType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/professionals")
public class ProfessionalController {

    public record ProfessionalRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 100) String specialty,
            PayType payType,
            UUID userId,
            Boolean active) {

        ProfessionalData toData() {
            return new ProfessionalData(name, specialty, payType, userId, active == null || active);
        }
    }

    private final ProfessionalService service;

    public ProfessionalController(ProfessionalService service) {
        this.service = service;
    }

    /** O caixa também lê a lista, para escolher o profissional ao registar um atendimento. */
    @GetMapping
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public List<ProfessionalSummary> list(@RequestParam(defaultValue = "false") boolean active) {
        return service.list(active);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public ProfessionalSummary get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ProfessionalSummary create(@Valid @RequestBody ProfessionalRequest request) {
        return service.create(request.toData());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ProfessionalSummary update(@PathVariable UUID id, @Valid @RequestBody ProfessionalRequest request) {
        return service.update(id, request.toData());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
