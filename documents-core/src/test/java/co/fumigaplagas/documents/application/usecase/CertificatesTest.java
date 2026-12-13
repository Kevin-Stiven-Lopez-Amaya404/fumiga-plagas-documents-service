package co.fumigaplagas.documents.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.fumigaplagas.documents.application.port.out.Ports;
import co.fumigaplagas.documents.application.port.out.Ports.CustomerData;
import co.fumigaplagas.documents.application.port.out.Ports.OrderData;
import co.fumigaplagas.documents.application.port.out.Ports.ProductData;
import co.fumigaplagas.documents.application.port.out.Ports.SignatureData;
import co.fumigaplagas.documents.application.port.out.Ports.StationData;
import co.fumigaplagas.documents.application.port.out.Ports.TechnicianData;
import co.fumigaplagas.documents.domain.DocumentsException;
import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CompanySettings;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class CertificatesTest {
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T20:00:00Z"), ZoneId.of("America/Bogota"));
    static final UUID CUSTOMER = UUID.randomUUID();
    static final UUID TECH = UUID.randomUUID();

    final Map<UUID, Certificate> stored = new HashMap<>();
    final Map<UUID, OrderData> orders = new HashMap<>();
    final Set<UUID> seenEvents = new HashSet<>();
    final List<String> published = new ArrayList<>();
    final AtomicLong seq = new AtomicLong();
    Integer validityDays = 180;
    final Map<UUID, String> siteCities = new HashMap<>();
    CompanySettings company = new CompanySettings("Fumiga Plagas S.A.S.", "901.884.210-9", "Calle 80", "Bogota", null, null, null,
            "Ing. Mauricio Restrepo", "MP 25202");

    final Certificates certificates = new Certificates(
            new Ports.CertificateRepository() {
                public void insert(Certificate c) { stored.put(c.id(), c); }
                public void update(Certificate c) { stored.put(c.id(), c); }
                public Optional<Certificate> findById(UUID id) { return Optional.ofNullable(stored.get(id)); }
                public Optional<Certificate> findByOrderId(UUID id) { return stored.values().stream().filter(c -> c.orderId().equals(id)).findFirst(); }
                public Optional<Certificate> findByVerificationCode(String code) { return stored.values().stream().filter(c -> c.verificationCode().equals(code)).findFirst(); }
                public List<Certificate> search(UUID customerId, LocalDate from, LocalDate to) {
                    return stored.values().stream().filter(c -> customerId == null || c.customerId().equals(customerId)).toList();
                }
                public Optional<LocalDate> previousServiceDate(UUID siteId, LocalDate before) {
                    return stored.values().stream().filter(c -> c.siteId().equals(siteId) && c.serviceDate().isBefore(before))
                            .map(Certificate::serviceDate).max(LocalDate::compareTo);
                }
                public long nextSequence() { return seq.incrementAndGet(); }
            },
            new Ports.SettingsRepository() {
                public CompanySettings get() { return company; }
                public void save(CompanySettings s) { company = s; }
            },
            new Ports.OperationsGateway() {
                public Optional<OrderData> order(UUID id) { return Optional.ofNullable(orders.get(id)); }
                public Optional<TechnicianData> technician(UUID id) { return Optional.of(new TechnicianData("Roberto Mendoza", "TEC-402", "CAP-2024-892")); }
            },
            id -> Optional.of(new CustomerData("Empresa Ejemplo S.A.", "900.123.456-7", validityDays, "Bogota", siteCities)),
            seenEvents::add,
            (type, data) -> published.add(type),
            new Ports.PdfRenderer() {
                public byte[] render(Certificate c, String url) { return url.getBytes(); }
                public byte[] renderForms(Certificate c) { return c.number().getBytes(); }
            },
            () -> "CODE" + seq.get(),
            CLOCK, "https://portal.fumigaplagas.co/");

    OrderData order(String status) {
        UUID id = UUID.randomUUID();
        OrderData o = new OrderData(id, "OS-2026-133", status, CUSTOMER, UUID.randomUUID(), "Sede Norte", "Autopista Norte Km 19",
                LocalDate.of(2026, 11, 29), "10:00-12:00", "Control integrado de plagas", TECH,
                List.of(new StationData("EC-01", "EC", "Perimetro", Map.of("baitConsumptionPct", 50, "rodentCaptured", true,
                                "baitReplaced", true, "stationStatus", "GOOD"), "Caja suelta", null),
                        new StationData("UV-01", "UV", "Almacen", Map.of("flies", 3, "mosquitoes", 1, "lampStatus", "TUBE_BROKEN", "structuralBreach", true), null, null),
                        new StationData("TP-02", "TP", "Almacen", null, null, "Zona bloqueada")),
                List.of(new ProductData("Bromadiolona", "Bromadiolona 0,005%", "Reg. ICA 4821-CO", "BR-2025-09", "0.16", "kg", "Perimetro",
                        "Roedores", "Cebo", "CHEMICAL")),
                List.of(new SignatureData("TECHNICIAN", "Roberto Mendoza", null, "M1 1 L2 2"), new SignatureData("CUSTOMER", "Carlos Mendoza", "1077840532", "M1 1 L3 3")),
                new Ports.VisitData("Carlos Mendoza", "3001234567", Instant.parse("2026-11-29T15:00:00Z"), Instant.parse("2026-11-29T16:30:00Z"),
                        "LOW", "Heces en bodega 2"));
        orders.put(id, o);
        return o;
    }

    @Test
    void emiteElCertificadoDeUnaOrdenFinalizadaConSuResumen() {
        OrderData o = order("FINALIZED");
        Certificate c = certificates.issueFor(o.id());

        assertEquals("CERT-2026-0001", c.number()); // RN-DOC-02
        assertEquals(LocalDate.of(2027, 5, 28), c.validUntil()); // 180 dias (RN-DOC-03)
        var s = c.snapshot();
        assertEquals(3, s.summary().stations());
        assertEquals(1, s.summary().notInspected());
        assertEquals(4, s.summary().captures());
        assertEquals(1, s.summary().rodentsCaptured());
        assertEquals("Consumo de cebo 50% · roedor capturado · cebo repuesto · estación buena", s.stations().get(0).result());
        assertEquals("4 capturas · tubo roto · brecha estructural", s.stations().get(1).result());
        assertEquals("No inspeccionada: Zona bloqueada", s.stations().get(2).result());
        assertEquals("Ing. Mauricio Restrepo", s.company().technicalLeadName());
        assertEquals("Roberto Mendoza", s.service().technicianName());
        // lo que necesitan los formatos en papel (FMP-SST-F-037, 036, 034)
        assertEquals("Caja suelta", s.stations().get(0).observation());
        assertEquals(50, s.stations().get(0).data().get("baitConsumptionPct"));
        assertEquals("Zona bloqueada", s.stations().get(2).observation());
        assertEquals("Roedores", s.products().get(0).targetPest());
        assertEquals("1077840532", s.signatures().get(1).document());
        assertEquals("LOW", s.visit().infestationLevel());
        assertEquals(c.number(), new String(certificates.formsPdf(c.id(), null)));
        assertEquals(List.of("documents.certificate.issued"), published);
        assertEquals("https://portal.fumigaplagas.co/verificar/" + c.verificationCode(), certificates.verificationUrl(c));
    }

    @Test
    void elFormatoLlevaLaCiudadDeLaSedeYLaFechaDeLaLecturaAnterior() {
        OrderData first = order("FINALIZED");
        var s1 = certificates.issueFor(first.id()).snapshot();
        assertEquals("Bogota", s1.site().city()); // la sede no tiene ciudad propia: la del cliente
        assertNull(s1.visit().previousReading()); // primer servicio en la sede

        siteCities.put(first.siteId(), "Funza");
        OrderData o = first;
        OrderData next = new OrderData(UUID.randomUUID(), "OS-2026-140", "FINALIZED", o.customerId(), o.siteId(), o.siteName(), o.siteAddress(),
                o.date().plusDays(15), o.slot(), o.serviceType(), o.technicianId(), o.stations(), o.products(), o.signatures(), o.visit());
        orders.put(next.id(), next);
        var s2 = certificates.issueFor(next.id()).snapshot();
        assertEquals("Funza", s2.site().city());
        assertEquals(o.date(), s2.visit().previousReading());
    }

    @Test
    void unaOrdenSinFinalizarNoTieneCertificado() {
        OrderData o = order("IN_PROGRESS");
        var e = assertThrows(DocumentsException.class, () -> certificates.issueFor(o.id()));
        assertEquals("DOC_ORDER_NOT_FINALIZED", e.code());
    }

    @Test
    void elMismoEventoODosEventosDeLaMismaOrdenEmitenUnSoloCertificado() {
        OrderData o = order("FINALIZED");
        UUID event = UUID.randomUUID();
        certificates.onOrderFinalized(event, o.id());
        certificates.onOrderFinalized(event, o.id());            // reentrega del broker
        certificates.onOrderFinalized(UUID.randomUUID(), o.id()); // otro evento de la misma orden
        assertEquals(1, stored.size());
        assertSame(stored.values().iterator().next(), certificates.issueFor(o.id()));
    }

    @Test
    void sinPlanVigenteUsaLaVigenciaCorta() {
        validityDays = null;
        Certificate c = certificates.issueFor(order("FINALIZED").id());
        assertEquals(LocalDate.of(2027, 2, 27), c.validUntil());
    }

    @Test
    void verificacionPublicaMuestraVigenteVencidoOAnulado() {
        Certificate c = certificates.issueFor(order("FINALIZED").id());
        assertEquals(Certificate.Validity.VALID, certificates.verify(c.verificationCode()).validity());
        assertEquals(Certificate.Validity.EXPIRED, c.validityOn(LocalDate.of(2027, 5, 29)));

        certificates.revoke(c.id(), "Datos del cliente equivocados");
        var v = certificates.verify(c.verificationCode());
        assertEquals(Certificate.Validity.REVOKED, v.validity());
        assertEquals("Datos del cliente equivocados", v.revokedReason());
        assertThrows(DocumentsException.class, () -> certificates.verify("NO-EXISTE"));
    }

    @Test
    void unClienteSoloVeSusCertificados() {
        Certificate c = certificates.issueFor(order("FINALIZED").id());
        assertEquals(1, certificates.search(CUSTOMER, null, null, null).size());
        assertTrue(certificates.search(UUID.randomUUID(), CUSTOMER, null, null).isEmpty()); // el filtro no amplia el alcance
        assertThrows(DocumentsException.class, () -> certificates.get(c.id(), UUID.randomUUID()));
        assertNull(certificates.get(c.id(), CUSTOMER).revokedReason());
    }
}
