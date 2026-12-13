package ao.barbershop.company.api;

import ao.barbershop.company.UserService;
import ao.barbershop.company.UserService.NewUserData;
import ao.barbershop.company.UserService.UserData;
import ao.barbershop.company.UserSummary;
import ao.barbershop.shared.security.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
import java.util.Set;
import java.util.UUID;

/**
 * Utilizadores do tenant: lista (para ligar sócios e profissionais) e criação, alteração e remoção por sócios
 * e gerentes. O tenant vem sempre do token de quem faz o pedido.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    public record UserRequest(
            @NotBlank @Size(max = 150) String name,
            @Email @Size(max = 150) String email,
            @Size(max = 30) String phone,
            @NotNull Boolean active,
            @NotEmpty Set<Role> roles) {

        UserData toData() {
            return new UserData(name, email, phone, active, roles);
        }
    }

    public record CreateUserRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{3,50}",
                    message = "Use 3 a 50 letras, números, pontos, hífens ou sublinhados.") String username,
            @NotBlank @Size(max = 150) String name,
            @Email @Size(max = 150) String email,
            @Size(max = 30) String phone,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotEmpty Set<Role> roles) {

        NewUserData toData() {
            return new NewUserData(username, name, email, phone, password, roles);
        }
    }

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public List<UserSummary> list() {
        return userService.list();
    }

    /** A palavra-passe inicial é temporária: o Keycloak pede uma nova no primeiro login. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public UserSummary create(@Valid @RequestBody CreateUserRequest request) {
        return userService.create(request.toData());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public UserSummary update(@PathVariable UUID id, @Valid @RequestBody UserRequest request) {
        return userService.update(id, request.toData());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public void delete(@PathVariable UUID id) {
        userService.delete(id);
    }
}
