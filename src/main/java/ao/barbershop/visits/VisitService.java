package ao.barbershop.visits;

import ao.barbershop.catalog.CatalogService;
import ao.barbershop.catalog.ServiceSummary;
import ao.barbershop.company.CurrentUserService;
import ao.barbershop.company.UserService;
import ao.barbershop.professionals.ProfessionalService;
import ao.barbershop.professionals.ProfessionalSummary;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.period.PeriodGuard;
import ao.barbershop.shared.security.CurrentRoles;
import ao.barbershop.shared.storage.ReceiptFiles;
import ao.barbershop.shared.storage.ReceiptLink;
import ao.barbershop.shared.storage.ReceiptStorage;
import ao.barbershop.visits.domain.Customer;
import ao.barbershop.visits.domain.PaymentMethod;
import ao.barbershop.visits.domain.Visit;
import ao.barbershop.visits.domain.VisitItem;
import ao.barbershop.visits.domain.VisitStatus;
import ao.barbershop.visits.infra.CustomerRepository;
import ao.barbershop.visits.infra.VisitRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Serviço público do módulo visits. */
@Service
@Transactional(readOnly = true)
public class VisitService {

    public static final String AUDIT_ENTITY = "Visit";
    /** Percentagem usada na estimativa quando ainda não há regras de divisão. */
    static final BigDecimal DEFAULT_PROFESSIONALS_RATE = new BigDecimal("40.00");

    private static final Logger log = LoggerFactory.getLogger(VisitService.class);

    public record VisitInput(UUID professionalId, UUID customerId, String customerName, String customerPhone,
                             Instant visitedAt, PaymentMethod paymentMethod, List<UUID> serviceIds) {
    }

    private final VisitRepository visits;
    private final CustomerRepository customers;
    private final ProfessionalService professionals;
    private final CatalogService catalog;
    private final CurrentUserService currentUser;
    private final UserService users;
    private final AuditService audit;
    private final PeriodGuard periods;
    private final List<ProfessionalsRateProvider> rateProviders;
    private final ApplicationEventPublisher events;
    private final ReceiptStorage storage;
    private final Clock clock;

    public VisitService(VisitRepository visits, CustomerRepository customers, ProfessionalService professionals,
                        CatalogService catalog, CurrentUserService currentUser, UserService users, AuditService audit,
                        PeriodGuard periods, List<ProfessionalsRateProvider> rateProviders,
                        ApplicationEventPublisher events, ReceiptStorage storage, Clock clock) {
        this.visits = visits;
        this.customers = customers;
        this.professionals = professionals;
        this.catalog = catalog;
        this.currentUser = currentUser;
        this.users = users;
        this.audit = audit;
        this.periods = periods;
        this.rateProviders = rateProviders;
        this.events = events;
        this.storage = storage;
        this.clock = clock;
    }

    @Transactional
    public VisitView create(VisitInput input) {
        Instant visitedAt = input.visitedAt() == null ? clock.instant() : input.visitedAt();
        periods.checkOpen(visitedAt);
        checkProfessional(input.professionalId());
        UUID customerId = resolveCustomer(input);

        Visit visit = new Visit(currentUser.currentId());
        visit.define(input.professionalId(), customerId, visitedAt, input.paymentMethod(),
                priceItems(input.serviceIds(), List.of()));
        visits.save(visit);
        VisitView view = toView(visit);
        audit.record(AUDIT_ENTITY, visit.getId(), AuditAction.CREATE, null, view);
        events.publishEvent(new VisitsChangedEvent(periods.periodOf(visitedAt)));
        return view;
    }

