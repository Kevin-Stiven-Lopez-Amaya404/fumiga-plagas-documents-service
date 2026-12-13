package co.fumigaplagas.documents.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;

import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpiryRemindersTest {
    static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
    final LocalDate today = LocalDate.of(2026, 11, 29);
    final List<Certificate> due = new ArrayList<>();
    final Set<String> notified = new HashSet<>();
    final List<Map<String, Object>> events = new ArrayList<>();
    final ExpiryReminders.Candidates candidates = new ExpiryReminders.Candidates() {
        public List<Certificate> expiringBetween(LocalDate from, LocalDate until) {
            return due.stream().filter(c -> c.validUntil().isAfter(from) && !c.validUntil().isAfter(until)).toList();
        }
        public boolean markNotified(UUID id, int days) { return notified.add(id + "/" + days); }
    };
    final ExpiryReminders reminders = new ExpiryReminders(candidates, (type, data) -> events.add(data),
            Clock.fixed(today.atTime(7, 0).atZone(BOGOTA).toInstant(), BOGOTA), "https://app.fp.co/");

    static Certificate cert(String number, LocalDate validUntil) {
        CertificateSnapshot snap = new CertificateSnapshot(null, null, new CertificateSnapshot.Site("Sede Norte", "Cra 1"), null, null,
                List.of(), List.of(), List.of(), null);
        return new Certificate(UUID.randomUUID(), number, UUID.randomUUID(), "OS-1", UUID.randomUUID(), UUID.randomUUID(),
                validUntil.minusMonths(6), validUntil, Certificate.Status.VALID, null, "ABC123", snap, Instant.now());
    }

    @Test
    void avisaA30Y15DiasSinRepetir() {
        Certificate c = cert("CERT-2026-0007", today.plusDays(30));
        due.add(c);
        due.add(cert("CERT-2026-0008", today.plusDays(31))); // aun no
        assertEquals(1, reminders.run());
        assertEquals(30L, events.get(0).get("daysLeft"));
        assertEquals("https://app.fp.co/verificar/ABC123", events.get(0).get("verificationUrl"));
        assertEquals("Sede Norte", events.get(0).get("siteName"));
        assertEquals(0, reminders.run()); // mismo dia: no repite

        assertEquals(15, ExpiryReminders.threshold(15));
        assertEquals(30, ExpiryReminders.threshold(16));
        assertEquals(15, ExpiryReminders.threshold(1));
    }

    @Test
    void siYaFaltanMenosDe15DiasSoloMandaElSegundoAviso() {
        due.add(cert("CERT-2026-0009", today.plusDays(10)));
        assertEquals(1, reminders.run());
        assertEquals(Set.of(due.get(0).id() + "/15"), notified);
    }
}
