package ao.barbershop.shared.error;

import org.springframework.http.HttpStatus;

/** Erro de negócio com estado HTTP; a mensagem é mostrada ao utilizador (pt-AO). */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
