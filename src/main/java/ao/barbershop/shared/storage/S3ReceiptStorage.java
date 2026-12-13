package ao.barbershop.shared.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;

/** Implementação S3 (MinIO). O bucket é criado na primeira utilização, se não existir. */
@Component
@EnableConfigurationProperties(StorageProperties.class)
class S3ReceiptStorage implements ReceiptStorage {

    private static final Logger log = LoggerFactory.getLogger(S3ReceiptStorage.class);

    private final StorageProperties properties;
    private final S3Client client;
    private final S3Presigner presigner;
    private volatile boolean bucketReady;

    S3ReceiptStorage(StorageProperties properties) {
        this.properties = properties;
        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
        S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        Region region = Region.of(properties.region());
        this.client = S3Client.builder()
                .endpointOverride(URI.create(properties.endpoint()))
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(pathStyle)
                .build();
        this.presigner = S3Presigner.builder()
                .endpointOverride(URI.create(properties.publicEndpointOrDefault()))
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(pathStyle)
                .build();
    }

    @Override
    public void put(String key, InputStream content, long size, String contentType) {
        ensureBucket();
        client.putObject(b -> b.bucket(properties.bucket()).key(key).contentType(contentType),
                RequestBody.fromInputStream(content, size));
    }

    @Override
    public String presignedGetUrl(String key, Duration validity) {
        return presigner.presignGetObject(b -> b.signatureDuration(validity)
                .getObjectRequest(g -> g.bucket(properties.bucket()).key(key))).url().toString();
    }

    @Override
    public void delete(String key) {
        client.deleteObject(b -> b.bucket(properties.bucket()).key(key));
    }

    private void ensureBucket() {
        if (bucketReady) {
            return;
        }
        try {
            client.headBucket(b -> b.bucket(properties.bucket()));
        } catch (NoSuchBucketException e) {
            log.info("A criar o bucket {}", properties.bucket());
            client.createBucket(b -> b.bucket(properties.bucket()));
        }
        bucketReady = true;
    }
}
