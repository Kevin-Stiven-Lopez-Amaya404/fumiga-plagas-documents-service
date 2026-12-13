package co.fumigaplagas.documents.adapter.out.http;

import co.fumigaplagas.documents.application.port.out.Ports.CustomerData;
import co.fumigaplagas.documents.application.port.out.Ports.CustomersGateway;
import co.fumigaplagas.documents.application.port.out.Ports.OperationsGateway;
import co.fumigaplagas.documents.application.port.out.Ports.OrderData;
import co.fumigaplagas.documents.application.port.out.Ports.ProductData;
import co.fumigaplagas.documents.application.port.out.Ports.SignatureData;
import co.fumigaplagas.documents.application.port.out.Ports.StationData;
import co.fumigaplagas.documents.application.port.out.Ports.TechnicianData;
import co.fumigaplagas.documents.application.port.out.Ports.VisitData;
import co.fumigaplagas.platform.security.ServiceTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * ADR-005: documents lee de operations y customers por su API publica, con un token de servicio (rol SERVICE).
 * Se lee como JSON generico: solo se toman los campos que el certificado necesita.
 */
public class HttpGateways implements OperationsGateway, CustomersGateway {
    private final RestClient operations;
    private final RestClient customers;
    private final ObjectMapper json;

    public HttpGateways(RestClient.Builder http, ServiceTokens tokens, ObjectMapper json, String operationsUrl, String customersUrl) {
        this.operations = http.clone().baseUrl(operationsUrl)
                .requestInterceptor((req, body, exec) -> { req.getHeaders().set(HttpHeaders.AUTHORIZATION, tokens.bearer()); return exec.execute(req, body); })
                .build();
        this.customers = http.clone().baseUrl(customersUrl)
                .requestInterceptor((req, body, exec) -> { req.getHeaders().set(HttpHeaders.AUTHORIZATION, tokens.bearer()); return exec.execute(req, body); })
                .build();
        this.json = json;
    }

    @Override
    public Optional<OrderData> order(UUID orderId) {
        JsonNode d = get(operations, "/api/v1/orders/{id}", orderId);
        if (d == null) return Optional.empty();
        JsonNode o = d.path("order");
        Map<String, JsonNode> inspections = new HashMap<>();
        d.path("inspections").forEach(i -> inspections.put(i.path("stationId").asText(), i));
        List<StationData> stations = stream(o.path("scope")).map(s -> {
            String id = s.path("stationId").asText();
            JsonNode inspection = inspections.get(id);
            JsonNode skipped = d.path("skippedStations").path(id);
            return new StationData(s.path("code").asText(), s.path("type").asText(), text(s, "zone"),
                    inspection == null ? null : json.convertValue(inspection.path("data"), Map.class),
                    inspection == null ? null : text(inspection, "observation"), skipped.isMissingNode() ? null : skipped.asText());
        }).toList();
        List<ProductData> products = stream(d.path("applications")).map(a -> new ProductData(a.path("productName").asText(),
                text(a, "activeIngredient"), a.path("registryNumber").asText(), a.path("lotNumber").asText(),
                a.path("quantity").decimalValue().stripTrailingZeros().toPlainString(), a.path("unit").asText(), text(a, "area"),
                text(a, "targetPest"), text(a, "method"), text(a, "controlType"))).toList();
        List<SignatureData> signatures = stream(d.path("signatures")).map(s -> new SignatureData(
                s.path("signer").asText().toUpperCase(),
                // el cargo (opcional) va junto al nombre en el certificado: "Laura Botero (Jefe de calidad)"
                s.path("signerName").asText() + (text(s, "signerRole") == null ? "" : " (" + text(s, "signerRole") + ")"),
                text(s, "signerDocument"), s.path("svgPath").asText())).toList();
        JsonNode site = o.path("site");
        JsonNode v = d.path("visit");
        VisitData visit = new VisitData(text(site, "contactName"), text(site, "contactPhone"), instant(v, "startedAt"),
                instant(v, "finalizedAt"), text(v, "infestationLevel"), text(v, "findings"));
        return Optional.of(new OrderData(orderId, o.path("code").asText(), o.path("status").asText(),
                UUID.fromString(o.path("customerId").asText()), UUID.fromString(o.path("siteId").asText()),
                site.path("siteName").asText(), site.path("siteAddress").asText(), LocalDate.parse(o.path("date").asText()),
                o.path("slotStart").asText().substring(0, 5) + "-" + o.path("slotEnd").asText().substring(0, 5),
                o.path("serviceType").asText(), o.path("technicianId").isNull() ? null : UUID.fromString(o.path("technicianId").asText()),
                stations, products, signatures, visit));
    }

    @Override
    public Optional<TechnicianData> technician(UUID technicianId) {
        JsonNode list = get(operations, "/api/v1/technicians", null);
        if (list == null) return Optional.empty();
        return stream(list).filter(t -> t.path("technician").path("id").asText().equals(technicianId.toString())).findFirst()
                .map(t -> new TechnicianData(t.path("technician").path("fullName").asText(), t.path("technician").path("code").asText(),
                        text(t.path("license"), "number")));
    }

    @Override
    public Optional<CustomerData> customer(UUID customerId) {
        JsonNode d = get(customers, "/api/v1/customers/{id}", customerId);
        if (d == null) return Optional.empty();
        JsonNode nit = d.path("customer").path("nit");
        JsonNode days = d.path("plan").path("certificateValidityDays");
        Map<UUID, String> siteCities = new HashMap<>();
        stream(d.path("sites")).map(s -> s.path("site")).filter(s -> text(s, "city") != null)
                .forEach(s -> siteCities.put(UUID.fromString(s.path("id").asText()), text(s, "city")));
        return Optional.of(new CustomerData(d.path("customer").path("legalName").asText(),
                nit.isObject() ? nit.path("value").asText() : nit.asText(), days.isNumber() ? days.asInt() : null,
                text(d.path("customer"), "city"), siteCities));
    }

    private static JsonNode get(RestClient client, String path, UUID id) {
        try {
            return (id == null ? client.get().uri(path) : client.get().uri(path, id)).retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? null : v.asText();
    }

    private static Instant instant(JsonNode node, String field) {
        String v = text(node, field);
        return v == null ? null : Instant.parse(v);
    }

    private static java.util.stream.Stream<JsonNode> stream(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false);
    }
}
