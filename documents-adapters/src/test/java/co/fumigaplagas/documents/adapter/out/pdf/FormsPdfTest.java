package co.fumigaplagas.documents.adapter.out.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.ProductLine;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.Signature;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.StationLine;
import co.fumigaplagas.documents.domain.model.CompanySettings;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Los formatos en papel del cliente (fotos del 2026-12-12) salen llenos con los datos del servicio. */
class FormsPdfTest {

    static Certificate cert(List<StationLine> stations, CertificateSnapshot.Visit visit) {
        var snap = new CertificateSnapshot(
                new CompanySettings("Empresa de Prueba S.A.S.", "900.000.000-1", "Calle 1", "Neiva", null, null, null, "Ing. Prueba", "MP 1"),
                new CertificateSnapshot.Customer("Cliente Ejemplo S.A.", "900.111.222-3"), new CertificateSnapshot.Site("Planta", "Km 5"),
                new CertificateSnapshot.Service("OS-2026-9", LocalDate.of(2026, 11, 30), "13:00-15:00", "Control general, Desratización",
                        "Tecnico Uno", "TEC-1", null),
                new CertificateSnapshot.Summary(stations.size(), stations.size(), 0, 0, 0), stations,
                List.of(new ProductLine("Rodenticida X", "REG-1", "L1", "20", "g", "Areas totales", "Brodifacoum", "Roedores", "Cebo", "CHEMICAL")),
                List.of(new Signature("Técnico", "Tecnico Uno", "M1 1 L2 2", null), new Signature("Cliente", "Encargado Uno", "M1 1 L3 3", "1077000000")),
                visit);
        return new Certificate(UUID.randomUUID(), "CERT-2026-0009", UUID.randomUUID(), "OS-2026-9", UUID.randomUUID(), UUID.randomUUID(),
                LocalDate.of(2026, 11, 30), LocalDate.of(2027, 2, 28), Certificate.Status.VALID, null, "ABC", snap, Instant.now());
    }

    static String text(byte[] pdf) throws Exception {
        PdfReader reader = new PdfReader(pdf);
        StringBuilder sb = new StringBuilder();
        for (int p = 1; p <= reader.getNumberOfPages(); p++) sb.append(new PdfTextExtractor(reader).getTextFromPage(p)).append('\n');
        return sb.toString();
    }

    @Test
    void losTresFormatosConLosDatosDelServicio() throws Exception {
        var ec = new StationLine("EC-01", "EC", "Bodega", "", Map.of("baitInitialG", 5.0, "baitFinalG", 2.5, "baitConsumptionPct", 50,
                "evidence", "TRACES", "stationStatus", "LOOSE", "rodenticide", "Brodifacoum", "rodenticideSince", "2026-11-15"), null);
        var uv = new StationLine("UV-01", "UV", "Sala de proceso", "", Map.of("flies", 150, "moths", 8, "catchRange", "100+", "unitCleaned", true), null);
        var visit = new CertificateSnapshot.Visit("Encargado Uno", "3170000000", Instant.parse("2026-11-30T18:30:00Z"),
                Instant.parse("2026-11-30T19:30:00Z"), "LOW", "Heces en bodega");
        String t = text(FormsPdf.render(cert(List.of(ec, uv), visit)));

        assertTrue(t.contains("FMP-SST-F-037") && t.contains("FMP-SST-F-036") && t.contains("FMP-SST-F-034"), t);
        assertTrue(t.contains("[X] Control general") && t.contains("[X] Desratización") && t.contains("[  ] Poda y jardinería"), t);
        assertTrue(t.contains("[X] BAJA"), t);
        assertTrue(t.contains("13:30"), "hora de inicio en Colombia: " + t);
        assertTrue(t.contains("Caja suelta · presencia de heces o rastros"), t);
        assertTrue(t.contains("2,5") && t.contains("Brodifacoum") && t.contains("2026-11-15"), t);
        assertTrue(t.contains("158 (100+)") && t.contains("150"), t);
        assertTrue(t.contains("CC 1077000000"), t);
    }

    @Test
    void sinCebosNiLamparasSoloLaOrdenYCertificadosViejosSinVisita() throws Exception {
        byte[] pdf = FormsPdf.render(cert(List.of(new StationLine("TP-01", "TP", null, "3 capturas", null, null)), null));
        assertEquals(1, new PdfReader(pdf).getNumberOfPages());
        assertFalse(text(pdf).contains("FMP-SST-F-036"));
    }
}
