package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.GapSignalService;
import vn.tsolve.triage.event.TriageKnowledgeGapEvent;

class GapListenersTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-09T11:30:00Z");

    private final GapSignalService signalService = mock(GapSignalService.class);
    private final ChatbotGapListener chatbotListener = new ChatbotGapListener(signalService);
    private final TriageGapListener triageListener = new TriageGapListener(signalService);

    @Test
    void mapsChatbotWebEventFieldsToGapSignalInput_AC_001_1() {
        UUID answerId = UUID.randomUUID();
        UUID firstDepartment = UUID.randomUUID();
        UUID secondDepartment = UUID.randomUUID();
        float[] vector = unitVector(0.25f);
        ChatbotKnowledgeGapEvent event = new ChatbotKnowledgeGapEvent(
                answerId,
                "How do I renew my VPN certificate?",
                vector,
                List.of(firstDepartment, secondDepartment),
                null,
                ChatbotKnowledgeGapEvent.Source.WEB,
                OCCURRED_AT);

        chatbotListener.on(event);

        ArgumentCaptor<GapSignalInput> captor = ArgumentCaptor.forClass(GapSignalInput.class);
        verify(signalService).record(captor.capture());
        verifyNoMoreInteractions(signalService);

        GapSignalInput input = captor.getValue();
        assertThat(input.kind()).isEqualTo(GapSignalKind.CHATBOT_WEB);
        assertThat(input.sourceRef()).isEqualTo(answerId.toString());
        assertThat(input.departmentIds()).containsExactly(firstDepartment, secondDepartment);
        assertThat(input.projectId()).isNull();
        assertThat(input.text()).isEqualTo("How do I renew my VPN certificate?");
        assertThat(input.vector()).isSameAs(vector);
        assertThat(input.occurredAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsChatbotJiraAppEventFieldsToGapSignalInput_AC_001_1() {
        UUID answerId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        float[] vector = unitVector(0.5f);
        ChatbotKnowledgeGapEvent event = new ChatbotKnowledgeGapEvent(
                answerId,
                "Cannot submit expense claim in Jira portal",
                vector,
                List.of(departmentId),
                projectId,
                ChatbotKnowledgeGapEvent.Source.JIRA_APP,
                OCCURRED_AT);

        chatbotListener.on(event);

        ArgumentCaptor<GapSignalInput> captor = ArgumentCaptor.forClass(GapSignalInput.class);
        verify(signalService).record(captor.capture());
        verifyNoMoreInteractions(signalService);

        GapSignalInput input = captor.getValue();
        assertThat(input.kind()).isEqualTo(GapSignalKind.CHATBOT_JIRA_APP);
        assertThat(input.sourceRef()).isEqualTo(answerId.toString());
        assertThat(input.departmentIds()).containsExactly(departmentId);
        assertThat(input.projectId()).isEqualTo(projectId);
        assertThat(input.text()).isEqualTo("Cannot submit expense claim in Jira portal");
        assertThat(input.vector()).isSameAs(vector);
        assertThat(input.occurredAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void mapsChatbotEventWithNullSourceOrAnswerIdWithoutThrowing_AC_001_1() {
        chatbotListener.on(null);
        verifyNoInteractions(signalService);

        float[] vector = unitVector(1f);
        ChatbotKnowledgeGapEvent incomplete =
                new ChatbotKnowledgeGapEvent(null, "Missing source and id", vector, List.of(), null, null, OCCURRED_AT);

        chatbotListener.on(incomplete);

        ArgumentCaptor<GapSignalInput> captor = ArgumentCaptor.forClass(GapSignalInput.class);
        verify(signalService).record(captor.capture());
        verifyNoMoreInteractions(signalService);
        assertThat(captor.getValue().kind()).isNull();
        assertThat(captor.getValue().sourceRef()).isNull();
        assertThat(captor.getValue().text()).isEqualTo("Missing source and id");
    }

    @Test
    void mapsTriageEventFieldsToGapSignalInput_AC_001_2() {
        triageListener.on(null);
        verifyNoInteractions(signalService);

        UUID projectId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        float[] vector = unitVector(0.75f);
        TriageKnowledgeGapEvent event = new TriageKnowledgeGapEvent(
                "SUP-42",
                projectId,
                List.of(departmentId),
                "SSO redirect loop after password change",
                vector,
                OCCURRED_AT);

        triageListener.on(event);

        ArgumentCaptor<GapSignalInput> captor = ArgumentCaptor.forClass(GapSignalInput.class);
        verify(signalService).record(captor.capture());
        verifyNoMoreInteractions(signalService);

        GapSignalInput input = captor.getValue();
        assertThat(input.kind()).isEqualTo(GapSignalKind.ISSUE);
        assertThat(input.sourceRef()).isEqualTo("SUP-42");
        assertThat(input.departmentIds()).containsExactly(departmentId);
        assertThat(input.projectId()).isEqualTo(projectId);
        assertThat(input.text()).isEqualTo("SSO redirect loop after password change");
        assertThat(input.vector()).isSameAs(vector);
        assertThat(input.occurredAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    void declaresAfterCommitPhaseOnBothListeners_AC_001_8() throws NoSuchMethodException {
        TransactionalEventListener chatbotAnnotation = ChatbotGapListener.class
                .getDeclaredMethod("on", ChatbotKnowledgeGapEvent.class)
                .getAnnotation(TransactionalEventListener.class);
        TransactionalEventListener triageAnnotation = TriageGapListener.class
                .getDeclaredMethod("on", TriageKnowledgeGapEvent.class)
                .getAnnotation(TransactionalEventListener.class);

        assertThat(chatbotAnnotation).isNotNull();
        assertThat(chatbotAnnotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(triageAnnotation).isNotNull();
        assertThat(triageAnnotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
    }

    @Test
    void omitsTextAndVectorFromEventToStringWithNoAskerField_AC_001_9() {
        List<String> forbiddenTerms = List.of("user", "asker", "reporter", "author", "email", "account", "name");
        for (RecordComponent component : ChatbotKnowledgeGapEvent.class.getRecordComponents()) {
            String lower = component.getName().toLowerCase();
            for (String term : forbiddenTerms) {
                assertThat(lower)
                        .as("ChatbotKnowledgeGapEvent.%s", component.getName())
                        .doesNotContain(term);
            }
        }
        for (RecordComponent component : TriageKnowledgeGapEvent.class.getRecordComponents()) {
            String lower = component.getName().toLowerCase();
            for (String term : forbiddenTerms) {
                assertThat(lower)
                        .as("TriageKnowledgeGapEvent.%s", component.getName())
                        .doesNotContain(term);
            }
        }

        String secretQuestion = "Private payroll question 552001";
        String secretSummary = "Private incident summary 552002";
        float[] vector = unitVector(0.12345f);
        ChatbotKnowledgeGapEvent chatbotEvent = new ChatbotKnowledgeGapEvent(
                UUID.randomUUID(),
                secretQuestion,
                vector,
                List.of(),
                null,
                ChatbotKnowledgeGapEvent.Source.WEB,
                OCCURRED_AT);
        TriageKnowledgeGapEvent triageEvent = new TriageKnowledgeGapEvent(
                "SUP-552", UUID.randomUUID(), List.of(), secretSummary, vector, OCCURRED_AT);

        assertThat(chatbotEvent.toString()).doesNotContain(secretQuestion).doesNotContain("0.12345");
        assertThat(triageEvent.toString()).doesNotContain(secretSummary).doesNotContain("0.12345");
    }

    private static float[] unitVector(float firstValue) {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = firstValue;
        return vector;
    }
}
