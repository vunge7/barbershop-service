package ao.barbershop.catalog;

import ao.barbershop.catalog.domain.OfferedService;
import ao.barbershop.catalog.infra.OfferedServiceRepository;
import ao.barbershop.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Serviço público do módulo catalog. */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    public record ServiceData(String name, String category, BigDecimal price, Integer durationMin, boolean active) {
    }

    private final OfferedServiceRepository services;

    public CatalogService(OfferedServiceRepository services) {
        this.services = services;
    }

    public List<ServiceSummary> list(boolean onlyActive) {
        List<OfferedService> found = onlyActive
                ? services.findByActiveTrueOrderByCategoryAscNameAsc()
                : services.findAllByOrderByCategoryAscNameAsc();
        return found.stream().map(CatalogService::toSummary).toList();
    }

    public ServiceSummary get(UUID id) {
        return toSummary(load(id));
    }

    @Transactional
    public ServiceSummary create(ServiceData data) {
        return toSummary(services.save(new OfferedService(data.name().trim(), data.category(), data.price(),
                data.durationMin())));
    }

    @Transactional
    public ServiceSummary update(UUID id, ServiceData data) {
        OfferedService service = load(id);
        service.update(data.name().trim(), data.category(), data.price(), data.durationMin(), data.active());
        return toSummary(service);
    }

    @Transactional
    public void delete(UUID id) {
        services.delete(load(id));
        // Serviço já usado em atendimentos não pode ser apagado (chave estrangeira): use "inactivo"
        services.flush();
    }

    private OfferedService load(UUID id) {
        return services.findById(id).orElseThrow(() -> new NotFoundException("Serviço não encontrado."));
    }

    private static ServiceSummary toSummary(OfferedService s) {
        return new ServiceSummary(s.getId(), s.getName(), s.getCategory(), s.getPrice(), s.getDurationMin(),
                s.isActive());
    }
}
