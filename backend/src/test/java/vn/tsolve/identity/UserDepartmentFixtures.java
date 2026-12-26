package vn.tsolve.identity;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Puts an Account into Departments directly, for fixtures of every module (KAN-676). */
public final class UserDepartmentFixtures {
    private UserDepartmentFixtures() {}

    /** Replaces the Departments of the Account by the named ones; none leaves it without a Department. */
    public static void set(JdbcTemplate db, UUID userId, UUID... departmentIds) {
        db.update("DELETE FROM user_department WHERE user_id = ?", userId);
        for (UUID departmentId : departmentIds) {
            db.update(
                    "INSERT INTO user_department(user_id, department_id)"
                            + " SELECT ?, department_id FROM department WHERE public_id = ?",
                    userId,
                    departmentId);
        }
    }

    /** The same by the internal keys of the Departments; a null key adds none. */
    public static void setByKey(JdbcTemplate db, UUID userId, Long... departmentKeys) {
        db.update("DELETE FROM user_department WHERE user_id = ?", userId);
        for (Long departmentKey : departmentKeys) {
            if (departmentKey != null) {
                db.update("INSERT INTO user_department(user_id, department_id) VALUES (?, ?)", userId, departmentKey);
            }
        }
    }
}
