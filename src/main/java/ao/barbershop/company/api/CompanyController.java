package ao.barbershop.company.api;

import ao.barbershop.company.UserService;
import ao.barbershop.company.domain.BusinessType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dados da empresa de quem faz o pedido (o tenant vem sempre do token). */
@RestController
@RequestMapping("/api/v1/company")
public class CompanyController {

    public record CompanyRequest(@NotNull BusinessType businessType) {
    }

    private final UserService userService;

    public CompanyController(UserService userService) {
        this.userService = userService;
    }

    @PutMapping
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public MeResponse.TenantInfo update(@Valid @RequestBody CompanyRequest request) {
        return MeResponse.TenantInfo.of(userService.changeBusinessType(request.businessType()));
    }
}
