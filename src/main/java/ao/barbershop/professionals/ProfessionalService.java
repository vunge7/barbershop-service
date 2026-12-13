package ao.barbershop.professionals;

import ao.barbershop.company.UserService;
import ao.barbershop.professionals.domain.PayType;
import ao.barbershop.professionals.domain.Professional;
import ao.barbershop.professionals.infra.ProfessionalRepository;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Serviço público do módulo professionals. */
@Service
@Transactional(readOnly = true)
public class ProfessionalService {

    public record ProfessionalData(String name, String specialty, PayType payType, UUID userId, boolean active) {
    }

    private final ProfessionalRepository professionals;
    private final UserService users;

    public ProfessionalService(ProfessionalRepository professionals, UserService users) {
        this.professionals = professionals;
        this.users = users;
    }

    public List<ProfessionalSummary> list(boolean onlyActive) {
        List<Professional> found = onlyActive
                ? professionals.findByActiveTrueOrderByNameAsc()
                : professionals.findAllByOrderByNameAsc();
        return found.stream().map(ProfessionalService::toSummary).toList();
    }

    public Map<UUID, ProfessionalSummary> mapById() {
        return professionals.findAll().stream().map(ProfessionalService::toSummary)
                .collect(Collectors.toMap(ProfessionalSummary::id, Function.identity()));
    }

    public ProfessionalSummary get(UUID id) {
        return toSummary(load(id));
    }

    public Optional<ProfessionalSummary> findByUserId(UUID userId) {
        return professionals.findByUserId(userId).map(ProfessionalService::toSummary);
    }

    @Transactional
    public ProfessionalSummary create(ProfessionalData data) {
        checkUser(data.userId(), null);
        return toSummary(professionals.save(new Professional(data.name().trim(), data.specialty(), data.payType(),
                data.userId())));
    }

    @Transactional
    public ProfessionalSummary update(UUID id, ProfessionalData data) {
        Professional professional = load(id);
        checkUser(data.userId(), id);
        professional.update(data.name().trim(), data.specialty(), data.payType(), data.userId(), data.active());
        return toSummary(professional);
    }

    @Transactional
    public void delete(UUID id) {
        professionals.delete(load(id));
        // Profissional com atendimentos não pode ser apagado (chave estrangeira): use "inactivo"
        professionals.flush();
    }

    private void checkUser(UUID userId, UUID currentId) {
        if (userId == null) {
            return;
        }
        users.find(userId).orElseThrow(() -> new NotFoundException("Utilizador não encontrado."));
        professionals.findByUserId(userId)
                .filter(other -> !other.getId().equals(currentId))
                .ifPresent(other -> {
                    throw new ConflictException("Este utilizador já está ligado a outro profissional.");
                });
    }

    private Professional load(UUID id) {
        return professionals.findById(id).orElseThrow(() -> new NotFoundException("Profissional não encontrado."));
    }

    private static ProfessionalSummary toSummary(Professional p) {
        return new ProfessionalSummary(p.getId(), p.getName(), p.getSpecialty(), p.getPayType(), p.getUserId(),
                p.isActive());
    }
}
