package vn.tsolve.knowledgegap.dto;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.knowledgegap.entity.GapStatus;

/** Validated query parameters for listing Knowledge gaps (AC-003.3, AC-003.4, AC-003.10). */
public record GapListQuery(
        StatusFilter status, boolean assignedToMe, UUID departmentId, boolean noDepartment, int page, int size) {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;
    public static final String NO_DEPARTMENT = "none";

    public enum StatusFilter {
        OPEN,
        CLOSED,
        ALL;

        public GapStatus toGapStatus() {
            return switch (this) {
                case OPEN -> GapStatus.OPEN;
                case CLOSED -> GapStatus.CLOSED;
                case ALL -> null;
            };
        }
    }

    public GapListQuery {
        Objects.requireNonNull(status, "status");
        if (departmentId != null && noDepartment) {
            throw invalidParameter();
        }
        if (page < 0 || size < 1) {
            throw invalidParameter();
        }
        size = Math.min(size, MAX_SIZE);
    }

    public static GapListQuery parse(
            String rawStatus, String rawAssignedToMe, String rawDepartmentId, Integer rawPage, Integer rawSize) {
        StatusFilter status = parseStatus(rawStatus);
        boolean assignedToMe = parseAssignedToMe(rawAssignedToMe);
        UUID departmentId = null;
        boolean noDepartment = false;
        if (rawDepartmentId != null) {
            if (NO_DEPARTMENT.equals(rawDepartmentId)) {
                noDepartment = true;
            } else {
                departmentId = parseUuid(rawDepartmentId);
            }
        }
        int page = rawPage == null ? DEFAULT_PAGE : rawPage;
        int size = rawSize == null ? DEFAULT_SIZE : rawSize;
        if (page < 0 || size < 1) {
            throw invalidParameter();
        }
        return new GapListQuery(status, assignedToMe, departmentId, noDepartment, page, Math.min(size, MAX_SIZE));
    }

    private static StatusFilter parseStatus(String value) {
        if (value == null) {
            return StatusFilter.OPEN;
        }
        return switch (value) {
            case "OPEN" -> StatusFilter.OPEN;
            case "CLOSED" -> StatusFilter.CLOSED;
            case "ALL" -> StatusFilter.ALL;
            default -> throw invalidParameter();
        };
    }

    private static boolean parseAssignedToMe(String value) {
        if (value == null || "false".equals(value)) {
            return false;
        }
        if ("true".equals(value)) {
            return true;
        }
        throw invalidParameter();
    }

    private static UUID parseUuid(String value) {
        try {
            UUID parsed = UUID.fromString(value);
            if (!parsed.toString().equalsIgnoreCase(value)) {
                throw invalidParameter();
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            throw invalidParameter();
        }
    }

    private static FieldMessageCodeException invalidParameter() {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), null);
    }
}
