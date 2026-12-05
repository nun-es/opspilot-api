package com.opspilot.util;

import java.util.List;
import java.util.StringJoiner;

/**
 * Single place that defines what a valid embedding is and how it is converted
 * for pgvector.
 *
 * <p>The dimension must match the {@code vector(768)} columns created by the
 * migrations V22 and V28. Changing it requires a new migration and a new
 * embedding model.
 */
public final class EmbeddingVectors {

    public static final int DIMENSIONS = 768;

    private static final String INVALID_DIMENSIONS =
            "Embedding must contain " + DIMENSIONS + " dimensions";
    private static final String INVALID_NUMBER =
            "Embedding contains an invalid number";
    private static final String ZERO_VECTOR =
            "Embedding must not be zero";

    private EmbeddingVectors() {
    }

    /**
     * Converts the values returned by an embedding provider into a validated
     * vector. A bad response is a provider failure, so it is reported with
     * {@link IllegalStateException}.
     */
    public static float[] fromProviderValues(List<Double> values) {
        if (values == null || values.size() != DIMENSIONS) {
            throw new IllegalStateException(INVALID_DIMENSIONS);
        }

        float[] vector = new float[DIMENSIONS];
        for (int index = 0; index < DIMENSIONS; index++) {
            Double value = values.get(index);
            if (value == null) {
                throw new IllegalStateException(INVALID_NUMBER);
            }
            vector[index] = value.floatValue();
        }

        String problem = validationProblem(vector);
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        return vector;
    }

    /**
     * Checks a vector that is already in memory. Receiving an invalid one is a
     * programming error, so it is reported with {@link IllegalArgumentException}.
     */
    public static void requireValid(float[] vector) {
        String problem = validationProblem(vector);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
    }

    /** Formats a vector as the literal accepted by {@code CAST(? AS vector)}. */
    public static String toPgVectorLiteral(float[] vector) {
        StringJoiner literal = new StringJoiner(",", "[", "]");
        for (float component : vector) {
            literal.add(Float.toString(component));
        }
        return literal.toString();
    }

    private static String validationProblem(float[] vector) {
        if (vector == null || vector.length != DIMENSIONS) {
            return INVALID_DIMENSIONS;
        }

        boolean hasNonZeroComponent = false;
        for (float component : vector) {
            if (!Float.isFinite(component)) {
                return INVALID_NUMBER;
            }
            hasNonZeroComponent |= component != 0.0f;
        }
        return hasNonZeroComponent ? null : ZERO_VECTOR;
    }
}
