package co.fumigaplagas.documents.domain;

/** Error de negocio del dominio documents. code = codigo estable para la API (docs/07-api). */
public class DocumentsException extends RuntimeException {
    public enum Kind { NOT_FOUND, CONFLICT, INVALID }

    private final Kind kind;
    private final String code;

    private DocumentsException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public static DocumentsException notFound(String code, String message) { return new DocumentsException(Kind.NOT_FOUND, code, message); }
    public static DocumentsException conflict(String code, String message) { return new DocumentsException(Kind.CONFLICT, code, message); }
    public static DocumentsException invalid(String code, String message) { return new DocumentsException(Kind.INVALID, code, message); }

    public Kind kind() { return kind; }
    public String code() { return code; }
}
