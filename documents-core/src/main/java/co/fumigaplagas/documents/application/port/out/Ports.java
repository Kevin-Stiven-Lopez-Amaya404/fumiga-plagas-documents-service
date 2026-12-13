package co.fumigaplagas.documents.application.port.out;

import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CompanySettings;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Puertos de salida del dominio documents. */
public final class Ports {
    private Ports() {}

    /** Lo que documents necesita de operations-service (ADR-005: por HTTP con token de servicio). */
    public interface OperationsGateway {
        Optional<OrderData> order(UUID orderId);

        Optional<TechnicianData> technician(UUID technicianId);
    }

    public record OrderData(UUID id, String code, String status, UUID customerId, UUID siteId, String siteName, String siteAddress,
                            LocalDate date, String slot, String serviceType, UUID technicianId, List<StationData> stations,
                            List<ProductData> products, List<SignatureData> signatures, VisitData visit) {}

    /** data = resultado de la inspeccion (null si no se inspecciono); skippedReason si se justifico. */
    public record StationData(String code, String type, String zone, Map<String, Object> data, String observation, String skippedReason) {}

    public record ProductData(String name, String activeIngredient, String registryNumber, String lotNumber, String quantity, String unit,
                              String area, String targetPest, String method, String controlType) {}

    public record SignatureData(String signer, String name, String document, String svgPath) {}

    /** Formato FMP-SST-F-037: encargado del sitio, hora real de inicio y cierre, percepcion de infestacion y hallazgos. */
    public record VisitData(String contactName, String contactPhone, Instant startedAt, Instant finalizedAt, String infestationLevel,
                            String findings) {}

    public record TechnicianData(String fullName, String code, String licenseNumber) {}

    /** Lo que documents necesita de customers-service. validityDays = vigencia del certificado segun el plan (RN-DOC-03). */
    public interface CustomersGateway {
        Optional<CustomerData> customer(UUID customerId);
    }

    /** city: la del cliente; siteCities: la de cada sede, que manda cuando existe. */
    public record CustomerData(String legalName, String nit, Integer certificateValidityDays, String city, Map<UUID, String> siteCities) {
        public CustomerData(String legalName, String nit, Integer certificateValidityDays) {
            this(legalName, nit, certificateValidityDays, null, Map.of());
        }

        public String cityOf(UUID siteId) {
            String site = siteCities.get(siteId);
            return site != null && !site.isBlank() ? site : city;
        }
    }

    public interface CertificateRepository {
        void insert(Certificate certificate);

        void update(Certificate certificate);

        Optional<Certificate> findById(UUID id);

        Optional<Certificate> findByOrderId(UUID orderId);

        Optional<Certificate> findByVerificationCode(String code);

        List<Certificate> search(UUID customerId, LocalDate from, LocalDate to);

        /** Fecha del ultimo servicio certificado en la sede antes de esa fecha (la "lectura anterior" del F-036). */
        Optional<LocalDate> previousServiceDate(UUID siteId, LocalDate before);

        long nextSequence();
    }

    public interface SettingsRepository {
        CompanySettings get();

        void save(CompanySettings settings);
    }

    /** ADR-005: true la primera vez que se ve el evento; false si ya se proceso (entrega "al menos una vez"). */
    public interface ProcessedEvents {
        boolean markProcessed(UUID eventId);
    }

    public interface EventPublisher {
        void publish(String type, Map<String, Object> data);
    }

    public interface PdfRenderer {
        byte[] render(Certificate certificate, String verificationUrl);

        /** Los formatos en papel del cliente (FMP-SST-F-037, 036 y 034) llenos con los datos del servicio. */
        byte[] renderForms(Certificate certificate);
    }
}
