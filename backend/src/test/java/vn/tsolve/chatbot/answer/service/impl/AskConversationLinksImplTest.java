package vn.tsolve.chatbot.answer.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.chatbot.answer.dto.WikiDocumentCitation;
import vn.tsolve.chatbot.answer.repository.AskConversationLinkRepository;
import vn.tsolve.chatbot.answer.repository.AskConversationLinkRepository.LogRow;

/** The links of Ask T-Solve conversations to issues (jira-app AC-010.21, AC-015.16). */
class AskConversationLinksImplTest {

    private static final UUID CONVERSATION = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID DOCUMENT = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final Instant AT = Instant.parse("2026-12-14T02:00:00Z");

    private final AskConversationLinkRepository repository = mock(AskConversationLinkRepository.class);
    private final AskConversationLinksImpl links = new AskConversationLinksImpl(repository, new ObjectMapper());

    @Test
    void readsTheLogWithTheSourcesThePageShowed_AC_015_16() {
        when(repository.hasAnswers(CONVERSATION, DOCUMENT)).thenReturn(true);
        when(repository.hasLog("SAM1-20")).thenReturn(true);
        when(repository.logOf("SAM1-20"))
                .thenReturn(List.of(new LogRow(
                        "VPN?",
                        AT,
                        "ANSWERED",
                        "Reset it [1]",
                        "[{\"type\":\"WIKI_DOCUMENT\",\"number\":1,\"wikiDocumentId\":\"" + DOCUMENT
                                + "\",\"title\":\"VPN\"}]")));

        links.link(CONVERSATION, "SAM1-20");

        verify(repository).link(CONVERSATION, "SAM1-20");
        assertThat(links.hasAnswers(CONVERSATION, DOCUMENT)).isTrue();
        assertThat(links.hasLog("SAM1-20")).isTrue();
        assertThat(links.logOf("SAM1-20"))
                .containsExactly(new AskLogEntry(
                        "VPN?", AT, "ANSWERED", "Reset it [1]", List.of(new WikiDocumentCitation(1, DOCUMENT, "VPN"))));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "not json")
    void showsAnAnswerWithoutSourcesWhenNoneAreStoredOrReadable_AC_015_16(String citations) {
        when(repository.logOf("SAM1-20")).thenReturn(List.of(new LogRow("Hi", AT, "GREETING", "", citations)));

        assertThat(links.logOf("SAM1-20"))
                .singleElement()
                .extracting(AskLogEntry::citations)
                .asList()
                .isEmpty();
    }
}
