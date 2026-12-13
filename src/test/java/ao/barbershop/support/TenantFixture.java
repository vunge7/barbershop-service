package ao.barbershop.support;

import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

/**
 * Tenant novo criado pela API: gestor, caixa, 2 sócios, 2 profissionais (o 1.º ligado a um utilizador
 * PROFESSIONAL), 2 serviços (3 000,00 e 2 000,00) e 2 categorias de despesa.
 */
public record TenantFixture(
        UUID tenantId,
        RequestPostProcessor manager,
        RequestPostProcessor cashier,
        RequestPostProcessor partner1,
        RequestPostProcessor partner2,
        RequestPostProcessor professionalUser,
        String partner1Id,
        String partner2Id,
        String professional1Id,
        String professional2Id,
        String haircutId,
        String beardId,
        String rentCategoryId,
        String productsCategoryId) {
}
