package vn.tsolve.project.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Full Issue Assist settings submitted on {@code PUT /api/v1/projects/{projectId}/settings} (STORY-018..021,
 * STORY-024).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProjectSettingsRequest(
        @JsonDeserialize(using = StrictBooleanDeserializer.class)
        Boolean assistEnabled,

        BigDecimal confidenceThreshold,
        AutoClose autoClose,
        UUID defaultResolverId,
        NeedsUpdate needsUpdate,
        BigDecimal reviewRange,
        List<String> issueTypeIds) {

    public record AutoClose(
            @JsonDeserialize(using = StrictBooleanDeserializer.class)
            Boolean enabled,

            BigDecimal reminderHours,
            BigDecimal closeHours) {}

    public record NeedsUpdate(
            BigDecimal helpfulRate, BigDecimal minRatings, BigDecimal wrongMarks, BigDecimal wrongDays) {}

    /** Refuses non-boolean JSON tokens such as strings or numbers so AC-018.5 answers 400 MSG06. */
    static final class StrictBooleanDeserializer extends JsonDeserializer<Boolean> {
        @Override
        public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() == JsonToken.VALUE_TRUE) {
                return Boolean.TRUE;
            }
            if (parser.currentToken() == JsonToken.VALUE_FALSE) {
                return Boolean.FALSE;
            }
            return (Boolean) context.handleUnexpectedToken(Boolean.class, parser);
        }
    }
}
