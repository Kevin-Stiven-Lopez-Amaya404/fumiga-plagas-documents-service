package co.fumigaplagas.documents.domain.model;

import java.time.LocalDate;
import java.util.List;

/**
 * Todo lo que se imprime en el certificado, copiado en el momento de emitirlo (RN-DOC-02): si despues cambia el cliente,
 * la empresa o el responsable tecnico, el certificado ya emitido no cambia.
 */
public record CertificateSnapshot(CompanySettings company, Customer customer, Site site, Service service, Summary summary,
                                  List<StationLine> stations, List<ProductLine> products, List<Signature> signatures) {

    public record Customer(String name, String nit) {}

    public record Site(String name, String address) {}

    public record Service(String orderCode, LocalDate date, String slot, String serviceType, String technicianName,
                          String technicianCode, String technicianLicense) {}

    public record Summary(int stations, int inspected, int notInspected, int captures, int rodentsCaptured) {}

    public record StationLine(String code, String type, String zone, String result) {}

    public record ProductLine(String name, String registryNumber, String lotNumber, String quantity, String unit, String area) {}

    /** svgPath: el trazo de la firma tal como se tomo en el telefono ("M x y L x y ..."). */
    public record Signature(String role, String name, String svgPath) {}
}