    @Transactional
    public VisitView update(UUID id, VisitInput input) {
        Visit visit = load(id);
        VisitView before = toView(visit);
        Instant visitedAt = input.visitedAt() == null ? visit.getVisitedAt() : input.visitedAt();
        YearMonth previousPeriod = periods.periodOf(visit.getVisitedAt());
        periods.checkOpen(visit.getVisitedAt());
        periods.checkOpen(visitedAt);
        if (!input.professionalId().equals(visit.getProfessionalId())) {
            checkProfessional(input.professionalId());
        }
        UUID customerId = resolveCustomer(input);

        visit.define(input.professionalId(), customerId, visitedAt, input.paymentMethod(),
                priceItems(input.serviceIds(), visit.getItems()));
        VisitView after = toView(visit);
        audit.record(AUDIT_ENTITY, visit.getId(), AuditAction.UPDATE, before, after);
        // Se a data mudou de mês, os dois meses ficam com receita diferente
        events.publishEvent(new VisitsChangedEvent(previousPeriod));
        YearMonth newPeriod = periods.periodOf(visitedAt);
        if (!newPeriod.equals(previousPeriod)) {
            events.publishEvent(new VisitsChangedEvent(newPeriod));
        }
        return after;
    }

    @Transactional
    public VisitView voidVisit(UUID id, String reason) {
        Visit visit = load(id);
        periods.checkOpen(visit.getVisitedAt());
        // A anulação conta no caixa do dia em que é feita: esse dia também tem de estar aberto
        Instant now = clock.instant();
        periods.checkDayOpen(periods.dateOf(now));
        VisitView before = toView(visit);
        visit.voidVisit(reason, currentUser.currentUserId().orElse(null), now);
        VisitView after = toView(visit);
        audit.record(AUDIT_ENTITY, visit.getId(), AuditAction.VOID, before, after);
        events.publishEvent(new VisitsChangedEvent(periods.periodOf(visit.getVisitedAt())));
        return after;
    }

    /** Guarda a foto do comprovativo no MinIO: {tenant}/visit-receipts/{atendimento}/{uuid}-{nome}. */
    @Transactional
    public VisitView attachReceipt(UUID id, String filename, String contentType, long size, InputStream content) {
        Visit visit = load(id);
        periods.checkOpen(visit.getVisitedAt());
        ReceiptFiles.check(contentType, size);
        String key = ReceiptFiles.key("visit-receipts", id, filename);
        storage.put(key, content, size, contentType);
        String previous = visit.getReceiptKey();
        visit.setReceiptKey(key);
        if (previous != null) {
            deleteQuietly(previous);
        }
        audit.record(AUDIT_ENTITY, id, AuditAction.UPDATE, Map.of("receipt", String.valueOf(previous)), Map.of("receipt", key));
        return toView(visit);
    }

    public ReceiptLink receiptLink(UUID id) {
        Visit visit = load(id);
        if (visit.getReceiptKey() == null) {
            throw new NotFoundException("Este atendimento não tem comprovativo.");
        }
        return new ReceiptLink(storage.presignedGetUrl(visit.getReceiptKey(), ReceiptFiles.URL_VALIDITY),
                ReceiptFiles.URL_VALIDITY);
    }

    public VisitView get(UUID id) {
        Visit visit = load(id);
        ownProfessionalFilter().ifPresent(own -> {
            if (!own.equals(visit.getProfessionalId())) {
                throw new NotFoundException("Atendimento não encontrado.");
            }
        });
        return toView(visit);
    }

    /** Lista entre duas datas (inclusive). O PROFESSIONAL só vê os seus atendimentos. */
    public List<VisitView> list(LocalDate from, LocalDate to, UUID professionalId, VisitStatus status) {
        if (to.isBefore(from)) {
            throw new BusinessRuleException("A data final é anterior à data inicial.");
        }
        Optional<UUID> own = ownProfessionalFilter();
        if (own.isPresent() && own.get().equals(NO_PROFESSIONAL)) {
            return List.of();
        }
        UUID filter = own.orElse(professionalId);
        List<Visit> found = visits.search(periods.startOf(from), periods.startOf(to.plusDays(1)), filter, status);
        return toViews(found);
    }

