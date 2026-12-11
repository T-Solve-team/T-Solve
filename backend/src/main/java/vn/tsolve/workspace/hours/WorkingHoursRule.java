package vn.tsolve.workspace.hours;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.common.workspace.WorkingHoursSettings;

/**
 * Reads the {@code workingHours} object of a Setup or update request (STORY-016). Absent or null → empty: Setup then
 * stores the default (AC-016.2) and the update keeps the stored hours (AC-016.9). Every failing field is reported, in
 * the order start, end, weekdays, time zone (AC-016.3 to AC-016.7).
 */
public final class WorkingHoursRule {

    static final String FIELD = "workingHours";
    private static final Pattern TIME = Pattern.compile("([01][0-9]|2[0-3]):(00|30)");

    private WorkingHoursRule() {}

    public static Optional<WorkingHoursSettings> read(JsonNode request) {
        JsonNode node = request.path(FIELD);
        if (node.isMissingNode() || node.isNull()) {
            return Optional.empty();
        }
        if (!node.isObject()) {
            // WH-E5: any other shape is a malformed body.
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG03", Map.of(), null);
        }
        List<ProblemDetails.FieldError> errors = new ArrayList<>();
        LocalTime start = time(node, "start", "From", errors);
        LocalTime end = time(node, "end", "To", errors);
        if (start != null && end != null && !start.isBefore(end)) {
            errors.add(error("end", "MSG_NEW_WS_2"));
        }
        EnumSet<DayOfWeek> weekdays = weekdays(node, errors);
        ZoneId timeZone = timeZone(node, errors);
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        return Optional.of(new WorkingHoursSettings(start, end, weekdays, timeZone));
    }

    private static LocalTime time(JsonNode node, String field, String label, List<ProblemDetails.FieldError> errors) {
        JsonNode value = node.path(field);
        if (absent(value)) {
            errors.add(missing(field, label));
            return null;
        }
        if (!value.isTextual() || !TIME.matcher(value.textValue()).matches()) {
            errors.add(error(field, "MSG_NEW_WS_1"));
            return null;
        }
        return LocalTime.parse(value.textValue());
    }

    private static EnumSet<DayOfWeek> weekdays(JsonNode node, List<ProblemDetails.FieldError> errors) {
        JsonNode value = node.path("weekdays");
        if (absent(value)) {
            errors.add(missing("weekdays", "Working days"));
            return null;
        }
        EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        boolean valid = value.isArray() && !value.isEmpty();
        if (valid) {
            for (JsonNode day : value) {
                DayOfWeek parsed = day(day);
                if (parsed == null || !days.add(parsed)) {
                    valid = false;
                    break;
                }
            }
        }
        if (!valid) {
            errors.add(error("weekdays", "MSG_NEW_WS_3"));
            return null;
        }
        return days;
    }

    private static DayOfWeek day(JsonNode day) {
        if (!day.isTextual()) {
            return null;
        }
        for (DayOfWeek candidate : DayOfWeek.values()) {
            if (candidate.name().equals(day.textValue())) {
                return candidate;
            }
        }
        return null;
    }

    private static ZoneId timeZone(JsonNode node, List<ProblemDetails.FieldError> errors) {
        JsonNode value = node.path("timeZone");
        if (absent(value)) {
            errors.add(missing("timeZone", "Time zone"));
            return null;
        }
        // WH12: only region ids; ZoneId.of would also take fixed offsets such as +07:00 or UTC+7.
        if (!value.isTextual() || !ZoneId.getAvailableZoneIds().contains(value.textValue())) {
            errors.add(error("timeZone", "MSG_NEW_WS_4"));
            return null;
        }
        return ZoneId.of(value.textValue());
    }

    private static boolean absent(JsonNode value) {
        return value.isMissingNode() || value.isNull();
    }

    private static ProblemDetails.FieldError missing(String field, String label) {
        return new ProblemDetails.FieldError(FIELD + "." + field, "MSG01", Map.of("field_name", label));
    }

    private static ProblemDetails.FieldError error(String field, String code) {
        return new ProblemDetails.FieldError(FIELD + "." + field, code, Map.of());
    }
}
