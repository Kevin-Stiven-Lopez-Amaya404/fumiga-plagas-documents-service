package co.fumigaplagas.documents.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class StationResultTest {
    @Test
    void rangoUvYEvidenciaDeRoedorEnElCertificado() {
        assertEquals("158 capturas · lámpara OK", StationResult.describe("UV", Map.of("flies", 150, "midges", 0, "moths", 8, "catchRange", "100+", "lampStatus", "OK"), null));
        assertEquals("Cebo 5 → 2,5 g (50%) · estación suelta", StationResult.describe("EC",
                Map.of("baitInitialG", 5.0, "baitFinalG", 2.5, "baitConsumptionPct", 50, "evidence", "NONE", "rodentCaptured", false, "stationStatus", "LOOSE"), null));
        assertEquals("7 capturas · lámpara OK", StationResult.describe("UV", Map.of("flies", 7, "lampStatus", "OK"), null)); // apps viejas
        assertEquals("Consumo de cebo 50% · roedor capturado muerto · estación buena", StationResult.describe("EC",
                Map.of("baitConsumptionPct", 50, "evidence", "DEAD", "rodentCaptured", true, "stationStatus", "GOOD"), null));
        assertEquals("Consumo de cebo 0% · estación buena", StationResult.describe("EC",
                Map.of("baitConsumptionPct", 0, "evidence", "NONE", "rodentCaptured", false, "stationStatus", "GOOD"), null));
    }
}
