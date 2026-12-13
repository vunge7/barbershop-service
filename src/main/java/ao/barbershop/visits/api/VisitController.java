package ao.barbershop.visits.api;

import ao.barbershop.shared.storage.ReceiptLink;
import ao.barbershop.visits.PaymentSummary;
import ao.barbershop.visits.VisitService;
import ao.barbershop.visits.VisitService.VisitInput;
import ao.barbershop.visits.VisitSummary;
import ao.barbershop.visits.VisitView;
import ao.barbershop.visits.domain.PaymentMethod;
import ao.barbershop.visits.domain.VisitStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/visits")
public class VisitController {

    public record VisitRequest(
            @NotNull UUID professionalId,
            @NotEmpty @Size(max = 20) List<@NotNull UUID> serviceIds,
            @NotNull PaymentMethod paymentMethod,
            OffsetDateTime visitedAt,
            UUID customerId,
            @Size(max = 150) String customerName,
            @Size(max = 30) String customerPhone) {

        VisitInput toInput() {
            return new VisitInput(professionalId, customerId, customerName, customerPhone,
                    visitedAt == null ? null : visitedAt.toInstant(), paymentMethod, serviceIds);
        }
    }

    public record VoidRequest(@NotBlank @Size(max = 300) String reason) {
    }

    public record ReceiptUrlResponse(String url, long expiresInSeconds) {
    }

    private final VisitService service;
    private final Clock clock;

    public VisitController(VisitService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public VisitView create(@Valid @RequestBody VisitRequest request) {
        return service.create(request.toInput());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public VisitView update(@PathVariable UUID id, @Valid @RequestBody VisitRequest request) {
        return service.update(id, request.toInput());
    }

    @PostMapping("/{id}/void")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public VisitView voidVisit(@PathVariable UUID id, @Valid @RequestBody VoidRequest request) {
        return service.voidVisit(id, request.reason());
    }

    /** Por omissão, os atendimentos de hoje. O PROFESSIONAL só recebe os seus. */
    @GetMapping
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER', 'PROFESSIONAL')")
    public List<VisitView> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID professionalId,
            @RequestParam(required = false) VisitStatus status) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from == null ? today : from;
        return service.list(start, to == null ? (from == null ? today : start) : to, professionalId, status);
    }

    /** Foto do comprovativo do pagamento (substitui a anterior). */
    @PostMapping(path = "/{id}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public VisitView uploadReceipt(@PathVariable UUID id, @RequestPart("file") MultipartFile file) throws IOException {
        try (InputStream content = file.getInputStream()) {
            return service.attachReceipt(id, file.getOriginalFilename(), file.getContentType(), file.getSize(), content);
        }
    }

    /** URL pré-assinado (válido por poucos minutos) para ver o comprovativo. */
    @GetMapping("/{id}/receipt")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public ReceiptUrlResponse receipt(@PathVariable UUID id) {
        ReceiptLink link = service.receiptLink(id);
        return new ReceiptUrlResponse(link.url(), link.validity().toSeconds());
    }

    /** Quanto entrou por método de pagamento (por omissão, hoje). */
    @GetMapping("/by-payment-method")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
    public PaymentSummary byPaymentMethod(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from == null ? today : from;
        return service.paymentSummary(start, to == null ? (from == null ? today : start) : to);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER', 'PROFESSIONAL')")
    public VisitView get(@PathVariable UUID id) {
        return service.get(id);
    }

    /** Resumo do mês por profissional (por omissão, o mês actual). */
    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'PROFESSIONAL')")
    public VisitSummary summary(@RequestParam(required = false) YearMonth period) {
        return service.summary(period == null ? YearMonth.now(clock) : period);
    }
}
