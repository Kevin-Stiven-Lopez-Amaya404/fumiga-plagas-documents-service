package co.fumigaplagas.documents.adapter.out.pdf;

import co.fumigaplagas.documents.application.port.out.Ports.PdfRenderer;
import co.fumigaplagas.documents.domain.model.Certificate;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.ProductLine;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.Signature;
import co.fumigaplagas.documents.domain.model.CertificateSnapshot.StationLine;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** PDF del certificado con QR (RN-DOC-05), dibujado desde el snapshot guardado, asi siempre sale igual. */
public class OpenPdfRenderer implements PdfRenderer {
    private static final Color GREEN = new Color(0, 110, 37);
    private static final Color GREY = new Color(62, 74, 60);
    private static final Color LIGHT = new Color(234, 243, 234);
    private static final Font H1 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, GREEN);
    private static final Font H2 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10.5f, GREEN);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.BLACK);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.BLACK);
    private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, GREY);
    private static final Font CELL = FontFactory.getFont(FontFactory.HELVETICA, 8, Color.BLACK);
    private static final Font CELL_HEAD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, Color.WHITE);
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CO"));

    @Override
    public byte[] render(Certificate c, String verificationUrl) {
        CertificateSnapshot s = c.snapshot();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 42, 42, 40, 40);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.addTitle("Certificado " + c.number());
            doc.addAuthor(s.company().companyName());
            doc.open();
            PdfContentByte canvas = writer.getDirectContent();

            // Encabezado: empresa a la izquierda, QR de verificacion a la derecha
            PdfPTable header = new PdfPTable(new float[] {4, 1.3f});
            header.setWidthPercentage(100);
            PdfPCell company = new PdfPCell();
            company.setBorder(Rectangle.NO_BORDER);
            company.addElement(new Paragraph(s.company().companyName(), H1));
            company.addElement(new Paragraph("NIT " + s.company().nit() + " · " + s.company().address() + ", " + s.company().city(), SMALL));
            if (s.company().phone() != null || s.company().email() != null) {
                company.addElement(new Paragraph(join(" · ", s.company().phone(), s.company().email()), SMALL));
            }
            if (s.company().sanitaryLicense() != null) company.addElement(new Paragraph(s.company().sanitaryLicense(), SMALL));
            header.addCell(company);
            PdfPCell qr = new PdfPCell(qr(canvas, verificationUrl, 78));
            qr.setBorder(Rectangle.NO_BORDER);
            qr.setHorizontalAlignment(Element.ALIGN_RIGHT);
            header.addCell(qr);
            doc.add(header);
            Paragraph verify = new Paragraph("Verifique este certificado escaneando el QR o en " + verificationUrl, SMALL);
            verify.setAlignment(Element.ALIGN_RIGHT);
            doc.add(verify);

            Paragraph title = new Paragraph("CERTIFICADO DE CONTROL INTEGRADO DE PLAGAS", H1);
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingBefore(14);
            doc.add(title);
            Paragraph number = new Paragraph("N.º " + c.number() + (c.status() == Certificate.Status.REVOKED ? "  ·  ANULADO" : ""), BOLD);
            number.setAlignment(Element.ALIGN_CENTER);
            number.setSpacingAfter(12);
            doc.add(number);

            Paragraph body = new Paragraph();
            body.setLeading(14);
            body.add(new Chunk(s.company().companyName() + " certifica que el " + LONG_DATE.format(s.service().date())
                    + " realizó el servicio de ", BODY));
            body.add(new Chunk(s.service().serviceType(), BOLD));
            body.add(new Chunk(" en las instalaciones de ", BODY));
            body.add(new Chunk(s.customer().name() + ", NIT " + s.customer().nit(), BOLD));
            body.add(new Chunk(", sede " + s.site().name() + " (" + s.site().address() + "), según la orden de servicio "
                    + s.service().orderCode() + ".", BODY));
            body.setAlignment(Element.ALIGN_JUSTIFIED);
            doc.add(body);

            PdfPTable summary = new PdfPTable(4);
            summary.setWidthPercentage(100);
            summary.setSpacingBefore(12);
            summaryCell(summary, "Estaciones", s.summary().inspected() + " de " + s.summary().stations() + " inspeccionadas");
            summaryCell(summary, "Capturas de insectos", String.valueOf(s.summary().captures()));
            summaryCell(summary, "Roedores capturados", String.valueOf(s.summary().rodentsCaptured()));
            summaryCell(summary, "Vigente hasta", LONG_DATE.format(c.validUntil()));
            doc.add(summary);

            Paragraph tech = new Paragraph("Técnico: " + nz(s.service().technicianName()) + (s.service().technicianCode() == null ? "" : " (" + s.service().technicianCode() + ")")
                    + (s.service().technicianLicense() == null ? "" : " · CAP " + s.service().technicianLicense())
                    + " · Franja " + s.service().slot(), SMALL);
            tech.setSpacingBefore(6);
            doc.add(tech);

            // Firmas: tecnico y cliente (tomadas en el telefono) + responsable tecnico de la empresa
            PdfPTable signs = new PdfPTable(3);
            signs.setWidthPercentage(100);
            signs.setSpacingBefore(18);
            for (Signature sig : s.signatures()) signs.addCell(signatureCell(canvas, sig.svgPath(), sig.name(), sig.role()));
            for (int i = s.signatures().size(); i < 2; i++) signs.addCell(signatureCell(canvas, null, "—", "Sin firma"));
            signs.addCell(signatureCell(canvas, null, s.company().technicalLeadName(), "Responsable técnico · " + s.company().technicalLeadLicense()));
            doc.add(signs);

            // Anexo: resultado por estacion y productos aplicados (RN-OPS-05, RN-OPS-07)
            doc.add(section("Resultado por estación"));
            PdfPTable st = table(new float[] {1, 1, 2, 5}, "Código", "Tipo", "Zona", "Resultado");
            for (StationLine l : s.stations()) row(st, l.code(), l.type(), nz(l.zone()), l.result());
            doc.add(st);

            doc.add(section("Productos aplicados"));
            if (s.products().isEmpty()) {
                doc.add(new Paragraph("No se aplicaron productos en este servicio.", BODY));
            } else {
                PdfPTable pr = table(new float[] {4, 2.4f, 1.6f, 1.4f, 2.6f}, "Producto", "Registro", "Lote", "Cantidad", "Área");
                for (ProductLine p : s.products()) row(pr, p.name(), p.registryNumber(), p.lotNumber(), p.quantity() + " " + p.unit(), nz(p.area()));
                doc.add(pr);
            }

            Paragraph foot = new Paragraph("Emitido el " + DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(java.time.ZoneId.of("America/Bogota")).format(c.issuedAt())
                    + ". Este certificado es válido únicamente si su verificación en línea indica VIGENTE.", SMALL);
            foot.setSpacingBefore(14);
            doc.add(foot);
            doc.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("No se pudo generar el PDF del certificado " + c.number(), e);
        }
        return out.toByteArray();
    }

    private static Image qr(PdfContentByte canvas, String text, float size) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.MARGIN, 1));
            PdfTemplate t = canvas.createTemplate(size, size);
            float cell = size / m.getWidth();
            t.setColorFill(Color.BLACK);
            for (int y = 0; y < m.getHeight(); y++) {
                for (int x = 0; x < m.getWidth(); x++) {
                    if (m.get(x, y)) t.rectangle(x * cell, size - (y + 1) * cell, cell, cell);
                }
            }
            t.fill();
            return Image.getInstance(t);
        } catch (WriterException | DocumentException e) {
            throw new IllegalStateException("No se pudo dibujar el QR", e);
        }
    }

    private static final Pattern POINT = Pattern.compile("([ML])\\s*(-?\\d+(?:\\.\\d+)?)\\s+(-?\\d+(?:\\.\\d+)?)");

    /** Dibuja el trazo SVG de la firma ("M x y L x y ...") escalado a la caja, sin deformarlo. */
    private static PdfPCell signatureCell(PdfContentByte canvas, String svgPath, String name, String role) {
        float w = 150, h = 48;
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPaddingRight(10);
        try {
            PdfTemplate t = canvas.createTemplate(w, h);
            List<float[]> pts = new ArrayList<>();
            List<Boolean> moves = new ArrayList<>();
            Matcher m = POINT.matcher(svgPath == null ? "" : svgPath);
            while (m.find()) {
                pts.add(new float[] {Float.parseFloat(m.group(2)), Float.parseFloat(m.group(3))});
                moves.add(m.group(1).equals("M"));
            }
            if (!pts.isEmpty()) {
                float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                for (float[] p : pts) { minX = Math.min(minX, p[0]); minY = Math.min(minY, p[1]); maxX = Math.max(maxX, p[0]); maxY = Math.max(maxY, p[1]); }
                float scale = Math.min((w - 4) / Math.max(1, maxX - minX), (h - 4) / Math.max(1, maxY - minY));
                t.setLineWidth(1.1f);
                t.setLineCap(PdfContentByte.LINE_CAP_ROUND);
                for (int i = 0; i < pts.size(); i++) {
                    float x = 2 + (pts.get(i)[0] - minX) * scale;
                    float y = h - 2 - (pts.get(i)[1] - minY) * scale; // en SVG la y crece hacia abajo
                    if (moves.get(i)) t.moveTo(x, y); else t.lineTo(x, y);
                }
                t.stroke();
            }
            t.setColorStroke(GREY);
            t.setLineWidth(0.5f);
            t.moveTo(0, 0.5f);
            t.lineTo(w, 0.5f);
            t.stroke();
            cell.addElement(Image.getInstance(t));
        } catch (DocumentException e) {
            throw new IllegalStateException("No se pudo dibujar la firma", e);
        }
        cell.addElement(new Paragraph(nz(name), BOLD));
        cell.addElement(new Paragraph(role, SMALL));
        return cell;
    }

    private static void summaryCell(PdfPTable t, String label, String value) {
        PdfPCell c = new PdfPCell();
        c.setBackgroundColor(LIGHT);
        c.setBorderColor(Color.WHITE);
        c.setPadding(6);
        c.addElement(new Paragraph(label, SMALL));
        c.addElement(new Paragraph(value, BOLD));
        t.addCell(c);
    }

    private static Paragraph section(String text) {
        Paragraph p = new Paragraph(text, H2);
        p.setSpacingBefore(14);
        p.setSpacingAfter(5);
        return p;
    }

    private static PdfPTable table(float[] widths, String... heads) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String h : heads) {
            PdfPCell c = new PdfPCell(new Phrase(h, CELL_HEAD));
            c.setBackgroundColor(GREEN);
            c.setPadding(4);
            c.setBorderColor(Color.WHITE);
            t.addCell(c);
        }
        return t;
    }

    private static void row(PdfPTable t, String... values) {
        for (String v : values) {
            PdfPCell c = new PdfPCell(new Phrase(v, CELL));
            c.setPadding(3.5f);
            c.setBorderColor(new Color(210, 220, 210));
            t.addCell(c);
        }
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "—" : s;
    }

    private static String join(String sep, String... parts) {
        return String.join(sep, java.util.Arrays.stream(parts).filter(p -> p != null && !p.isBlank()).toList());
    }
}
