package ao.barbershop.shared.error;

import org.springframework.http.HttpStatusCode;

/** Títulos dos ProblemDetail em português. */
final class ProblemTitles {

    private ProblemTitles() {
    }

    static String of(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "Pedido inválido";
            case 401 -> "Não autenticado";
            case 403 -> "Acesso negado";
            case 404 -> "Não encontrado";
            case 405 -> "Método não permitido";
            case 409 -> "Conflito";
            case 413 -> "Ficheiro demasiado grande";
            case 415 -> "Tipo de conteúdo não suportado";
            case 422 -> "Regra de negócio violada";
            case 502 -> "Serviço externo indisponível";
            default -> status.is5xxServerError() ? "Erro interno" : "Erro";
        };
    }
}
