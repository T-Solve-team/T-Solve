package vn.tsolve.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.util.List;
import vn.tsolve.common.workspace.WorkingHoursSettings;

/** AC-016.1: the Working hours as the API writes them; weekdays Monday first (AC-016.10). */
@Schema(
        name = "WorkingHours",
        requiredProperties = {"start", "end", "weekdays", "timeZone"})
public record WorkingHoursDto(
        @Schema(pattern = "^[0-9]{2}:[0-9]{2}$") String start,
        @Schema(pattern = "^[0-9]{2}:[0-9]{2}$") String end,
        List<DayOfWeek> weekdays,
        String timeZone) {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public static WorkingHoursDto of(WorkingHoursSettings settings) {
        return new WorkingHoursDto(
                TIME.format(settings.start()),
                TIME.format(settings.end()),
                // An EnumSet iterates in declaration order, MONDAY first.
                List.copyOf(settings.weekdays()),
                settings.timeZone().getId());
    }
}
