package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.ProblemDetails.FieldError;

/**
 * Minimal branch set of {@link WorkingHoursRule}. The absent and the valid object are covered by the Setup tests of
 * WorkspaceServiceImplTest; each row here breaks several fields at once, since every failing field is reported.
 */
class WorkingHoursRuleTest {
    private final ObjectMapper json = new ObjectMapper();

    private List<FieldError> errors(String workingHours) throws Exception {
        ObjectNode request = json.createObjectNode();
        request.set("workingHours", json.readTree(workingHours));
        List<FieldError>[] caught = new List[1];
        assertThatThrownBy(() -> WorkingHoursRule.read(request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> caught[0] = e.getErrors());
        return caught[0];
    }

    private static List<FieldError> expected(String codes) {
        return Arrays.stream(codes.split(" "))
                .map(pair -> pair.split("="))
                .map(pair -> new FieldError("workingHours." + pair[0], pair[1], Map.of()))
                .toList();
    }

    @Test
    @DisplayName("AC-016.9 a null workingHours reads as empty, as an absent one")
    void nullIsEmpty_AC_016_9() {
        assertThat(WorkingHoursRule.read(json.createObjectNode().putNull("workingHours")))
                .isEmpty();
    }

    @Test
    @DisplayName("AC-016.7 a workingHours that is not an object is MSG03 as a malformed body (WH-E5)")
    void refusesNonObject_AC_016_7() {
        ObjectNode request = json.createObjectNode().put("workingHours", "08:00-17:00");
        assertThatThrownBy(() -> WorkingHoursRule.read(request))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG03");
                    assertThat(e.getField()).isNull();
                });
    }

    @Test
    @DisplayName("AC-016.3 each missing or null field is MSG01 with its label, all four reported in order")
    void requiresEveryField_AC_016_3() throws Exception {
        assertThat(errors("{\"end\": null, \"timeZone\": null}"))
                .containsExactly(
                        new FieldError("workingHours.start", "MSG01", Map.of("field_name", "From")),
                        new FieldError("workingHours.end", "MSG01", Map.of("field_name", "To")),
                        new FieldError("workingHours.weekdays", "MSG01", Map.of("field_name", "Working days")),
                        new FieldError("workingHours.timeZone", "MSG01", Map.of("field_name", "Time zone")));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                // AC-016.4 not text; AC-016.6 not a list; AC-016.7 not text. A bad start skips the window check.
                "{\"start\": 900, \"end\": \"17:00\", \"weekdays\": \"MONDAY\", \"timeZone\": 7}"
                        + "|start=MSG_NEW_WS_1 weekdays=MSG_NEW_WS_3 timeZone=MSG_NEW_WS_4",
                // AC-016.4 off the 30-minute step; AC-016.6 empty; AC-016.7 a fixed offset. A bad end skips it too.
                "{\"start\": \"08:00\", \"end\": \"08:15\", \"weekdays\": [], \"timeZone\": \"+07:00\"}"
                        + "|end=MSG_NEW_WS_1 weekdays=MSG_NEW_WS_3 timeZone=MSG_NEW_WS_4",
                // AC-016.5 start = end; AC-016.6 a day that is not text.
                "{\"start\": \"17:00\", \"end\": \"17:00\", \"weekdays\": [1], \"timeZone\": \"UTC\"}"
                        + "|end=MSG_NEW_WS_2 weekdays=MSG_NEW_WS_3",
                // AC-016.6 an unknown day.
                "{\"start\": \"08:00\", \"end\": \"17:00\", \"weekdays\": [\"MON\"], \"timeZone\": \"UTC\"}"
                        + "|weekdays=MSG_NEW_WS_3",
                // AC-016.6 a day twice.
                "{\"start\": \"08:00\", \"end\": \"17:00\", \"weekdays\": [\"MONDAY\", \"MONDAY\"], \"timeZone\": \"UTC\"}"
                        + "|weekdays=MSG_NEW_WS_3"
            })
    @DisplayName("AC-016.4 AC-016.5 AC-016.6 AC-016.7 every invalid field is reported with its code")
    void refusesInvalidFields_AC_016_4(String workingHours, String codes) throws Exception {
        assertThat(errors(workingHours)).isEqualTo(expected(codes));
    }

    // --- Boundary values (WH-E1, WH-E4): no branch of their own, they guard the time pattern and the zone list ---

    private static ObjectNode boundary(String start, String end, String timeZone) {
        ObjectNode hours = new ObjectMapper()
                .createObjectNode()
                .put("start", start)
                .put("end", end)
                .put("timeZone", timeZone);
        hours.putArray("weekdays").add("MONDAY");
        return hours;
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({
        "start,24:00,MSG_NEW_WS_1",
        "start,8:00,MSG_NEW_WS_1",
        "start,23:59,MSG_NEW_WS_1",
        "start,08:00:00,MSG_NEW_WS_1",
        "timeZone,UTC+7,MSG_NEW_WS_4"
    })
    @DisplayName("AC-016.4 AC-016.7 values just outside the rules are refused (WH-E1, WH-E4)")
    void refusesBoundary_AC_016_4(String field, String value, String code) throws Exception {
        ObjectNode hours = boundary("08:00", "17:00", "UTC").put(field, value);
        assertThat(errors(hours.toString())).containsExactly(new FieldError("workingHours." + field, code, Map.of()));
    }

    @ParameterizedTest(name = "{0}-{1} {2}")
    @CsvSource({"00:00,23:30,UTC", "08:00,17:00,Etc/GMT-7"})
    @DisplayName("AC-016.4 AC-016.7 values just inside the rules are accepted (WH-E1, WH-E4)")
    void acceptsBoundary_AC_016_7(String start, String end, String timeZone) {
        ObjectNode request = json.createObjectNode();
        request.set("workingHours", boundary(start, end, timeZone));
        assertThat(WorkingHoursRule.read(request)).hasValueSatisfying(settings -> {
            assertThat(settings.start()).isEqualTo(LocalTime.parse(start));
            assertThat(settings.end()).isEqualTo(LocalTime.parse(end));
            assertThat(settings.timeZone()).isEqualTo(ZoneId.of(timeZone));
        });
    }
}
