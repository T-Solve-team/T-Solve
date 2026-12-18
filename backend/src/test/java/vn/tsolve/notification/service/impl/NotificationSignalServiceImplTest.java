package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationSignalServiceImplTest {

    @Test
    void AC_007_6_batchesRecipientIdsBelowThePostgresPayloadLimit() {
        Set<UUID> recipients = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            recipients.add(UUID.randomUUID());
        }

        List<String> payloads = NotificationSignalServiceImpl.payloads(recipients);

        assertThat(payloads).hasSizeGreaterThan(1);
        var seen = new ArrayList<UUID>();
        for (String payload : payloads) {
            // PostgreSQL rejects a NOTIFY payload of 8000 bytes or more
            assertThat(payload.getBytes(StandardCharsets.UTF_8).length).isLessThan(8000);
            for (String id : payload.split(",")) {
                seen.add(UUID.fromString(id));
            }
        }
        assertThat(seen).containsExactlyInAnyOrderElementsOf(recipients);
    }

    @Test
    void AC_007_6_sendsNothingForAnEmptyRecipientSet() {
        assertThat(NotificationSignalServiceImpl.payloads(Set.of())).isEmpty();
    }
}
