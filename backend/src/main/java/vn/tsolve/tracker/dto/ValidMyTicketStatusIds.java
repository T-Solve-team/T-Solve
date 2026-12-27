package vn.tsolve.tracker.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.regex.Pattern;

/** Invalid search parameters use MSG06, including too many ids (AC-024.21). */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidMyTicketStatusIds.Validator.class)
public @interface ValidMyTicketStatusIds {
    String message() default "Invalid status ids";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidMyTicketStatusIds, List<String>> {
        private static final Pattern ID = Pattern.compile("[0-9]{1,19}");

        @Override
        public boolean isValid(List<String> ids, ConstraintValidatorContext context) {
            return ids == null
                    || (!ids.isEmpty()
                            && ids.size() <= 200
                            && ids.stream()
                                    .allMatch(id -> id != null && ID.matcher(id).matches()));
        }
    }
}
