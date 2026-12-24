package vn.tsolve.platform.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import vn.tsolve.platform.service.OperatorAuditTrail;

class OpsAuditRecorderBlankSiteTest {

    @Test
    void returnsTrueWithoutRecordingWhenSiteNameIsBlank_AC_013_30() {
        OperatorAuditTrail trail = mock(OperatorAuditTrail.class);

        boolean recorded = new OpsAuditRecorder(trail).record("hieu", "suspend", "   ", "DONE");

        assertThat(recorded).isTrue();
        verifyNoInteractions(trail);
    }
}
