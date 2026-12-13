package ao.barbershop.shared.storage;

import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.tenant.TenantContext;

import java.text.Normalizer;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;

/** Regras comuns aos comprovativos (recibos das despesas, fotos dos atendimentos): tipo, tamanho e chave. */
public final class ReceiptFiles {

    public static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/heic",
            "application/pdf");
    public static final long MAX_BYTES = 10 * 1024 * 1024;
    /** Validade dos URLs pré-assinados para ver o ficheiro. */
    public static final Duration URL_VALIDITY = Duration.ofMinutes(5);

    private ReceiptFiles() {
    }

    /** Só aceita imagens e PDF até 10 MB. */
    public static void check(String contentType, long size) {
        if (contentType == null || !TYPES.contains(contentType)) {
            throw new BusinessRuleException("O comprovativo tem de ser uma imagem (JPEG, PNG, WEBP, HEIC) ou um PDF.");
        }
        if (size <= 0 || size > MAX_BYTES) {
            throw new BusinessRuleException("O comprovativo tem de ter no máximo 10 MB.");
        }
    }

    /** Chave no MinIO com o prefixo do tenant: {tenant}/{pasta}/{id}/{uuid}-{nome}. */
    public static String key(String folder, UUID id, String filename) {
        return TenantContext.require() + "/" + folder + "/" + id + "/" + UUID.randomUUID() + "-" + safeName(filename);
    }

    private static String safeName(String filename) {
        String name = filename == null || filename.isBlank() ? "comprovativo" : filename;
        // Remove acentos (água -> agua) e troca os restantes caracteres especiais por _
        name = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return name.length() > 80 ? name.substring(name.length() - 80) : name;
    }
}
