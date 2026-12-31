package vn.tsolve.tracker.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.tracker.dto.DoneTransition.Problem;

class DoneTransitionTest {

    private static final TrackerTransition IN_PROGRESS =
            new TrackerTransition("11", "In Progress", "indeterminate", false);

    @Test
    void theOnlyStepToDoneIsTaken_AC_017_1() {
        assertThat(DoneTransition.choose(List.of(IN_PROGRESS, done("Done", false))))
                .isEqualTo(DoneTransition.of("31"));
    }

    @Test
    void noStepIsTakenWhenThereIsNoneOrMoreThanOne_AC_017_7_BUG_832() {
        assertThat(DoneTransition.choose(List.of(IN_PROGRESS)))
                .isEqualTo(DoneTransition.none(Problem.NO_DONE_TRANSITION));
        assertThat(DoneTransition.choose(List.of(done("Cancelled", false), done("Done", false))))
                .isEqualTo(DoneTransition.none(Problem.SEVERAL_DONE_TRANSITIONS));
    }

    @Test
    void aRequiredFieldIsLeftToAPerson_AC_017_7() {
        assertThat(DoneTransition.choose(List.of(done("Done", true))))
                .isEqualTo(DoneTransition.none(Problem.DONE_NEEDS_FIELD));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Cancelled",
                "CANCELED",
                "Rejected",
                "Declined",
                "Won't Do",
                "Won’t fix",
                "Duplicate",
                "Đã hủy",
                "Đã huỷ bỏ",
                "Từ chối",
                "Không thực hiện",
                "Trùng lặp"
            })
    void aStatusThatMeansCancelledIsNeverUsed_AC_017_7(String status) {
        assertThat(DoneTransition.choose(List.of(done(status, false))))
                .isEqualTo(DoneTransition.none(Problem.DONE_MEANS_CANCELLED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Done", "Closed", "Resolved", "Hoàn thành", "Đã xong", "Đã xử lý"})
    void anOrdinaryDoneStatusIsUsed_AC_017_7(String status) {
        assertThat(DoneTransition.choose(List.of(done(status, false))).isPresent())
                .isTrue();
    }

    private static TrackerTransition done(String status, boolean blocked) {
        return new TrackerTransition("31", status, "done", blocked);
    }
}
