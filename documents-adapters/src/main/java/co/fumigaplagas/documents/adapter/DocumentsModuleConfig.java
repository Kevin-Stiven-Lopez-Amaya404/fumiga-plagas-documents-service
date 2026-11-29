package co.fumigaplagas.documents.adapter;

import co.fumigaplagas.documents.adapter.in.events.OrderFinalizedListener;
import co.fumigaplagas.documents.adapter.out.http.HttpGateways;
import co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer;
import co.fumigaplagas.documents.adapter.out.persistence.JdbcDocuments;
import co.fumigaplagas.documents.application.usecase.Certificates;
import co.fumigaplagas.platform.events.EventEnvelope;
import co.fumigaplagas.documents.adapter.in.schedule.ExpiryReminderJob;
import co.fumigaplagas.documents.application.usecase.ExpiryReminders;
import co.fumigaplagas.platform.outbox.JdbcOutbox;
import co.fumigaplagas.platform.security.ServiceTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.ZoneId;
import java.util.function.Supplier;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

/** Wiring del servicio documents. */
@Configuration
public class DocumentsModuleConfig {
    /** Sin 0/O/1/I para que el codigo se pueda dictar o escribir a mano. */
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    @Bean
    Clock documentsClock() {
        return Clock.system(ZoneId.of("America/Bogota"));
    }

    @Bean
    JdbcDocuments documentsRepository(JdbcTemplate jdbc, ObjectMapper json) {
        return new JdbcDocuments(jdbc, json);
    }

    @Bean
    HttpGateways documentsGateways(RestClient.Builder http, ObjectMapper json, @Value("${fumiga.jwt.secret}") String secret,
                                   @Value("${fumiga.operations.url}") String operationsUrl,
                                   @Value("${fumiga.customers.url}") String customersUrl) {
        return new HttpGateways(http, new ServiceTokens(secret, "documents-service"), json, operationsUrl, customersUrl);
    }

    /** Codigo de verificacion del QR: 12 caracteres aleatorios (no se puede adivinar ni recorrer). */
    @Bean
    Supplier<String> verificationCodes() {
        SecureRandom random = new SecureRandom();
        return () -> {
            char[] code = new char[12];
            for (int i = 0; i < code.length; i++) code[i] = CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)];
            return new String(code);
        };
    }

    @Bean
    Certificates certificates(JdbcDocuments repo, HttpGateways gateways, JdbcTemplate jdbc, ObjectMapper json,
                              Supplier<String> verificationCodes, Clock documentsClock,
                              @Value("${fumiga.public-web-url}") String publicWebUrl) {
        JdbcOutbox outbox = new JdbcOutbox(jdbc, json, "documents");
        return new Certificates(repo, repo, gateways, gateways, repo, outbox::record, new OpenPdfRenderer(),
                verificationCodes, documentsClock, publicWebUrl);
    }

    @Bean
    ExpiryReminders expiryReminders(JdbcDocuments repo, JdbcTemplate jdbc, ObjectMapper json, Clock documentsClock,
                                    @Value("${fumiga.public-web-url}") String publicWebUrl) {
        return new ExpiryReminders(repo, new JdbcOutbox(jdbc, json, "documents")::record, documentsClock, publicWebUrl);
    }

    @Bean
    ExpiryReminderJob expiryReminderJob(ExpiryReminders reminders, TransactionTemplate tx) {
        return new ExpiryReminderJob(reminders, tx);
    }

    // ---------- ADR-005: cola de operations.order.finalized con su cola de mensajes muertos ----------
    @Bean
    Queue orderFinalizedQueue() {
        return QueueBuilder.durable(OrderFinalizedListener.QUEUE)
                .deadLetterExchange("").deadLetterRoutingKey(OrderFinalizedListener.DLQ).build();
    }

    @Bean
    Queue orderFinalizedDlq() {
        return QueueBuilder.durable(OrderFinalizedListener.DLQ).build();
    }

    @Bean
    Binding orderFinalizedBinding(Queue orderFinalizedQueue) {
        return BindingBuilder.bind(orderFinalizedQueue).to(new TopicExchange(EventEnvelope.EXCHANGE, true, false))
                .with("operations.order.finalized");
    }

    @Bean
    OrderFinalizedListener orderFinalizedListener(Certificates certificates, TransactionTemplate tx, ObjectMapper json) {
        return new OrderFinalizedListener(certificates, tx, json);
    }
}
