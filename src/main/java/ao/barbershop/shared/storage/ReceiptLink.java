package ao.barbershop.shared.storage;

import java.time.Duration;

/** URL pré-assinado (válido por poucos minutos) para ver um comprovativo. */
public record ReceiptLink(String url, Duration validity) {
}
