package ao.barbershop.partners;

import ao.barbershop.company.UserService;
import ao.barbershop.company.UserSummary;
import ao.barbershop.partners.domain.Partner;
import ao.barbershop.partners.infra.PartnerRepository;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Serviço público do módulo partners. */
@Service
@Transactional(readOnly = true)
public class PartnerService {

    private final PartnerRepository partners;
    private final UserService users;

    public PartnerService(PartnerRepository partners, UserService users) {
        this.partners = partners;
        this.users = users;
    }

    public List<PartnerSummary> list() {
        return partners.findAll().stream().map(this::toSummary)
                .sorted(Comparator.comparing(PartnerSummary::name)).toList();
    }

    public List<PartnerSummary> listActive() {
        return partners.findByActiveTrue().stream().map(this::toSummary)
                .sorted(Comparator.comparing(PartnerSummary::name)).toList();
    }

    public PartnerSummary get(UUID id) {
        return toSummary(partners.findById(id).orElseThrow(() -> new NotFoundException("Sócio não encontrado.")));
    }

    public Optional<PartnerSummary> findByUserId(UUID userId) {
        return partners.findByUserId(userId).map(this::toSummary);
    }

    @Transactional
    public PartnerSummary create(UUID userId) {
        UserSummary user = users.find(userId).orElseThrow(() -> new NotFoundException("Utilizador não encontrado."));
        if (partners.existsByUserId(user.id())) {
            throw new ConflictException("Este utilizador já é sócio.");
        }
        return toSummary(partners.save(new Partner(user.id())));
    }

    @Transactional
    public PartnerSummary setActive(UUID id, boolean active) {
        Partner partner = partners.findById(id).orElseThrow(() -> new NotFoundException("Sócio não encontrado."));
        partner.setActive(active);
        return toSummary(partner);
    }

    @Transactional
    public void delete(UUID id) {
        Partner partner = partners.findById(id).orElseThrow(() -> new NotFoundException("Sócio não encontrado."));
        partners.delete(partner);
        // Força já a validação das chaves estrangeiras (sócio com regras/fechos não pode ser apagado)
        partners.flush();
    }

    private PartnerSummary toSummary(Partner partner) {
        String name = users.find(partner.getUserId()).map(UserSummary::name).orElse("—");
        return new PartnerSummary(partner.getId(), partner.getUserId(), name, partner.isActive());
    }
}
