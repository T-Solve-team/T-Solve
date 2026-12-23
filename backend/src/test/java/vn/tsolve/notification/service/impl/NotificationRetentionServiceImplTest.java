package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.notification.repository.NotificationRepository;

class NotificationRetentionServiceImplTest {

    @Test
    void AC_006_1_delegatesDeleteCreatedBeforeToRepository() {
        var repository = mock(NotificationRepository.class);
        var service = new NotificationRetentionServiceImpl(repository);
        var cutoff = Instant.parse("2026-09-09T00:00:00Z");
        var owners = Set.of(UUID.randomUUID(), UUID.randomUUID());
        when(repository.deleteCreatedBefore(cutoff)).thenReturn(owners);

        assertThat(service.deleteCreatedBefore(cutoff)).isEqualTo(owners);
        verify(repository).deleteCreatedBefore(cutoff);
    }
}
