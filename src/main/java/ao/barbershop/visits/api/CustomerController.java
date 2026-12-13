package ao.barbershop.visits.api;

import ao.barbershop.visits.VisitService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/customers")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
public class CustomerController {

    public record CustomerResponse(UUID id, String name, String phone) {
    }

    private final VisitService service;

    public CustomerController(VisitService service) {
        this.service = service;
    }

    /** Pesquisa por nome ou telefone (máximo 20 resultados). */
    @GetMapping
    public List<CustomerResponse> search(@RequestParam(defaultValue = "") String q) {
        return service.searchCustomers(q).stream()
                .map(c -> new CustomerResponse(c.getId(), c.getName(), c.getPhone())).toList();
    }
}
