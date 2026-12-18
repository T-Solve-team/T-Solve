package vn.tsolve.knowledgegap.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class GapVectorsTest {

    @Test
    void formatsValid1024DimensionVectorAsLiteral_AC_001_6() {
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

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidVectors")
    void rejectsNullWrongDimensionAndNonFiniteVectors_AC_001_6(String label, float[] vector) {
        assertThat(GapVectors.isValid(vector)).isFalse();
        assertThatThrownBy(() -> GapVectors.literal(vector)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Stream<Arguments> invalidVectors() {
        float[] nan = new float[GapVectors.DIMENSIONS];
        nan[512] = Float.NaN;
        float[] positiveInfinity = new float[GapVectors.DIMENSIONS];
        positiveInfinity[512] = Float.POSITIVE_INFINITY;
        float[] negativeInfinity = new float[GapVectors.DIMENSIONS];
        negativeInfinity[512] = Float.NEGATIVE_INFINITY;
        return Stream.of(
                Arguments.of("null", null),
                Arguments.of("length 0", new float[0]),
                Arguments.of("length 3", new float[3]),
                Arguments.of("length 1023", new float[1023]),
                Arguments.of("length 1025", new float[1025]),
                Arguments.of("NaN component", nan),
                Arguments.of("positive infinity component", positiveInfinity),
                Arguments.of("negative infinity component", negativeInfinity));
    }
}
