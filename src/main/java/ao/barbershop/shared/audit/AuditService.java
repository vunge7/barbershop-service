package ao.barbershop.shared.audit;

import ao.barbershop.shared.security.CurrentUserProvider;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Regista criações, alterações e eliminações no audit_log, na mesma transacção da operação. */
@Service
public class AuditService {

    private final AuditLogRepository repository;
    private final CurrentUserProvider currentUser;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository repository, CurrentUserProvider currentUser, ObjectMapper objectMapper) {
        this.repository = repository;
        this.currentUser = currentUser;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String entity, UUID entityId, AuditAction action, Object before, Object after) {
        repository.save(new AuditLog(currentUser.currentUserId().orElse(null), entity, entityId, action,
                toJson(before), toJson(after)));
    }

    @Transactional(readOnly = true)
    public List<AuditLog> history(String entity, UUID entityId) {
        return repository.findByEntityAndEntityIdOrderByCreatedAtAsc(entity, entityId);
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Não foi possível serializar a auditoria", e);
        }
    }
}
