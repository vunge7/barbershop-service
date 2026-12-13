package ao.barbershop.support;

import ao.barbershop.expenses.infra.ReceiptStorage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Substitui o MinIO nos testes. */
public class InMemoryReceiptStorage implements ReceiptStorage {

    public final Map<String, byte[]> objects = new ConcurrentHashMap<>();

    @Override
    public void put(String key, InputStream content, long size, String contentType) {
        try {
            objects.put(key, content.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String presignedGetUrl(String key, Duration validity) {
        return "http://storage.test/" + key + "?X-Amz-Expires=" + validity.toSeconds();
    }

    @Override
    public void delete(String key) {
        objects.remove(key);
    }
}
