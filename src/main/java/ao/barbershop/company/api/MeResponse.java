package ao.barbershop.company.api;

import ao.barbershop.company.domain.BusinessType;
import ao.barbershop.company.domain.Tenant;

import java.util.List;
import java.util.UUID;

public record MeResponse(UUID id, String name, String email, String phone, List<String> roles, TenantInfo tenant) {

    public record TenantInfo(UUID id, String name, BusinessType businessType) {

        public static TenantInfo of(Tenant tenant) {
            return new TenantInfo(tenant.getId(), tenant.getName(), tenant.getBusinessType());
        }
    }
}
