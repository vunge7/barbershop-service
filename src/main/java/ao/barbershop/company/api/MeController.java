package ao.barbershop.company.api;

import ao.barbershop.company.CurrentUserService;
import ao.barbershop.company.UserService;
import ao.barbershop.company.UserSummary;
import ao.barbershop.company.domain.Tenant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final CurrentUserService currentUser;
    private final UserService userService;

    public MeController(CurrentUserService currentUser, UserService userService) {
        this.currentUser = currentUser;
        this.userService = userService;
    }

    @GetMapping
    public MeResponse me() {
        UserSummary user = currentUser.current();
        Tenant tenant = userService.currentTenant();
        return new MeResponse(user.id(), user.name(), user.email(), user.phone(),
                user.roles().stream().map(Enum::name).sorted().toList(),
                MeResponse.TenantInfo.of(tenant));
    }
}
