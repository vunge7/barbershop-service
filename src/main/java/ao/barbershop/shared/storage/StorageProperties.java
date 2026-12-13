package ao.barbershop.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Ligação ao MinIO. "endpoint" é usado pela API; "publicEndpoint" é o endereço que o browser usa
 * nos URLs pré-assinados (em Docker são diferentes: http://minio:9000 vs http://localhost:9000).
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(String endpoint, String publicEndpoint, String region, String bucket,
                                String accessKey, String secretKey) {

    public String publicEndpointOrDefault() {
        return publicEndpoint == null || publicEndpoint.isBlank() ? endpoint : publicEndpoint;
    }
}
