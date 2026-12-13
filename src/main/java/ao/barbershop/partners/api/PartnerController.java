package ao.barbershop.partners.api;

import ao.barbershop.company.CurrentUserService;
import ao.barbershop.partners.PartnerService;
import ao.barbershop.partners.PartnerSummary;
import ao.barbershop.shared.error.NotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
@RequestMapping("/api/v1/partners")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class PartnerController {

    public record CreatePartnerRequest(@NotNull UUID userId) {
    }

    public record UpdatePartnerRequest(@NotNull Boolean active) {
    }

    private final PartnerService service;
    private final CurrentUserService currentUser;

    public PartnerController(PartnerService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<PartnerSummary> list() {
        return service.list();
    }

    /** O sócio do utilizador autenticado (404 se não for sócio). */
    @GetMapping("/me")
    @PreAuthorize("hasRole('PARTNER')")
    public PartnerSummary me() {
        return service.findByUserId(currentUser.currentId())
                .orElseThrow(() -> new NotFoundException("O seu utilizador não está registado como sócio."));
    }

    @GetMapping("/{id}")
    public PartnerSummary get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartnerSummary create(@Valid @RequestBody CreatePartnerRequest request) {
        return service.create(request.userId());
    }

    @PutMapping("/{id}")
    public PartnerSummary update(@PathVariable UUID id, @Valid @RequestBody UpdatePartnerRequest request) {
        return service.setActive(id, request.active());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
