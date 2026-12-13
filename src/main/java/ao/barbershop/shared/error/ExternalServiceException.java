package ao.barbershop.shared.error;

import org.springframework.http.HttpStatus;

/** Falha num serviço externo (Keycloak, ...) de que a operação depende. */
public class ExternalServiceException extends ApiException {

    public ExternalServiceException(String message) {
        super(HttpStatus.BAD_GATEWAY, message);
    }
}
