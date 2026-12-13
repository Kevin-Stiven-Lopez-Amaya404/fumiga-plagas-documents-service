package co.fumigaplagas.documents.domain.model;

import java.util.List;
import java.util.Map;

/** Traduce el resultado de una inspeccion (RN-OPS-05) a una linea legible para el certificado. */
public final class StationResult {
    static final List<String> UV_COUNTERS = List.of("flies", "mosquitoes", "midges", "moths", "wasps", "others");
    static final List<String> TP_COUNTERS = List.of("cockroaches", "ants", "spiders", "others");
    private static final Map<String, String> STATION_STATUS =
            Map.of("GOOD", "buena", "LOOSE", "suelta", "DAMAGED", "dañada", "MISSING", "faltante", "REPLACED", "reemplazada");
    private static final Map<String, String> LAMP_STATUS =
            Map.of("OK", "lámpara OK", "TUBE_BROKEN", "tubo roto", "NEEDS_CLEANING", "requiere limpieza", "BALLAST_FAILING", "falla de balasto");

    // Cliente 2026-12-12: tipo de evidencia de roedor (NONE no se imprime)
    private static final Map<String, String> EVIDENCE = Map.of("NONE", "", "ALIVE", " · roedor capturado vivo",
            "DEAD", " · roedor capturado muerto", "TRACES", " · rastros o excremento", "GNAWED", " · cebo roído");

    private StationResult() {}

    /** data null y skippedReason null = la estacion quedo sin registro. */
    public static String describe(String type, Map<String, Object> data, String skippedReason) {
        if (skippedReason != null) return "No inspeccionada: " + skippedReason;
        if (data == null) return "Sin registro";
        String base = base(type, data);
        return bool(data, "structuralBreach") ? base + " · brecha estructural" : base; // RN-OPS-08
    }

    private static String base(String type, Map<String, Object> data) {
        return switch (type) {
            case "EC" -> (data.get("baitFinalG") instanceof Number f && data.get("baitInitialG") instanceof Number i
                        ? "Cebo " + grams(i) + " → " + grams(f) + " g (" + num(data, "baitConsumptionPct") + "%)"
                        : "Consumo de cebo " + num(data, "baitConsumptionPct") + "%")
                    + (data.get("evidence") instanceof String e && EVIDENCE.containsKey(e) ? EVIDENCE.get(e)
                        : bool(data, "rodentCaptured") ? " · roedor capturado" : "")
                    + (bool(data, "baitReplaced") ? " · cebo repuesto" : "")
                    + " · estación " + STATION_STATUS.getOrDefault(String.valueOf(data.get("stationStatus")), "sin dato");
            case "UV" -> captures(type, data) + " capturas · " + LAMP_STATUS.getOrDefault(String.valueOf(data.get("lampStatus")), "lámpara sin dato");
            case "TP" -> captures(type, data) + " capturas";
            default -> "Tipo de estacion desconocido";
        };
    }

    /** Insectos capturados (UV, TP). Los roedores se cuentan aparte. */
    public static int captures(String type, Map<String, Object> data) {
        if (data == null) return 0;
        List<String> keys = switch (type) {
            case "UV" -> UV_COUNTERS;
            case "TP" -> TP_COUNTERS;
            default -> List.of();
        };
        return keys.stream().mapToInt(k -> num(data, k)).sum();
    }

    public static boolean rodentCaptured(String type, Map<String, Object> data) {
        return "EC".equals(type) && data != null && bool(data, "rodentCaptured");
    }

    private static String grams(Number g) {
        double v = g.doubleValue();
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v).replace('.', ',');
    }

    private static int num(Map<String, Object> data, String key) {
        return data.get(key) instanceof Number n ? n.intValue() : 0;
    }

    private static boolean bool(Map<String, Object> data, String key) {
        return Boolean.TRUE.equals(data.get(key));
    }
}
