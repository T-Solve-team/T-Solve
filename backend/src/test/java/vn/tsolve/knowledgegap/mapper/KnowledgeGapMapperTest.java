package vn.tsolve.knowledgegap.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapExampleResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;

class KnowledgeGapMapperTest {

    private static final Instant AT = Instant.parse("2026-12-09T08:00:00Z");
    private static final UUID ID = UUID.fromString("16000000-0000-0000-0000-000000000001");

    private final KnowledgeGapMapper mapper = Mappers.getMapper(KnowledgeGapMapper.class);

    @Test
    void mapsEachArgumentOnItsOwnAndAnswersNullOnlyWhenEveryArgumentIsNull_AC_003_1_AC_003_5() {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", ID);
        ReflectionTestUtils.setField(topic, "title", "VPN timeout");
        ReflectionTestUtils.setField(topic, "status", GapStatus.OPEN);
        ReflectionTestUtils.setField(topic, "signalCount", 7);
        ReflectionTestUtils.setField(topic, "lastSignalAt", AT);
        ReflectionTestUtils.setField(topic, "dueDate", LocalDate.of(2026, 12, 12));
        ReflectionTestUtils.setField(topic, "createdAt", AT);
        ReflectionTestUtils.setField(topic, "closedAt", AT);
        ReflectionTestUtils.setField(topic, "reopenedAt", AT);
        GapDepartmentResponse department = new GapDepartmentResponse(ID, "IT");
        GapPersonResponse assignee = new GapPersonResponse(ID, "Alice");
        KnowledgeGapLinkResponse link = new KnowledgeGapLinkResponse(GapLinkType.SOLUTION, ID, "Fix");
        List<KnowledgeGapExampleResponse> examples =
                List.of(new KnowledgeGapExampleResponse("How?", GapSignalKind.CHATBOT_WEB, AT, null));

        assertThat(mapper.toResponse(null, null, null, 3, true)).isNull();
        assertThat(mapper.toResponse(topic, null, null, 3, true))
                .isEqualTo(new KnowledgeGapResponse(
                        ID,
                        "VPN timeout",
                        null,
                        GapStatus.OPEN,
                        true,
                        7,
                        3,
                        AT,
                        null,
                        LocalDate.of(2026, 12, 12),
                        true));
        assertThat(mapper.toResponse(null, department, null, 3, false))
                .isEqualTo(
                        new KnowledgeGapResponse(null, null, department, null, false, 0, 3, null, null, null, false));
        assertThat(mapper.toResponse(null, null, assignee, 0, false).assignee()).isEqualTo(assignee);

        assertThat(mapper.toDetailResponse(null, null, null, 3, true, null, null, null, null))
                .isNull();
        assertThat(mapper.toDetailResponse(topic, null, null, 3, true, null, null, null, null))
                .isEqualTo(new KnowledgeGapDetailResponse(
                        ID,
                        "VPN timeout",
                        null,
                        GapStatus.OPEN,
                        true,
                        7,
                        3,
                        AT,
                        null,
                        LocalDate.of(2026, 12, 12),
                        true,
                        AT,
                        List.of(),
                        AT,
                        null,
                        null,
                        AT,
                        null));
        assertThat(mapper.toDetailResponse(null, department, null, 0, false, null, null, null, null)
                        .department())
                .isEqualTo(department);
        assertThat(mapper.toDetailResponse(null, null, assignee, 0, false, null, null, null, null)
                        .assignee())
                .isEqualTo(assignee);
        assertThat(mapper.toDetailResponse(null, null, null, 0, false, examples, null, null, null)
                        .examples())
                .isEqualTo(examples);
        assertThat(mapper.toDetailResponse(null, null, null, 0, false, null, "Bob", null, null)
                        .closedBy())
                .isEqualTo("Bob");
        assertThat(mapper.toDetailResponse(null, null, null, 0, false, null, null, link, null)
                        .link())
                .isEqualTo(link);
        assertThat(mapper.toDetailResponse(null, null, null, 0, false, null, null, null, link)
                        .previousLink())
                .isEqualTo(link);

        KnowledgeGapSignal signal = BeanUtils.instantiateClass(KnowledgeGapSignal.class);
        ReflectionTestUtils.setField(signal, "kind", GapSignalKind.ISSUE);
        ReflectionTestUtils.setField(signal, "text", "VPN drops");
        ReflectionTestUtils.setField(signal, "occurredAt", AT);
        assertThat(mapper.toExampleResponse(null, null)).isNull();
        assertThat(mapper.toExampleResponse(signal, "SUP-1"))
                .isEqualTo(new KnowledgeGapExampleResponse("VPN drops", GapSignalKind.ISSUE, AT, "SUP-1"));
        assertThat(mapper.toExampleResponse(signal, null))
                .isEqualTo(new KnowledgeGapExampleResponse("VPN drops", GapSignalKind.ISSUE, AT, null));
        assertThat(mapper.toExampleResponse(null, "SUP-2"))
                .isEqualTo(new KnowledgeGapExampleResponse(null, null, null, "SUP-2"));
    }
}