    public VisitSummary summary(YearMonth period) {
        BigDecimal rate = professionalsRate(period);
        Map<UUID, BigDecimal> ownRates = rateProviders.stream().findFirst().map(p -> p.ownRates(period)).orElse(Map.of());
        Set<UUID> salaried = rateProviders.stream().findFirst().map(p -> p.salaried(period)).orElse(Set.of());
        Map<UUID, ProfessionalSummary> names = professionals.mapById();
        Optional<UUID> own = ownProfessionalFilter();
        List<VisitSummary.Row> rows = new ArrayList<>();
        for (Object[] row : visits.revenueByProfessional(periods.startOf(period), periods.startOf(period.plusMonths(1)))) {
            UUID professionalId = (UUID) row[0];
            if (own.isPresent() && !own.get().equals(professionalId)) {
                continue;
            }
            BigDecimal total = Money.normalize((BigDecimal) row[1]);
            ProfessionalSummary professional = names.get(professionalId);
            boolean hasSalary = salaried.contains(professionalId);
            BigDecimal professionalRate = hasSalary ? Money.ZERO : ownRates.getOrDefault(professionalId, rate);
            rows.add(new VisitSummary.Row(professionalId, professional == null ? "—" : professional.name(),
                    (Long) row[2], total, professionalRate, Money.percentage(total, professionalRate), hasSalary));
        }
        rows.sort(Comparator.comparing(VisitSummary.Row::total).reversed());
        // O profissional não vê a receita total do salão, só a sua
        BigDecimal total = own.isPresent() ? null
                : rows.stream().map(VisitSummary.Row::total).reduce(Money.ZERO, BigDecimal::add);
        return new VisitSummary(period, rate, rows, total);
    }

