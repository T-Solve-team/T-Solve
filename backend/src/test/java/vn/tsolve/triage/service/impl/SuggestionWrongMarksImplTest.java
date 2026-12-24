package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.triage.repository.SuggestionWrongMarkRepository;

@ExtendWith(MockitoExtension.class)
class SuggestionWrongMarksImplTest {

    @Mock
    private SuggestionWrongMarkRepository marks;

    @InjectMocks
    private SuggestionWrongMarksImpl service;

    @Test
    void delegatesDistinctResolversToRepository_AC_008_3() {
        UUID ticketId = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
        UUID resolver = UUID.fromString("00000000-0000-4000-8000-000000000001");
        Instant since = Instant.parse("2026-12-01T00:00:00Z");
        given(marks.distinctResolvers(ticketId, since)).willReturn(Set.of(resolver));

        assertThat(service.distinctResolvers(ticketId, since)).containsExactly(resolver);
    }
}
