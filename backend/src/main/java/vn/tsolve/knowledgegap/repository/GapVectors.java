package vn.tsolve.knowledgegap.repository;

import java.util.StringJoiner;

/** Formats and validates 1024-dimension vectors for pgvector SQL without importing another module's internals. */
public final class GapVectors {

    public static final int DIMENSIONS = 1024;

    private GapVectors() {}

    public static boolean isValid(float[] vector) {
        if (vector == null || vector.length != DIMENSIONS) {
            return false;
        }
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    public static String literal(float[] vector) {
        if (vector == null || vector.length != DIMENSIONS) {
            throw new IllegalArgumentException("Vector must have " + DIMENSIONS + " dimensions");
        }
        StringJoiner literal = new StringJoiner(",", "[", "]");
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("Vector components must be finite");
            }
            literal.add(Float.toString(value));
        }
        return literal.toString();
    }
}
