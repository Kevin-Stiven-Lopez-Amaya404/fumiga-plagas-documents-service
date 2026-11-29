package co.fumigaplagas.documents.adapter.in.schedule;

import co.fumigaplagas.documents.application.usecase.ExpiryReminders;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/** RN-DOC-07: una vez al dia (7:00 Bogota por defecto) publica los avisos de vencimiento; notifications envia el correo. */
@EnableScheduling
public class ExpiryReminderJob {
    private static final Logger log = LoggerFactory.getLogger(ExpiryReminderJob.class);
    private final ExpiryReminders reminders;
    private final TransactionTemplate tx;

    public ExpiryReminderJob(ExpiryReminders reminders, TransactionTemplate tx) {
        this.reminders = reminders;
        this.tx = tx;
    }

    @Scheduled(cron = "${fumiga.documents.expiry-cron:0 0 7 * * *}", zone = "America/Bogota")
    public void run() {
        // marcar "avisado" y escribir el evento en el outbox van en la misma transaccion
        Integer sent = tx.execute(s -> reminders.run());
        log.info("Avisos de vencimiento publicados: {}", sent);
    }
}
