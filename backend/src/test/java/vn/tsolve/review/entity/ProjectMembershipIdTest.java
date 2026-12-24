package vn.tsolve.review.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProjectMembershipIdTest {

    @Test
    void equalsAndHashCodeCompareUserAndProjectIds() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        UUID projectA = UUID.randomUUID();
        UUID projectB = UUID.randomUUID();
        var id = new ProjectMembershipId(userA, projectA);
        var same = new ProjectMembershipId(userA, projectA);

        assertThat(id)
                .isEqualTo(same)
                .hasSameHashCodeAs(same)
                .isNotEqualTo(new ProjectMembershipId(userB, projectA))
                .isNotEqualTo(new ProjectMembershipId(userA, projectB))
                .isNotEqualTo("other");
    }
}
