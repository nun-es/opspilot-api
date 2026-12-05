package com.opspilot.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddingVectorsTest {

    @Test
    void dimensionsMatchTheVector768DatabaseColumns() {
        assertEquals(768, EmbeddingVectors.DIMENSIONS);
    }

    @Test
    void convertsProviderValuesIntoAVectorOfTheSameValues() {
        List<Double> values = unitVector();
        values.set(5, 0.25);

        float[] vector = EmbeddingVectors.fromProviderValues(values);

        assertEquals(768, vector.length);
        assertEquals(1.0f, vector[0]);
        assertEquals(0.25f, vector[5]);
    }

    @Test
    void rejectsMissingProviderValues() {
        assertProviderFailure("Embedding must contain 768 dimensions", null);
    }

    @Test
    void rejectsProviderValuesWithTheWrongNumberOfDimensions() {
        assertProviderFailure("Embedding must contain 768 dimensions", List.of(1.0, 2.0));
        assertProviderFailure(
                "Embedding must contain 768 dimensions",
                new ArrayList<>(Collections.nCopies(769, 1.0))
        );
    }

    @Test
    void rejectsNullProviderValues() {
        List<Double> values = unitVector();
        values.set(10, null);

        assertProviderFailure("Embedding contains an invalid number", values);
    }

    @Test
    void rejectsNonFiniteProviderValues() {
        for (double invalid : new double[]{
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            List<Double> values = unitVector();
            values.set(3, invalid);

            assertProviderFailure("Embedding contains an invalid number", values);
        }
    }

    @Test
    void rejectsValuesThatOverflowAFloat() {
        List<Double> values = unitVector();
        values.set(3, Double.MAX_VALUE);

        assertProviderFailure("Embedding contains an invalid number", values);
    }

    @Test
    void rejectsAZeroVectorBecauseCosineSimilarityIsUndefined() {
        assertProviderFailure(
                "Embedding must not be zero",
                new ArrayList<>(Collections.nCopies(768, 0.0))
        );
    }

    @Test
    void requireValidAcceptsAWellFormedVector() {
        assertDoesNotThrow(() -> EmbeddingVectors.requireValid(unitFloats()));
    }

    @Test
    void requireValidReportsInvalidVectorsAsIllegalArgument() {
        float[] withNaN = unitFloats();
        withNaN[7] = Float.NaN;

        assertInvalid("Embedding must contain 768 dimensions", null);
        assertInvalid("Embedding must contain 768 dimensions", new float[10]);
        assertInvalid("Embedding contains an invalid number", withNaN);
        assertInvalid("Embedding must not be zero", new float[768]);
    }

    @Test
    void formatsTheVectorAsAPgVectorLiteral() {
        float[] vector = unitFloats();
        vector[1] = -0.5f;

        String literal = EmbeddingVectors.toPgVectorLiteral(vector);

        assertTrue(literal.startsWith("[1.0,-0.5,0.0,"));
        assertTrue(literal.endsWith(",0.0]"));
        assertEquals(768, literal.split(",").length);
    }

    @Test
    void literalOfProviderValuesRoundTripsToTheSameFloats() {
        float[] vector = EmbeddingVectors.fromProviderValues(unitVector());

        String literal = EmbeddingVectors.toPgVectorLiteral(vector);

        String[] parts = literal.substring(1, literal.length() - 1).split(",");
        float[] parsed = new float[parts.length];
        for (int index = 0; index < parts.length; index++) {
            parsed[index] = Float.parseFloat(parts[index]);
        }
        assertArrayEquals(vector, parsed);
    }

    private void assertProviderFailure(String expectedMessage, List<Double> values) {
        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> EmbeddingVectors.fromProviderValues(values)
        );
        assertEquals(expectedMessage, failure.getMessage());
    }

    private void assertInvalid(String expectedMessage, float[] vector) {
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> EmbeddingVectors.requireValid(vector)
        );
        assertEquals(expectedMessage, failure.getMessage());
    }

    private List<Double> unitVector() {
        List<Double> values = new ArrayList<>(Collections.nCopies(768, 0.0));
        values.set(0, 1.0);
        return values;
    }

    private float[] unitFloats() {
        float[] vector = new float[768];
        vector[0] = 1.0f;
        return vector;
    }
}
