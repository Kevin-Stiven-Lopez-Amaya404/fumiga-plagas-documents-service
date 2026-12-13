package co.fumigaplagas.documents.adapter.out.persistence;

import co.fumigaplagas.documents.application.port.out.Ports.CertificateRepository;
import co.fumigaplagas.documents.application.port.out.Ports.ProcessedEvents;
import co.fumigaplagas.documents.application.port.out.Ports.SettingsRepository;
import co.fumigaplagas.documents.application.usecase.ExpiryReminders;
import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import co.fumigaplagas.documents.domain.model.CompanySettings;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Persistencia del esquema documents (fumiga-plagas-documents-db). */
public class JdbcDocuments implements CertificateRepository, SettingsRepository, ProcessedEvents, ExpiryReminders.Candidates {
    private static final String COLUMNS = "id, number, order_id, order_code, customer_id, site_id, service_date, valid_until, "
            + "status, revoked_reason, verification_code, snapshot, issued_at";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final RowMapper<Certificate> certificateRow;

    public JdbcDocuments(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
        this.certificateRow = this::map;
    }

    @Override
    public void insert(Certificate c) {
        jdbc.update("INSERT INTO documents.certificate (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                c.id(), c.number(), c.orderId(), c.orderCode(), c.customerId(), c.siteId(), Date.valueOf(c.serviceDate()),
                Date.valueOf(c.validUntil()), c.status().name().toLowerCase(), c.revokedReason(), c.verificationCode(),
                write(c.snapshot()), Timestamp.from(c.issuedAt()));
    }

    @Override
    public void update(Certificate c) {
        jdbc.update("UPDATE documents.certificate SET status = ?, revoked_reason = ? WHERE id = ?",
                c.status().name().toLowerCase(), c.revokedReason(), c.id());
    }

    @Override
    public Optional<Certificate> findById(UUID id) {
        return one("WHERE id = ?", id);
    }

    @Override
    public Optional<Certificate> findByOrderId(UUID orderId) {
        return one("WHERE order_id = ?", orderId);
    }

    @Override
    public Optional<Certificate> findByVerificationCode(String code) {
        return one("WHERE verification_code = ?", code);
    }

    @Override
    public List<Certificate> search(UUID customerId, LocalDate from, LocalDate to) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (customerId != null) { where.append(" AND customer_id = ?"); args.add(customerId); }
        if (from != null) { where.append(" AND service_date >= ?"); args.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND service_date <= ?"); args.add(Date.valueOf(to)); }
        return jdbc.query("SELECT " + COLUMNS + " FROM documents.certificate" + where + " ORDER BY service_date DESC, number DESC LIMIT 500",
                certificateRow, args.toArray());
    }

    @Override
    public Optional<LocalDate> previousServiceDate(UUID siteId, LocalDate before) {
        return Optional.ofNullable(jdbc.queryForObject("SELECT max(service_date) FROM documents.certificate WHERE site_id = ? AND service_date < ?",
                Date.class, siteId, Date.valueOf(before))).map(Date::toLocalDate);
    }

    @Override
    public List<Certificate> expiringBetween(LocalDate fromExclusive, LocalDate until) {
        return jdbc.query("SELECT " + COLUMNS + " FROM documents.certificate c WHERE status = 'valid' AND valid_until > ? AND valid_until <= ?"
                + " AND NOT EXISTS (SELECT 1 FROM documents.certificate n WHERE n.site_id = c.site_id AND n.status = 'valid' AND n.valid_until > c.valid_until)",
                certificateRow, Date.valueOf(fromExclusive), Date.valueOf(until));
    }

    @Override
    public boolean markNotified(UUID certificateId, int daysBefore) {
        return jdbc.update("INSERT INTO documents.expiry_notice (certificate_id, days_before) VALUES (?, ?) ON CONFLICT DO NOTHING",
                certificateId, daysBefore) == 1;
    }

    @Override
    public long nextSequence() {
        return jdbc.queryForObject("SELECT nextval('documents.certificate_seq')", Long.class);
    }

    @Override
    public CompanySettings get() {
        return jdbc.queryForObject("SELECT * FROM documents.settings WHERE id = 1", (rs, i) -> new CompanySettings(
                rs.getString("company_name"), rs.getString("nit"), rs.getString("address"), rs.getString("city"),
                rs.getString("phone"), rs.getString("email"), rs.getString("sanitary_license"),
                rs.getString("technical_lead_name"), rs.getString("technical_lead_license")));
    }

    @Override
    public void save(CompanySettings s) {
        jdbc.update("UPDATE documents.settings SET company_name = ?, nit = ?, address = ?, city = ?, phone = ?, email = ?, "
                        + "sanitary_license = ?, technical_lead_name = ?, technical_lead_license = ?, updated_at = now() WHERE id = 1",
                s.companyName(), s.nit(), s.address(), s.city(), s.phone(), s.email(), s.sanitaryLicense(),
                s.technicalLeadName(), s.technicalLeadLicense());
    }

    @Override
    public boolean markProcessed(UUID eventId) {
        return jdbc.update("INSERT INTO documents.processed_event (event_id) VALUES (?) ON CONFLICT DO NOTHING", eventId) == 1;
    }

    private Optional<Certificate> one(String where, Object arg) {
        return jdbc.query("SELECT " + COLUMNS + " FROM documents.certificate " + where, certificateRow, arg).stream().findFirst();
    }

    private Certificate map(ResultSet rs, int row) throws SQLException {
        return new Certificate(rs.getObject("id", UUID.class), rs.getString("number"), rs.getObject("order_id", UUID.class),
                rs.getString("order_code"), rs.getObject("customer_id", UUID.class), rs.getObject("site_id", UUID.class),
                rs.getDate("service_date").toLocalDate(), rs.getDate("valid_until").toLocalDate(),
                Certificate.Status.valueOf(rs.getString("status").toUpperCase()), rs.getString("revoked_reason"),
                rs.getString("verification_code"), read(rs.getString("snapshot")), rs.getTimestamp("issued_at").toInstant());
    }

    private String write(CertificateSnapshot s) {
        try {
            return json.writeValueAsString(s);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo guardar el certificado", e);
        }
    }

    private CertificateSnapshot read(String s) {
        try {
            return json.readValue(s, CertificateSnapshot.class);
        } catch (Exception e) {
            throw new IllegalStateException("Certificado ilegible", e);
        }
    }
}
