package co.fumigaplagas.documents.domain.model;

import co.fumigaplagas.documents.domain.DocumentsException;

/** HU-ADM-014: datos de la empresa que salen en cada certificado. El responsable tecnico firma los certificados (RN-DOC-03). */
public record CompanySettings(String companyName, String nit, String address, String city, String phone, String email,
                              String sanitaryLicense, String technicalLeadName, String technicalLeadLicense) {
    public CompanySettings {
        if (blank(companyName) || blank(nit) || blank(address) || blank(city)) {
            throw DocumentsException.invalid("DOC_SETTINGS_INVALID", "Nombre, NIT, direccion y ciudad de la empresa son obligatorios");
        }
        if (blank(technicalLeadName) || blank(technicalLeadLicense)) {
            throw DocumentsException.invalid("DOC_TECHNICAL_LEAD", "El certificado necesita el responsable tecnico y su matricula");
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
