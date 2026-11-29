package co.fumigaplagas.documents.domain.model;

import co.fumigaplagas.documents.domain.DocumentsException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Certificado de servicio de control de plagas (RN-DOC-01: uno por orden finalizada). */
public record Certificate(UUID id, String number, UUID orderId, String orderCode, UUID customerId, UUID siteId,
                          LocalDate serviceDate, LocalDate validUntil, Status status, String revokedReason,
                          String verificationCode, CertificateSnapshot snapshot, Instant issuedAt) {

    public enum Status { VALID, REVOKED }

    /** Estado que ve un auditor: vigente, vencido o anulado (HU-PUB-001). */
    public enum Validity { VALID, EXPIRED, REVOKED }

    public Validity validityOn(LocalDate today) {
        if (status == Status.REVOKED) return Validity.REVOKED;
        return today.isAfter(validUntil) ? Validity.EXPIRED : Validity.VALID;
    }

    public Certificate revoke(String reason) {
        if (status == Status.REVOKED) throw DocumentsException.conflict("DOC_ALREADY_REVOKED", "El certificado " + number + " ya esta anulado");
        if (reason == null || reason.isBlank()) throw DocumentsException.invalid("DOC_REVOKE_REASON", "Indica por que se anula el certificado");
        return new Certificate(id, number, orderId, orderCode, customerId, siteId, serviceDate, validUntil, Status.REVOKED,
                reason.trim(), verificationCode, snapshot, issuedAt);
    }

    /** RN-DOC-02: numero consecutivo por año, p. ej. CERT-2026-0123 (crece a mas cifras si pasa de 9999). */
    public static String number(int year, long sequence) {
        return "CERT-%d-%04d".formatted(year, sequence);
    }
}
