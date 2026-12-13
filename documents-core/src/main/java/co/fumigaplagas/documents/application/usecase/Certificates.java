package co.fumigaplagas.documents.application.usecase;

import co.fumigaplagas.documents.application.port.out.Ports.CertificateRepository;
import co.fumigaplagas.documents.application.port.out.Ports.CustomerData;
import co.fumigaplagas.documents.application.port.out.Ports.CustomersGateway;
import co.fumigaplagas.documents.application.port.out.Ports.EventPublisher;
import co.fumigaplagas.documents.application.port.out.Ports.OperationsGateway;
import co.fumigaplagas.documents.application.port.out.Ports.OrderData;
import co.fumigaplagas.documents.application.port.out.Ports.PdfRenderer;
import co.fumigaplagas.documents.application.port.out.Ports.ProcessedEvents;
import co.fumigaplagas.documents.application.port.out.Ports.SettingsRepository;
import co.fumigaplagas.documents.application.port.out.Ports.TechnicianData;
import co.fumigaplagas.documents.domain.DocumentsException;
import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.ProductLine;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.Signature;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.StationLine;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.Summary;
import co.fumigaplagas.documents.domain.model.CompanySettings;
import co.fumigaplagas.documents.domain.model.StationResult;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** HU-ADM-011, HU-CLI-003, HU-PUB-001 y HU-ADM-014: emitir, consultar y verificar certificados; datos de la empresa. */
public class Certificates {
    /** RN-DOC-03: la vigencia sale del plan; si el cliente no tiene plan vigente, la mas corta. */
    static final int DEFAULT_VALIDITY_DAYS = 90;

    private final CertificateRepository certificates;
    private final SettingsRepository settings;
    private final OperationsGateway operations;
    private final CustomersGateway customers;
    private final ProcessedEvents processed;
    private final EventPublisher events;
    private final PdfRenderer pdf;
    private final Supplier<String> verificationCodes;
    private final Clock clock;
    private final String publicWebUrl;

    public Certificates(CertificateRepository certificates, SettingsRepository settings, OperationsGateway operations,
                        CustomersGateway customers, ProcessedEvents processed, EventPublisher events, PdfRenderer pdf,
                        Supplier<String> verificationCodes, Clock clock, String publicWebUrl) {
        this.certificates = certificates;
        this.settings = settings;
        this.operations = operations;
        this.customers = customers;
        this.processed = processed;
        this.events = events;
        this.pdf = pdf;
        this.verificationCodes = verificationCodes;
        this.clock = clock;
        this.publicWebUrl = publicWebUrl.replaceAll("/+$", "");
    }

    /** ADR-005: llega operations.order.finalized. Un evento repetido no emite dos veces. */
    public void onOrderFinalized(UUID eventId, UUID orderId) {
        if (!processed.markProcessed(eventId)) return;
        issueFor(orderId);
    }

    /** RN-DOC-01: solo para una orden finalizada, y una sola vez (si ya existe, devuelve el mismo). */
    public Certificate issueFor(UUID orderId) {
        Optional<Certificate> existing = certificates.findByOrderId(orderId);
        if (existing.isPresent()) return existing.get();

        OrderData order = operations.order(orderId)
                .orElseThrow(() -> DocumentsException.notFound("DOC_ORDER_NOT_FOUND", "La orden no existe"));
        if (!"FINALIZED".equals(order.status())) {
            throw DocumentsException.invalid("DOC_ORDER_NOT_FINALIZED",
                    "La orden " + order.code() + " no esta finalizada: el certificado se emite al cerrarla (RN-DOC-01)");
        }
        CustomerData customer = customers.customer(order.customerId())
                .orElseThrow(() -> DocumentsException.notFound("DOC_CUSTOMER_NOT_FOUND", "El cliente de la orden no existe"));
        TechnicianData tech = order.technicianId() == null ? null : operations.technician(order.technicianId()).orElse(null);

        CertificateSnapshot snapshot = snapshot(order, customer, tech, settings.get(),
                certificates.previousServiceDate(order.siteId(), order.date()).orElse(null));
        int validity = customer.certificateValidityDays() == null ? DEFAULT_VALIDITY_DAYS : customer.certificateValidityDays();
        Instant now = clock.instant();
        Certificate certificate = new Certificate(UUID.randomUUID(),
                Certificate.number(order.date().getYear(), certificates.nextSequence()), order.id(), order.code(),
                order.customerId(), order.siteId(), order.date(), order.date().plusDays(validity), Certificate.Status.VALID, null,
                verificationCodes.get(), snapshot, now);
        certificates.insert(certificate);
        events.publish("documents.certificate.issued", Map.of("certificateId", certificate.id().toString(),
                "number", certificate.number(), "orderId", orderId.toString(), "customerId", order.customerId().toString(),
                "validUntil", certificate.validUntil().toString()));
        return certificate;
    }

