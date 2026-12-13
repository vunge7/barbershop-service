package ao.barbershop.shared.storage;

import java.io.InputStream;
import java.time.Duration;

/** Armazenamento dos recibos (MinIO, API S3). */
public interface ReceiptStorage {

    void put(String key, InputStream content, long size, String contentType);

    /** URL temporário para descarregar o ficheiro directamente do armazenamento. */
    String presignedGetUrl(String key, Duration validity);

    void delete(String key);
}
