package co.fumigaplagas.documents.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class StationResultTest {
    @Test
    void rangoUvYEvidenciaDeRoedorEnElCertificado() {
        assertEquals("26-50 capturas · lámpara OK", StationResult.describe("UV", Map.of("catchRange", "26-50", "lampStatus", "OK"), null));
        assertEquals("7 capturas · lámpara OK", StationResult.describe("UV", Map.of("flies", 7, "lampStatus", "OK"), null)); // apps viejas
        assertEquals("Consumo de cebo 50% · roedor capturado muerto · estación buena", StationResult.describe("EC",
                Map.of("baitConsumptionPct", 50, "evidence", "DEAD", "rodentCaptured", true, "stationStatus", "GOOD"), null));
        assertEquals("Consumo de cebo 0% · estación buena", StationResult.describe("EC",
                Map.of("baitConsumptionPct", 0, "evidence", "NONE", "rodentCaptured", false, "stationStatus", "GOOD"), null));
    }
}
