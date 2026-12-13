package co.fumigaplagas.documents.adapter.in.rest;

import co.fumigaplagas.documents.application.usecase.Certificates;
import co.fumigaplagas.documents.application.usecase.Certificates.PublicVerification;
import co.fumigaplagas.documents.domain.DocumentsException;
import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import co.fumigaplagas.documents.domain.model.CompanySettings;
import co.fumigaplagas.platform.security.AuthUser;
import co.fumigaplagas.platform.web.ErrorEnvelope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API de documents. /certificates: ADMIN ve todos y un CUSTOMER solo los suyos (RN-IAM-02). /settings: ADMIN.
 * /public/certificates/{codigo}: sin sesion, para el auditor que escanea el QR (HU-PUB-001).
 */
@RestController
@RequestMapping("/api/v1")
public class DocumentsController {
    private final Certificates certificates;
    private final TransactionTemplate tx;
    private final Clock clock;

    public DocumentsController(Certificates certificates, TransactionTemplate tx, Clock documentsClock) {
        this.certificates = certificates;
        this.tx = tx;
        this.clock = documentsClock;
    }

    public record CertificateView(UUID id, String number, String orderCode, UUID orderId, UUID customerId, String customerName,
                                  String siteName, LocalDate serviceDate, LocalDate validUntil, Certificate.Validity validity,
                                  String revokedReason, String verificationUrl) {}

    public record CertificateDetail(CertificateView certificate, CertificateSnapshot snapshot) {}

    public record IssueRequest(@NotNull UUID orderId) {}

    public record RevokeRequest(@NotBlank String reason) {}

    @GetMapping("/certificates")
    public List<CertificateView> search(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) UUID customerId,
                                        @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return certificates.search(scope(user), customerId, from, to).stream()
                .filter(c -> user == null || user.canSee(c.siteId())) // RN-IAM-02: un cliente, solo sus sedes
                .map(this::view).toList();
    }

    @GetMapping("/certificates/{id}")
    public CertificateDetail detail(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Certificate c = visible(user, id);
        return new CertificateDetail(view(c), c.snapshot());
    }

    @GetMapping(value = "/certificates/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Certificate c = visible(user, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("certificado-" + c.number() + ".pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(certificates.pdf(id, scope(user)));
    }

    /** Formatos en papel del cliente (FMP-SST-F-037, 036 y 034) llenos con el servicio: los mismos permisos que el certificado. */
    @GetMapping(value = "/certificates/{id}/forms", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> forms(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Certificate c = visible(user, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("formatos-" + c.orderCode() + ".pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(certificates.formsPdf(id, scope(user)));
    }

    /** HU-ADM-011 "Generar": por si el evento no llego (o para una orden finalizada antes de existir documents). */
    @PostMapping("/certificates/issue")
    public ResponseEntity<CertificateView> issue(@Valid @RequestBody IssueRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(view(tx.execute(s -> certificates.issueFor(r.orderId()))));
    }

    @PostMapping("/certificates/{id}/revoke")
    public CertificateView revoke(@PathVariable UUID id, @Valid @RequestBody RevokeRequest r) {
        return view(tx.execute(s -> certificates.revoke(id, r.reason())));
    }

    @GetMapping("/public/certificates/{code}")
    public PublicVerification verify(@PathVariable String code) {
        return certificates.verify(code);
    }

    public record PublicCompany(String name, String phone, String email, String address, String city) {}

    /** Contacto de la empresa para las apps (Llamar / WhatsApp). Es lo mismo que publica su pagina web: sin NIT ni licencias. */
    @GetMapping("/public/company")
    public PublicCompany company() {
        CompanySettings s = certificates.settings();
        return new PublicCompany(s.companyName(), s.phone(), s.email(), s.address(), s.city());
    }

    @GetMapping("/settings/company")
    public CompanySettings settings() {
        return certificates.settings();
    }

    /** Se recibe como DTO y se valida en el dominio: asi un dato faltante responde 422 con su mensaje. */
    public record SettingsRequest(String companyName, String nit, String address, String city, String phone, String email,
                                  String sanitaryLicense, String technicalLeadName, String technicalLeadLicense) {}

    @PutMapping("/settings/company")
    public CompanySettings updateSettings(@RequestBody SettingsRequest r) {
        return tx.execute(s -> certificates.updateSettings(new CompanySettings(r.companyName(), r.nit(), r.address(), r.city(),
                r.phone(), r.email(), r.sanitaryLicense(), r.technicalLeadName(), r.technicalLeadLicense())));
    }

    private CertificateView view(Certificate c) {
        return new CertificateView(c.id(), c.number(), c.orderCode(), c.orderId(), c.customerId(), c.snapshot().customer().name(),
                c.snapshot().site().name(), c.serviceDate(), c.validUntil(), c.validityOn(LocalDate.now(clock)), c.revokedReason(),
                certificates.verificationUrl(c));
    }

    private Certificate visible(AuthUser user, UUID id) {
        Certificate c = certificates.get(id, scope(user));
        if (user != null && !user.canSee(c.siteId())) throw DocumentsException.notFound("DOC_CERTIFICATE_NOT_FOUND", "Certificado no encontrado");
        return c;
    }

    private static UUID scope(AuthUser user) {
        return user != null && "CUSTOMER".equals(user.role()) ? user.customerId() : null;
    }

    @ExceptionHandler(DocumentsException.class)
    ResponseEntity<ErrorEnvelope> domainError(DocumentsException e) {
        HttpStatus status = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        return ResponseEntity.status(status).body(ErrorEnvelope.of(e.code(), e.getMessage()));
    }
}
