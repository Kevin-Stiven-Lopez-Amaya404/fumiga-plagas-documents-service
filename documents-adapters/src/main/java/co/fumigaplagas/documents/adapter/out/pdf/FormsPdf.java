package co.fumigaplagas.documents.adapter.out.pdf;

import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.BOLD;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.CELL;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.GREEN;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.SMALL;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.nz;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.row;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.section;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.signatureCell;
import static co.fumigaplagas.documents.adapter.out.pdf.OpenPdfRenderer.table;

import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.ProductLine;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.Signature;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.StationLine;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Los tres formatos en papel del cliente (fotos del 2026-12-12), llenos desde el snapshot del certificado:
 * FMP-SST-F-037 orden de servicio, F-036 control de roedores (si hubo cebos) y F-034 insectos voladores (si hubo lamparas).
 */
final class FormsPdf {
    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, GREEN);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final byte[] LOGO = logoBytes();
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("America/Bogota"));
    /** Casillas "TIPO DE SERVICIO REQUERIDO" del formato FMP-SST-F-037. */
    static final List<String> SERVICE_TYPES = List.of("Control general", "Desinsectación", "Lavado y desinfección de tanques",
            "Desratización", "Poda y jardinería");
    private static final Map<String, String> INFESTATION = Map.of("HIGH", "ALTA", "MEDIUM", "MEDIA", "LOW", "BAJA", "NONE", "SIN EVIDENCIA");
    private static final List<String[]> UV_COLUMNS = List.of(new String[] {"flies", "Mosca"}, new String[] {"mosquitoes", "Zancudo"},
            new String[] {"midges", "Mosquito"}, new String[] {"moths", "Polilla"}, new String[] {"wasps", "Avispa"}, new String[] {"others", "Otros"});
    private static final String[][] RECOMMENDATIONS = {
        {"Antes de la fumigación", "Prepararse para estar por fuera del sitio durante 40 minutos. Tener limpio el sitio de control. "
                + "Despejar el área contaminada. Proteger o guardar los alimentos y los cepillos de dientes. Apagar los equipos eléctricos."},
        {"Durante la fumigación", "Prohibido el ingreso de personal no autorizado durante el procedimiento. Mantener a niños y animales "
                + "fuera del lugar. No ubicarse detrás de puertas, rejas y ventanas."},
        {"Después de la fumigación", "No abrir puertas y ventanas para que el producto actúe y sea efectivo. Realizar limpieza solo "
                + "barriendo; lavar los utensilios de cocina con abundante agua y jabón. Donde hay niños y mascotas, limpiar los lugares "
                + "y objetos que puedan tocar (por ejemplo, juguetes)."},
    };

    private FormsPdf() {}

    static byte[] render(Certificate c) {
        CertificateSnapshot s = c.snapshot();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 32, 32, 30, 30);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.addTitle("Formatos de la orden " + s.service().orderCode());
            doc.addAuthor(s.company().companyName());
            doc.open();
            PdfContentByte canvas = writer.getDirectContent();
            serviceOrder(doc, canvas, s);
            List<StationLine> ec = s.stations().stream().filter(l -> "EC".equals(l.type())).toList();
            if (!ec.isEmpty()) {
                doc.newPage();
                rodents(doc, canvas, s, ec);
            }
            List<StationLine> uv = s.stations().stream().filter(l -> "UV".equals(l.type())).toList();
            if (!uv.isEmpty()) {
                doc.newPage();
                flyingInsects(doc, canvas, s, uv);
            }
            doc.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("No se pudieron generar los formatos de " + s.service().orderCode(), e);
        }
        return out.toByteArray();
    }

    /** FMP-SST-F-037: orden de servicio manejo integrado de plagas. */
    private static void serviceOrder(Document doc, PdfContentByte canvas, CertificateSnapshot s) throws DocumentException {
        header(doc, s, "FORMATO ORDEN DE SERVICIO MANEJO INTEGRADO DE PLAGAS", "FMP-SST-F-037", "00", "18/03/2024");
        CertificateSnapshot.Visit v = visit(s);
        fields(doc, "Nombre del cliente", s.customer().name(), "NIT / CC", s.customer().nit(),
                "Sede", s.site().name(), "Dirección", s.site().address(),
                "Fecha", DAY.format(s.service().date()), "Ciudad", city(s),
                "Nombre del encargado", v.contactName(), "Teléfono contacto", v.contactPhone(),
                "Hora inicio", hour(v.startedAt()), "Hora final", hour(v.finalizedAt()));

        doc.add(section("Tipo de servicio requerido"));
        String types = nz(s.service().serviceType()).toLowerCase(Locale.ROOT);
        doc.add(new Paragraph(String.join("     ", SERVICE_TYPES.stream()
                .map(t -> box(types.contains(t.toLowerCase(Locale.ROOT))) + " " + t).toList()), CELL));

        doc.add(section("Productos aplicados"));
        if (s.products().isEmpty()) {
            doc.add(new Paragraph("No se aplicaron productos en este servicio.", CELL));
        } else {
            PdfPTable t = table(new float[] {2.2f, 2, 1.8f, 1.2f, 1.5f, 2, 1.2f, 2}, "Producto", "Ingrediente activo", "Organismo objetivo",
                    "Dosis", "Método", "Sitio de aplicación", "Control", "Registro sanitario");
            for (ProductLine p : s.products()) {
                row(t, p.name(), nz(p.activeIngredient()), nz(p.targetPest()), p.quantity() + " " + p.unit(), nz(p.method()), nz(p.area()),
                        p.controlType() == null ? "—" : "PHYSICAL".equals(p.controlType()) ? "Físico" : "Químico", p.registryNumber());
            }
            doc.add(t);
        }

        doc.add(section("Percepción de infestación (insectos, rastreros, roedores u otras especies)"));
        doc.add(new Paragraph(String.join("     ", List.of("HIGH", "MEDIUM", "LOW", "NONE").stream()
                .map(k -> box(k.equals(v.infestationLevel())) + " " + INFESTATION.get(k)).toList()), CELL));
        doc.add(section("Hallazgos / observaciones"));
        doc.add(new Paragraph(nz(v.findings()), CELL));

        doc.add(section("Recomendaciones"));
        PdfPTable rec = new PdfPTable(3);
        rec.setWidthPercentage(100);
        for (String[] r : RECOMMENDATIONS) {
            PdfPCell cell = new PdfPCell();
            cell.setPadding(4);
            cell.addElement(new Paragraph(r[0], BOLD));
            cell.addElement(new Paragraph(r[1], SMALL));
            rec.addCell(cell);
        }
        doc.add(rec);
        signatures(doc, canvas, s);
    }

    /** FMP-SST-F-036: captura de datos control integrado de roedores (peso del cebo por estacion). */
    private static void rodents(Document doc, PdfContentByte canvas, CertificateSnapshot s, List<StationLine> ec) throws DocumentException {
        header(doc, s, "FORMATO CAPTURA DE DATOS CONTROL INTEGRADO DE ROEDORES", "FMP-SST-F-036", "001", "15/05/2024");
        CertificateSnapshot.Visit v = visit(s);
        String rodenticide = ec.stream().map(l -> str(l, "rodenticide")).filter(Objects::nonNull).findFirst().orElse(null);
        String since = ec.stream().map(l -> str(l, "rodenticideSince")).filter(Objects::nonNull).sorted().findFirst().orElse(null);
        fields(doc, "Cliente", s.customer().name(), "NIT", s.customer().nit(),
                "Lugar", s.site().name(), "Ciudad", city(s),
                "Encargado", v.contactName(), "Teléfono", v.contactPhone(),
                "Fecha lectura", DAY.format(s.service().date()), "Lectura anterior", v.previousReading() == null ? "—" : DAY.format(v.previousReading()),
                "Hora inicio / final", hour(v.startedAt()) + " – " + hour(v.finalizedAt()), "Nombre rodenticida", rodenticide,
                "Fecha inicia uso", since, "", "");
        doc.add(section("Lectura por estación de cebado"));
        PdfPTable t = table(new float[] {1.2f, 2, 1.3f, 1.3f, 1.1f, 4.5f}, "Estación", "Zona", "Peso inicial (g)", "Peso final (g)",
                "Consumo", "Novedades (estado físico de la caja, presencia de heces o individuo)");
        for (StationLine l : ec) {
            Map<String, Object> d = l.data();
            row(t, l.code(), nz(l.zone()), grams(d, "baitInitialG"), grams(d, "baitFinalG"),
                    d == null || d.get("baitConsumptionPct") == null ? "—" : d.get("baitConsumptionPct") + "%",
                    d == null ? "No inspeccionada: " + nz(l.observation()) : novelties(l));
        }
        doc.add(t);
        signatures(doc, canvas, s);
    }

    /** FMP-SST-F-034: control integral de insectos voladores (capturas por especie en cada lampara). */
    private static void flyingInsects(Document doc, PdfContentByte canvas, CertificateSnapshot s, List<StationLine> uv) throws DocumentException {
        header(doc, s, "FORMATO CONTROL INTEGRAL DE INSECTOS VOLADORES", "FMP-SST-F-034", "00", "01/06/2024");
        CertificateSnapshot.Visit v = visit(s);
        boolean cleaned = uv.stream().anyMatch(l -> l.data() != null && Boolean.TRUE.equals(l.data().get("unitCleaned")));
        fields(doc, "Cliente", s.customer().name(), "NIT", s.customer().nit(),
                "Fecha", DAY.format(s.service().date()), "Hora", hour(v.startedAt()),
                "Área", s.site().name(), "Nombre sala de proceso", String.join(", ", uv.stream().map(StationLine::zone).filter(Objects::nonNull).distinct().toList()),
                "Limpieza de unidades", cleaned ? DAY.format(s.service().date()) : "No se limpiaron en esta visita", "", "");
        doc.add(section("Capturas por estación"));
        String[] heads = new String[3 + UV_COLUMNS.size()];
        heads[0] = "Estación";
        heads[1] = "Zona";
        heads[2] = "N.º capturas";
        for (int i = 0; i < UV_COLUMNS.size(); i++) heads[3 + i] = UV_COLUMNS.get(i)[1];
        float[] widths = new float[heads.length];
        java.util.Arrays.fill(widths, 1);
        widths[1] = 2;
        widths[2] = 1.7f; // "No inspeccionada" cabe sin partir la palabra
        PdfPTable t = table(widths, heads);
        for (StationLine l : uv) {
            String[] cells = new String[heads.length];
            cells[0] = l.code();
            cells[1] = nz(l.zone());
            int total = 0;
            for (int i = 0; i < UV_COLUMNS.size(); i++) {
                int n = l.data() != null && l.data().get(UV_COLUMNS.get(i)[0]) instanceof Number x ? x.intValue() : 0;
                total += n;
                cells[3 + i] = l.data() == null ? "—" : String.valueOf(n);
            }
            cells[2] = l.data() == null ? "No inspeccionada" : total + (l.data().get("catchRange") == null ? "" : " (" + l.data().get("catchRange") + ")");
            row(t, cells);
        }
        doc.add(t);
        doc.add(section("Hallazgos / observaciones generales"));
        doc.add(new Paragraph(nz(v.findings()), CELL));
        signatures(doc, canvas, s);
    }

    private static void header(Document doc, CertificateSnapshot s, String title, String code, String version, String date) throws DocumentException {
        PdfPTable h = new PdfPTable(new float[] {2.2f, 5, 2});
        h.setWidthPercentage(100);
        PdfPCell company = new PdfPCell();
        company.setPadding(4);
        if (LOGO != null) {
            try {
                Image logo = Image.getInstance(LOGO);
                logo.scaleToFit(64, 64);
                logo.setAlignment(Element.ALIGN_CENTER);
                company.addElement(logo);
            } catch (java.io.IOException e) {
                // sin logo el formato sigue siendo valido: solo queda el nombre
            }
        }
        Paragraph name0 = new Paragraph(s.company().companyName(), BOLD);
        name0.setAlignment(Element.ALIGN_CENTER);
        company.addElement(name0);
        h.addCell(company);
        PdfPCell name = new PdfPCell(new Phrase(title, TITLE));
        name.setHorizontalAlignment(Element.ALIGN_CENTER);
        name.setVerticalAlignment(Element.ALIGN_MIDDLE);
        name.setPadding(6);
        h.addCell(name);
        PdfPCell meta = new PdfPCell();
        meta.addElement(new Paragraph("CÓDIGO: " + code, SMALL));
        meta.addElement(new Paragraph("VERSIÓN: " + version, SMALL));
        meta.addElement(new Paragraph("FECHA: " + date, SMALL));
        meta.addElement(new Paragraph("Orden " + s.service().orderCode(), SMALL));
        h.addCell(meta);
        doc.add(h);
    }

    /** Pares etiqueta / valor en cuatro columnas, como el encabezado de los formatos. */
    private static void fields(Document doc, String... pairs) throws DocumentException {
        PdfPTable t = new PdfPTable(new float[] {1.6f, 3, 1.6f, 3});
        t.setWidthPercentage(100);
        t.setSpacingBefore(6);
        for (int i = 0; i < pairs.length; i += 2) {
            PdfPCell label = new PdfPCell(new Phrase(pairs[i].toUpperCase(Locale.ROOT), SMALL));
            label.setPadding(3);
            t.addCell(label);
            PdfPCell value = new PdfPCell(new Phrase(pairs[i].isEmpty() ? "" : nz(pairs[i + 1]), CELL));
            value.setPadding(3);
            t.addCell(value);
        }
        doc.add(t);
    }

    private static void signatures(Document doc, PdfContentByte canvas, CertificateSnapshot s) throws DocumentException {
        PdfPTable signs = new PdfPTable(2);
        signs.setWidthPercentage(100);
        signs.setSpacingBefore(16);
        for (String role : List.of("Cliente", "Técnico")) {
            Signature sig = s.signatures().stream().filter(x -> role.equals(x.role())).findFirst().orElse(null);
            String label = (role.equals("Cliente") ? "Cliente o encargado" : "Técnico encargado")
                    + (sig == null || sig.document() == null ? "" : " · CC " + sig.document());
            signs.addCell(sig == null ? signatureCell(canvas, null, "—", label) : signatureCell(canvas, sig.svgPath(), sig.name(), label));
        }
        doc.add(signs);
    }

    static String novelties(StationLine l) {
        Map<String, Object> d = l.data();
        String status = switch (String.valueOf(d.get("stationStatus"))) {
            case "LOOSE" -> "Caja suelta";
            case "DAMAGED" -> "Caja dañada";
            case "MISSING" -> "Caja faltante";
            case "REPLACED" -> "Caja reemplazada";
            default -> "Caja en buen estado";
        };
        String evidence = switch (String.valueOf(d.get("evidence"))) {
            case "ALIVE" -> "individuo vivo";
            case "DEAD" -> "individuo muerto";
            case "TRACES" -> "presencia de heces o rastros";
            case "GNAWED" -> "cebo roído";
            default -> Boolean.TRUE.equals(d.get("rodentCaptured")) ? "roedor capturado" : null;
        };
        return String.join(" · ", java.util.stream.Stream.of(status, evidence, Boolean.TRUE.equals(d.get("baitReplaced")) ? "cebo repuesto" : null,
                l.observation()).filter(Objects::nonNull).toList());
    }

    private static String grams(Map<String, Object> d, String key) {
        if (d == null || !(d.get(key) instanceof Number n)) return "—";
        double g = n.doubleValue();
        return g == Math.floor(g) ? String.valueOf((long) g) : String.valueOf(g).replace('.', ',');
    }

    private static String str(StationLine l, String key) {
        return l.data() != null && l.data().get(key) instanceof String v && !v.isBlank() ? v : null;
    }

    /** Certificados emitidos antes de 2026-12-13 no tienen visita: los campos salen vacios. */
    private static CertificateSnapshot.Visit visit(CertificateSnapshot s) {
        return s.visit() != null ? s.visit() : new CertificateSnapshot.Visit(null, null, null, null, null, null);
    }

    /** La ciudad de la sede; los certificados emitidos antes del 2026-12-14 no la tienen y usan la de la empresa. */
    private static String city(CertificateSnapshot s) {
        return s.site().city() != null ? s.site().city() : s.company().city();
    }

    private static byte[] logoBytes() {
        try (var in = FormsPdf.class.getResourceAsStream("/pdf/logo.png")) {
            return in == null ? null : in.readAllBytes();
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private static String hour(Instant t) {
        return t == null ? "—" : HOUR.format(t);
    }

    private static String box(boolean checked) {
        return checked ? "[X]" : "[  ]";
    }
}
