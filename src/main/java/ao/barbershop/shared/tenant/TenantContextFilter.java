package ao.barbershop.shared.tenant;

import ao.barbershop.shared.error.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Lê o claim "tenant_id" do JWT e preenche o TenantContext durante o pedido.
 * Um token autenticado sem tenant válido recebe 403.
 * Não é um @Component: é registado só na cadeia do Spring Security (ver SecurityConfig).
 */
public class TenantContextFilter extends OncePerRequestFilter {

    public static final String CLAIM = "tenant_id";

    private final ProblemWriter problemWriter;

    public TenantContextFilter(ProblemWriter problemWriter) {
        this.problemWriter = problemWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            chain.doFilter(request, response);
            return;
        }
        UUID tenantId = parse(jwtAuth.getToken().getClaimAsString(CLAIM));
        if (tenantId == null) {
            problemWriter.write(request, response, HttpStatus.FORBIDDEN,
                    "O utilizador não está associado a nenhuma empresa.");
            return;
        }
        TenantContext.set(tenantId);
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private static UUID parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
