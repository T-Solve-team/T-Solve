package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.ProblemDetails.FieldError;
import vn.tsolve.common.workspace.WorkingHoursSettings;

class WorkingHoursRuleTest {
    private final ObjectMapper json = new ObjectMapper();

    private ObjectNode request() {
        ObjectNode request = json.createObjectNode().put("companyName", "Fake company");
        ObjectNode hours = request.putObject("workingHours")
                .put("start", "08:00")
                .put("end", "17:00")
                .put("timeZone", "Asia/Ho_Chi_Minh");
        hours.putArray("weekdays").add("MONDAY").add("FRIDAY");
        return request;
    }

    private static ObjectNode hours(ObjectNode request) {
        return (ObjectNode) request.get("workingHours");
    }

    private List<FieldError> errors(ObjectNode request) {
        List<FieldError>[] caught = new List[1];
        assertThatThrownBy(() -> WorkingHoursRule.read(request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> caught[0] = e.getErrors());
        return caught[0];
    }

    private void refused(ObjectNode request, String field, String code) {
        assertThat(errors(request)).containsExactly(new FieldError("workingHours." + field, code, Map.of()));
    }

    @Test
    @DisplayName("AC-016.2 AC-016.9 absent or null workingHours read as empty")
    void absentIsEmpty_AC_016_2() {
        assertThat(WorkingHoursRule.read(json.createObjectNode())).isEmpty();
        assertThat(WorkingHoursRule.read(json.createObjectNode().putNull("workingHours")))
                .isEmpty();
    }

    @Test
    @DisplayName("AC-016.1 AC-016.10 a valid object becomes the settings, weekdays in an EnumSet")
    void readsValidHours_AC_016_1() {
        assertThat(WorkingHoursRule.read(request()))
                .contains(new WorkingHoursSettings(
                        LocalTime.of(8, 0),
                        LocalTime.of(17, 0),
                        EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
                        ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    @ParameterizedTest
    @CsvSource({"start,From", "end,To", "weekdays,Working days", "timeZone,Time zone"})
    @DisplayName("AC-016.3 each missing or null sub-field is MSG01 on workingHours.<field>")
    void requiresEachField_AC_016_3(String field, String label) {
        ObjectNode request = request();
        hours(request).remove(field);
        assertThat(errors(request))
                .containsExactly(new FieldError("workingHours." + field, "MSG01", Map.of("field_name", label)));
        hours(request).putNull(field);
        assertThat(errors(request))
                .containsExactly(new FieldError("workingHours." + field, "MSG01", Map.of("field_name", label)));
    }

    @Test
    @DisplayName("AC-016.3 every failing field is reported, in the order start, end, weekdays, time zone")
    void reportsEveryField_AC_016_3() {
        ObjectNode request = json.createObjectNode();
        request.putObject("workingHours");
        assertThat(errors(request))
                .extracting(FieldError::field)
                .containsExactly(
                        "workingHours.start", "workingHours.end", "workingHours.weekdays", "workingHours.timeZone");
    }

    @ParameterizedTest
    @ValueSource(strings = {"08:15", "8:00", "24:00", "23:59", "08:00:00", "noon", " 08:00", ""})
    @DisplayName("AC-016.4 a start not on a 30-minute step written HH:mm is MSG_NEW_WS_1 (WH-E1)")
    void refusesStart_AC_016_4(String start) {
        ObjectNode request = request();
        hours(request).put("start", start);
        refused(request, "start", "MSG_NEW_WS_1");
    }

    @Test
    @DisplayName("AC-016.4 an end that is not text is MSG_NEW_WS_1; 00:00 and 23:30 are accepted")
    void refusesEnd_AC_016_4() {
        ObjectNode request = request();
        hours(request).put("end", 1700);
        refused(request, "end", "MSG_NEW_WS_1");
        hours(request).put("start", "00:00").put("end", "23:30");
        assertThat(WorkingHoursRule.read(request)).isPresent();
    }

    @ParameterizedTest
    @CsvSource({"17:00,17:00", "17:00,08:00"})
    @DisplayName("AC-016.5 a start not earlier than the end is MSG_NEW_WS_2 on workingHours.end (WH-E2)")
    void refusesWindow_AC_016_5(String start, String end) {
        ObjectNode request = request();
        hours(request).put("start", start).put("end", end);
        refused(request, "end", "MSG_NEW_WS_2");
    }

    @Test
    @DisplayName("AC-016.6 empty, unknown, duplicate or non-list weekdays are MSG_NEW_WS_3 (WH-E3)")
    void refusesWeekdays_AC_016_6() {
        ObjectNode request = request();
        hours(request).putArray("weekdays");
        refused(request, "weekdays", "MSG_NEW_WS_3");
        hours(request).putArray("weekdays").add("MON");
        refused(request, "weekdays", "MSG_NEW_WS_3");
        hours(request).putArray("weekdays").add("monday");
        refused(request, "weekdays", "MSG_NEW_WS_3");
        hours(request).putArray("weekdays").add("MONDAY").add("MONDAY");
        refused(request, "weekdays", "MSG_NEW_WS_3");
        ArrayNode numbers = hours(request).putArray("weekdays").add(1);
        assertThat(numbers).hasSize(1);
        refused(request, "weekdays", "MSG_NEW_WS_3");
        hours(request).put("weekdays", "MONDAY");
        refused(request, "weekdays", "MSG_NEW_WS_3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"+07:00", "UTC+7", "GMT+07:00", "Mars/Olympus", "asia/ho_chi_minh", ""})
    @DisplayName("AC-016.7 a fixed offset or unknown id is MSG_NEW_WS_4 (WH-E4)")
    void refusesTimeZone_AC_016_7(String zone) {
        ObjectNode request = request();
        hours(request).put("timeZone", zone);
        refused(request, "timeZone", "MSG_NEW_WS_4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Etc/GMT-7", "Asia/Tokyo", "Europe/Berlin"})
    @DisplayName("AC-016.7 region-based ids are accepted (WH-E4)")
    void acceptsTimeZone_AC_016_7(String zone) {
        ObjectNode request = request();
        hours(request).put("timeZone", zone);
        assertThat(WorkingHoursRule.read(request))
                .hasValueSatisfying(settings -> assertThat(settings.timeZone()).isEqualTo(ZoneId.of(zone)));
    }

    @Test
    @DisplayName("AC-016.7 a time zone that is not text is MSG_NEW_WS_4")
    void refusesNonTextTimeZone_AC_016_7() {
        ObjectNode request = request();
        hours(request).put("timeZone", 7);
        refused(request, "timeZone", "MSG_NEW_WS_4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"08:00-17:00\"", "[]", "42", "true"})
    @DisplayName("AC-016.7 a workingHours that is not an object is MSG03 as any malformed body (WH-E5)")
    void refusesNonObject_AC_016_7(String value) throws Exception {
        ObjectNode request = json.createObjectNode();
        request.set("workingHours", json.readTree(value));
        assertThatThrownBy(() -> WorkingHoursRule.read(request))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG03");
                    assertThat(e.getField()).isNull();
                });
    }
}
