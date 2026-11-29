package co.fumigaplagas.documents.application.usecase;

import co.fumigaplagas.documents.application.port.out.Ports.EventPublisher;
import co.fumigaplagas.documents.domain.model.Certificate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * RN-DOC-07: avisa al cliente cuando su certificado vigente esta por vencer, a los 30 y a los 15 dias. Corre una vez al dia;
 * si un dia no corrio, el siguiente igual avisa (busca "vence en N dias o menos" y recuerda lo ya avisado).
 * No avisa si la sede ya tiene un certificado mas nuevo (el servicio ya se renovo).
 */
public class ExpiryReminders {
    public static final int FIRST = 30;
    public static final int SECOND = 15;

    public interface Candidates {
        /** Certificados vigentes que vencen entre manana y "until", sin otro certificado vigente mas nuevo en la misma sede. */
        List<Certificate> expiringBetween(LocalDate fromExclusive, LocalDate until);

        /** true si es la primera vez que se avisa este certificado en este umbral. */
        boolean markNotified(UUID certificateId, int daysBefore);
    }

    private final Candidates candidates;
    private final EventPublisher events;
    private final Clock clock;
    private final String publicWebUrl;

    public ExpiryReminders(Candidates candidates, EventPublisher events, Clock clock, String publicWebUrl) {
        this.candidates = candidates;
        this.events = events;
        this.clock = clock;
        this.publicWebUrl = publicWebUrl.replaceAll("/+$", "");
    }

    /** Umbral que aplica: 15 si faltan 15 dias o menos, 30 si faltan 30 o menos. */
    static int threshold(long daysLeft) {
        return daysLeft <= SECOND ? SECOND : FIRST;
    }

    /** Devuelve cuantos avisos nuevos se publicaron. */
    public int run() {
        LocalDate today = LocalDate.now(clock);
        int sent = 0;
        for (Certificate c : candidates.expiringBetween(today, today.plusDays(FIRST))) {
            long daysLeft = ChronoUnit.DAYS.between(today, c.validUntil());
            if (!candidates.markNotified(c.id(), threshold(daysLeft))) continue;
            events.publish("documents.certificate.expiring", Map.of(
                    "certificateId", c.id().toString(), "customerId", c.customerId().toString(), "number", c.number(),
                    "siteName", c.snapshot().site().name(), "validUntil", c.validUntil().toString(), "daysLeft", daysLeft,
                    "verificationUrl", publicWebUrl + "/verificar/" + c.verificationCode()));
            sent++;
        }
        return sent;
    }
}
