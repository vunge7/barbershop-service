package ao.barbershop.company.domain;

import ao.barbershop.shared.security.Role;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Utilizador da aplicação, ligado ao utilizador Keycloak pelo auth_id (claim "sub"). */
@Entity
@Table(name = "app_user")
public class AppUser extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "auth_id", nullable = false, updatable = false)
    private String authId;

    @Column(nullable = false)
    private String name;

    private String phone;

    private String email;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "profile_updated_at")
    private Instant profileUpdatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false)
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = EnumSet.noneOf(Role.class);

    protected AppUser() {
    }

    public AppUser(String authId, String name, String email, Set<Role> roles) {
        this.authId = authId;
        this.name = name;
        this.email = email;
        this.roles = roles.isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(roles);
    }

    /** Utilizador criado por um sócio ou gerente (já criado também no Keycloak). */
    public AppUser(String authId, String name, String email, String phone, Set<Role> roles) {
        this(authId, name, email, roles);
        this.phone = phone;
    }

    /**
     * Sincroniza nome, email e papéis com o token; devolve true se algo mudou. Um token emitido antes da
     * última alteração feita na aplicação traz dados antigos e é ignorado.
     */
    public boolean syncFromToken(String name, String email, Set<Role> tokenRoles, Instant tokenIssuedAt) {
        if (profileUpdatedAt != null && tokenIssuedAt != null && tokenIssuedAt.isBefore(profileUpdatedAt)) {
            return false;
        }
        boolean changed = false;
        if (name != null && !name.equals(this.name)) {
            this.name = name;
            changed = true;
        }
        if (email != null && !Objects.equals(email, this.email)) {
            this.email = email;
            changed = true;
        }
        if (!roles.equals(tokenRoles)) {
            roles.clear();
            roles.addAll(tokenRoles);
            changed = true;
        }
        return changed;
    }

    /** Alteração feita por um sócio ou gerente (também enviada para o Keycloak). */
    public void update(String name, String email, String phone, boolean active, Set<Role> newRoles, Instant now) {
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.active = active;
        roles.clear();
        roles.addAll(newRoles);
        this.profileUpdatedAt = now;
    }

    public UUID getId() { return id; }
    public String getAuthId() { return authId; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public boolean isActive() { return active; }
    public Set<Role> getRoles() { return Set.copyOf(roles); }
}
