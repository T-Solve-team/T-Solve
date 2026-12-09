package vn.tsolve.knowledgegap.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class GapVectorsTest {

    @Test
    void AC_001_6_formatsValid1024DimensionVectorAsLiteral() {
        assertThat(GapVectors.DIMENSIONS).isEqualTo(1024);

        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1.25f;
        vector[1] = -2f;
        vector[GapVectors.DIMENSIONS - 1] = 0.5f;

        assertThat(GapVectors.isValid(vector)).isTrue();

        String literal = GapVectors.literal(vector);
        assertThat(literal).startsWith("[1.25,-2.0,0.0,").endsWith(",0.5]");
        String[] parts = literal.substring(1, literal.length() - 1).split(",");
        assertThat(parts).hasSize(1024);
    }

    @Test
    void AC_001_6_rejectsNullAndWrongDimensionVectors() {
        assertThat(GapVectors.isValid(null)).isFalse();
        assertThatThrownBy(() -> GapVectors.literal(null)).isInstanceOf(IllegalArgumentException.class);

        for (int length : new int[] {0, 3, 1023, 1025}) {
            float[] vector = new float[length];
            assertThat(GapVectors.isValid(vector)).as("length %d", length).isFalse();
            assertThatThrownBy(() -> GapVectors.literal(vector))
                    .as("length %d", length)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void AC_001_6_rejectsNonFiniteVectorComponents() {
        for (float invalid : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            float[] vector = new float[GapVectors.DIMENSIONS];
            vector[512] = invalid;
            assertThat(GapVectors.isValid(vector)).as("component %s", invalid).isFalse();
            assertThatThrownBy(() -> GapVectors.literal(vector))
                    .as("component %s", invalid)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
