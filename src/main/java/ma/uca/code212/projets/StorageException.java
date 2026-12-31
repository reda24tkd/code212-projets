package ma.uca.code212.projets;

/** Panne du stockage, à distinguer d'un conflit avec une règle métier. */
public final class StorageException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