    /** Entradas por método de pagamento entre duas datas (inclusive), do maior para o menor. */
    public PaymentSummary paymentSummary(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new BusinessRuleException("A data final é anterior à data inicial.");
        }
        List<PaymentSummary.Row> rows = new ArrayList<>();
        for (Object[] row : visits.revenueByPaymentMethod(periods.startOf(from), periods.startOf(to.plusDays(1)))) {
            rows.add(new PaymentSummary.Row((PaymentMethod) row[0], (Long) row[2], Money.normalize((BigDecimal) row[1])));
        }
        rows.sort(Comparator.comparing(PaymentSummary.Row::total).reversed());
        BigDecimal total = rows.stream().map(PaymentSummary.Row::total).reduce(Money.ZERO, BigDecimal::add);
        return new PaymentSummary(from, to, rows, total);
    }

    /** Atendimentos anulados num dia (pela data da anulação), para o caixa diário. */
    public List<VisitView> voidedOn(LocalDate date) {
        return toViews(visits.voidedBetween(periods.startOf(date), periods.startOf(date.plusDays(1))));
    }

    /** Receita do mês (atendimentos COMPLETED) por profissional, para o fecho. */
    public Map<UUID, BigDecimal> revenueByProfessional(YearMonth period) {
        Map<UUID, BigDecimal> revenue = new HashMap<>();
        for (Object[] row : visits.revenueByProfessional(periods.startOf(period), periods.startOf(period.plusMonths(1)))) {
            revenue.put((UUID) row[0], Money.normalize((BigDecimal) row[1]));
        }
        return revenue;
    }

    /** Receita acumulada (atendimentos COMPLETED) desde o início até ao fim do mês, para o caixa. */
    public BigDecimal revenueUntil(YearMonth period) {
        return Money.normalize(visits.revenueBefore(periods.startOf(period.plusMonths(1))));
    }

    public List<Customer> searchCustomers(String query) {
        String q = query == null ? "" : query.trim();
        return customers.findByNameContainingIgnoreCaseOrPhoneContainingOrderByNameAsc(q, q,
                org.springframework.data.domain.Limit.of(20));
    }

    // ---------------------------------------------------------------------------------------------

    private static final UUID NO_PROFESSIONAL = new UUID(0, 0);

    /** Para um utilizador só PROFESSIONAL: o id do seu profissional (ou NO_PROFESSIONAL se não estiver ligado). */
    private Optional<UUID> ownProfessionalFilter() {
        if (!CurrentRoles.isOnlyProfessional()) {
            return Optional.empty();
        }
        return Optional.of(professionals.findByUserId(currentUser.currentId())
                .map(ProfessionalSummary::id).orElse(NO_PROFESSIONAL));
    }

    private BigDecimal professionalsRate(YearMonth period) {
        return rateProviders.stream().map(p -> p.professionalsRate(period)).flatMap(Optional::stream)
                .findFirst().orElse(DEFAULT_PROFESSIONALS_RATE);
    }

    private void checkProfessional(UUID professionalId) {
        ProfessionalSummary professional = professionals.get(professionalId);
        if (!professional.active()) {
            throw new BusinessRuleException("O profissional " + professional.name() + " está inactivo.");
        }
    }

    /**
     * Preço de cada serviço: numa alteração, serviços que já estavam no atendimento mantêm o preço original;
     * os novos copiam o preço actual do catálogo.
     */
    private List<Map.Entry<UUID, BigDecimal>> priceItems(List<UUID> serviceIds, List<VisitItem> existing) {
        if (serviceIds == null || serviceIds.isEmpty()) {
            throw new BusinessRuleException("O atendimento tem de ter pelo menos um serviço.");
        }
        List<VisitItem> available = new ArrayList<>(existing);
        List<Map.Entry<UUID, BigDecimal>> result = new ArrayList<>();
        for (UUID serviceId : serviceIds) {
            Optional<VisitItem> kept = available.stream().filter(i -> i.getServiceId().equals(serviceId)).findFirst();
            if (kept.isPresent()) {
                available.remove(kept.get());
                result.add(Map.entry(serviceId, kept.get().getPrice()));
                continue;
            }
            ServiceSummary service = catalog.get(serviceId);
            if (!service.active()) {
                throw new BusinessRuleException("O serviço " + service.name() + " está inactivo.");
            }
            result.add(Map.entry(serviceId, service.price()));
        }
        return result;
    }

    private UUID resolveCustomer(VisitInput input) {
        if (input.customerId() != null) {
            return customers.findById(input.customerId())
                    .orElseThrow(() -> new NotFoundException("Cliente não encontrado.")).getId();
        }
        if (input.customerName() == null || input.customerName().isBlank()) {
            return null;
        }
        String phone = input.customerPhone() == null || input.customerPhone().isBlank()
                ? null : input.customerPhone().trim();
        if (phone != null) {
            Optional<Customer> existing = customers.findByPhone(phone);
            if (existing.isPresent()) {
                return existing.get().getId();
            }
        }
        return customers.save(new Customer(input.customerName().trim(), phone)).getId();
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("Não foi possível apagar o comprovativo {}: {}", key, e.getMessage());
        }
    }

    private Visit load(UUID id) {
        return visits.findById(id).orElseThrow(() -> new NotFoundException("Atendimento não encontrado."));
    }

    private VisitView toView(Visit visit) {
        return toViews(List.of(visit)).get(0);
    }

    private List<VisitView> toViews(List<Visit> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, ProfessionalSummary> professionalNames = professionals.mapById();
        Map<UUID, String> serviceNames = catalog.list(false).stream()
                .collect(Collectors.toMap(ServiceSummary::id, ServiceSummary::name));
        Set<UUID> customerIds = found.stream().map(Visit::getCustomerId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Customer> customerById = customers.findAllById(customerIds).stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity()));
        Map<UUID, String> userNames = users.namesById(found.stream()
                .flatMap(v -> java.util.stream.Stream.of(v.getCreatedBy(), v.getVoidedBy()))
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        return found.stream().map(v -> new VisitView(
                v.getId(),
                v.getVisitedAt().atZone(periods.zone()).toOffsetDateTime(),
                v.getProfessionalId(),
                Optional.ofNullable(professionalNames.get(v.getProfessionalId())).map(ProfessionalSummary::name).orElse("—"),
                v.getCustomerId(),
                Optional.ofNullable(customerById.get(v.getCustomerId())).map(Customer::getName).orElse(null),
                v.getItems().stream().map(i -> new VisitView.Item(i.getServiceId(),
                        serviceNames.getOrDefault(i.getServiceId(), "—"), i.getPrice())).toList(),
                v.getTotal(), v.getPaymentMethod(), v.getStatus(), v.getVoidReason(),
                v.getVoidedAt() == null ? null : v.getVoidedAt().atZone(periods.zone()).toOffsetDateTime(),
                v.getVoidedBy() == null ? null : userNames.get(v.getVoidedBy()),
                v.getCreatedBy(), userNames.get(v.getCreatedBy()), v.getReceiptKey() != null
        )).toList();
    }
}