    /** customerScope != null: un cliente solo ve sus certificados (RN-IAM-02). */
    public List<Certificate> search(UUID customerScope, UUID customerFilter, LocalDate from, LocalDate to) {
        return certificates.search(customerScope != null ? customerScope : customerFilter, from, to);
    }

    public Certificate get(UUID id, UUID customerScope) {
        return certificates.findById(id)
                .filter(c -> customerScope == null || c.customerId().equals(customerScope))
                .orElseThrow(() -> DocumentsException.notFound("DOC_CERTIFICATE_NOT_FOUND", "Certificado no encontrado"));
    }

    public byte[] pdf(UUID id, UUID customerScope) {
        Certificate c = get(id, customerScope);
        return pdf.render(c, verificationUrl(c));
    }

    /** Los formatos FMP-SST-F-037, 036 y 034 del servicio, para entregar al cliente y para auditorias. */
    public byte[] formsPdf(UUID id, UUID customerScope) {
        return pdf.renderForms(get(id, customerScope));
    }

    public String verificationUrl(Certificate c) {
        return publicWebUrl + "/verificar/" + c.verificationCode();
    }

    public Certificate revoke(UUID id, String reason) {
        Certificate revoked = get(id, null).revoke(reason);
        certificates.update(revoked);
        events.publish("documents.certificate.revoked", Map.of("certificateId", id.toString(), "number", revoked.number()));
        return revoked;
    }

    /** HU-PUB-001: lo que ve un auditor al escanear el QR. Sin datos sensibles (ni NIT completo ni firmas). */
    public PublicVerification verify(String code) {
        Certificate c = certificates.findByVerificationCode(code == null ? "" : code.trim())
                .orElseThrow(() -> DocumentsException.notFound("DOC_CERTIFICATE_NOT_FOUND",
                        "No existe un certificado con ese codigo. Puede ser falso."));
        CertificateSnapshot s = c.snapshot();
        return new PublicVerification(c.number(), c.validityOn(LocalDate.now(clock)), c.revokedReason(), s.customer().name(),
                s.site().name(), s.site().address(), c.serviceDate(), c.validUntil(), s.service().serviceType(),
                s.company().companyName(), s.company().nit(), s.company().technicalLeadName());
    }

    public record PublicVerification(String number, Certificate.Validity validity, String revokedReason, String customerName,
                                     String siteName, String siteAddress, LocalDate serviceDate, LocalDate validUntil,
                                     String serviceType, String companyName, String companyNit, String technicalLead) {}

    public CompanySettings settings() {
        return settings.get();
    }

    public CompanySettings updateSettings(CompanySettings updated) {
        settings.save(updated);
        return updated;
    }

    static CertificateSnapshot snapshot(OrderData o, CustomerData customer, TechnicianData tech, CompanySettings company,
                                        LocalDate previousReading) {
        List<StationLine> stations = o.stations().stream()
                .map(s -> new StationLine(s.code(), s.type(), s.zone(), StationResult.describe(s.type(), s.data(), s.skippedReason()),
                        s.data(), s.observation() != null ? s.observation() : s.skippedReason()))
                .toList();
        int notInspected = (int) o.stations().stream().filter(s -> s.data() == null).count();
        int captures = o.stations().stream().mapToInt(s -> StationResult.captures(s.type(), s.data())).sum();
        int rodents = (int) o.stations().stream().filter(s -> StationResult.rodentCaptured(s.type(), s.data())).count();
        return new CertificateSnapshot(company,
                new CertificateSnapshot.Customer(customer.legalName(), customer.nit()),
                new CertificateSnapshot.Site(o.siteName(), o.siteAddress(), customer.cityOf(o.siteId())),
                new CertificateSnapshot.Service(o.code(), o.date(), o.slot(), o.serviceType(),
                        tech == null ? null : tech.fullName(), tech == null ? null : tech.code(), tech == null ? null : tech.licenseNumber()),
                new Summary(o.stations().size(), o.stations().size() - notInspected, notInspected, captures, rodents),
                stations,
                o.products().stream().map(p -> new ProductLine(p.name(), p.registryNumber(), p.lotNumber(), p.quantity(), p.unit(), p.area(),
                        p.activeIngredient(), p.targetPest(), p.method(), p.controlType())).toList(),
                o.signatures().stream().map(s -> new Signature("TECHNICIAN".equals(s.signer()) ? "Técnico" : "Cliente", s.name(), s.svgPath(),
                        s.document())).toList(),
                o.visit() == null ? null : new CertificateSnapshot.Visit(o.visit().contactName(), o.visit().contactPhone(), o.visit().startedAt(),
                        o.visit().finalizedAt(), o.visit().infestationLevel(), o.visit().findings(), previousReading));
    }
}
