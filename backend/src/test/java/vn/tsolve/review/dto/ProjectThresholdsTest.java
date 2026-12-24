package vn.tsolve.review.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProjectThresholdsTest {

    @Test
    void replacesNullOptionalsWithEmpty() {
        assertThat(new ProjectThresholds(null, null, null, null)).isEqualTo(ProjectThresholds.EMPTY);
    }
}
