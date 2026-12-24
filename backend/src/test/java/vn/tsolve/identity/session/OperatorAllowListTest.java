package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OperatorAllowListTest {

    @Test
    void trimsIgnoresBlankEntriesAndRejectsNull() {
        OperatorAllowList list = new OperatorAllowList(" Ops@Example.Test , , second@example.test ");

        assertThat(list.contains("ops@example.test")).isTrue();
        assertThat(list.contains("  SECOND@EXAMPLE.TEST  ")).isTrue();
        assertThat(list.contains("other@example.test")).isFalse();
        assertThat(list.contains(null)).isFalse();
    }
}
