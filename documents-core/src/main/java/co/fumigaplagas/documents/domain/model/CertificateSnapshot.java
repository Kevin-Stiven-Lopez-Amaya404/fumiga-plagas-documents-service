package co.fumigaplagas.documents.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Todo lo que se imprime en el certificado, copiado en el momento de emitirlo (RN-DOC-08): si despues cambia el cliente,
 * la empresa o el responsable tecnico, el certificado ya emitido no cambia.
 */
public record CertificateSnapshot(CompanySettings company, Customer customer, Site site, Service service, Summary summary,
                                  List<StationLine> stations, List<ProductLine> products, List<Signature> signatures, Visit visit) {

    public record Customer(String name, String nit) {}

    /** city: ciudad de la sede del cliente (null en certificados emitidos antes del 2026-12-14). */
    public record Site(String name, String address, String city) {
        public Site(String name, String address) { this(name, address, null); }
    }

    public record Service(String orderCode, LocalDate date, String slot, String serviceType, String technicianName,
                          String technicianCode, String technicianLicense) {}

    public record Summary(int stations, int inspected, int notInspected, int captures, int rodentsCaptured) {}

    /** data y observation: lo que anoto el tecnico, para llenar los formatos FMP-SST-F-036 y F-034 (null en certificados viejos). */
    public record StationLine(String code, String type, String zone, String result, Map<String, Object> data, String observation) {}

    public record ProductLine(String name, String registryNumber, String lotNumber, String quantity, String unit, String area,
                              String activeIngredient, String targetPest, String method, String controlType) {}

    /** svgPath: el trazo de la firma tal como se tomo en el telefono ("M x y L x y ..."). document: cedula (FIRMA / CC). */
    public record Signature(String role, String name, String svgPath, String document) {}

    /**
     * Formato FMP-SST-F-037 (null en certificados emitidos antes del 2026-12-13).
     * previousReading: fecha del servicio anterior en la misma sede, para "lectura anterior" del F-036 (null si es el primero).
     */
    public record Visit(String contactName, String contactPhone, Instant startedAt, Instant finalizedAt, String infestationLevel,
                        String findings, LocalDate previousReading) {
        public Visit(String contactName, String contactPhone, Instant startedAt, Instant finalizedAt, String infestationLevel,
                     String findings) {
            this(contactName, contactPhone, startedAt, finalizedAt, infestationLevel, findings, null);
        }
    }
}
