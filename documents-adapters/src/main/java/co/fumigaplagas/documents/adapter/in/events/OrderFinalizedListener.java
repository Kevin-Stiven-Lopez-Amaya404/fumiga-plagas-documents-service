package co.fumigaplagas.documents.adapter.in.events;

import co.fumigaplagas.documents.application.usecase.Certificates;
import co.fumigaplagas.platform.events.EventEnvelope;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADR-005 / RN-DOC-01: al finalizarse una orden se emite su certificado. Si falla (p. ej. operations caido), Spring reintenta
 * con espera creciente; despues de 5 intentos el mensaje pasa a la cola .dlq para revisarlo, sin perderse.
 */
public class OrderFinalizedListener {
    public static final String QUEUE = "documents.order-finalized";
    public static final String DLQ = QUEUE + ".dlq";
    private static final Logger log = LoggerFactory.getLogger(OrderFinalizedListener.class);

    private final Certificates certificates;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public OrderFinalizedListener(Certificates certificates, TransactionTemplate tx, ObjectMapper json) {
        this.certificates = certificates;
        this.tx = tx;
        this.json = json;
    }

    @RabbitListener(queues = QUEUE)
    public void on(Message message) throws IOException {
        EventEnvelope event = json.readValue(message.getBody(), EventEnvelope.class);
        UUID orderId = UUID.fromString(String.valueOf(event.data().get("orderId")));
        // Marcar el evento y emitir en la misma transaccion: si la emision falla, el evento se puede reintentar.
        tx.executeWithoutResult(s -> certificates.onOrderFinalized(event.id(), orderId));
        log.info("Certificado emitido para la orden {} ({})", event.data().get("code"), orderId);
    }
}
