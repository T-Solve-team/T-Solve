package vn.tsolve.tracker.dto;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The closing transition of an Issue (TR12, AC-017.7): the id of the one step T-Solve may make by itself, or why there
 * is none. The customer's workflow decides, so T-Solve never guesses between two steps and never fills in a field.
 *
 * @param id the Jira transition id, {@code null} when {@code problem} is set
 */
public record DoneTransition(String id, Problem problem) {

    /** Which condition of TR12 failed; the name is the reason code on the timeline. */
    public enum Problem {
        NO_DONE_TRANSITION,
        SEVERAL_DONE_TRANSITIONS,
        DONE_NEEDS_FIELD,
        DONE_MEANS_CANCELLED
    }

    private static final String DONE_CATEGORY = "done";
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    // Matched on the lower-case name without accents: "Đã hủy" is read as "da huy".
    private static final Pattern CANCELLED =
            Pattern.compile("\\b(?:cancel\\w*|reject\\w*|declin\\w*|abandon\\w*|withdrawn|obsolete|invalid|duplicated?"
                    + "|won['’]?t (?:do|fix)|will not (?:do|fix)|not (?:doing|planned|a bug)"
                    + "|huy|tu choi|khong (?:lam|thuc hien|xu ly)|trung lap)\\b");

    public static DoneTransition of(String id) {
        return new DoneTransition(id, null);
    }

    public static DoneTransition none(Problem problem) {
        return new DoneTransition(null, problem);
    }

    /** Chooses among the steps Jira offers now. */
    public static DoneTransition choose(List<TrackerTransition> offered) {
        List<TrackerTransition> done = offered.stream()
                .filter(transition -> DONE_CATEGORY.equals(transition.statusCategory()))
                .toList();
        if (done.isEmpty()) {
            return none(Problem.NO_DONE_TRANSITION);
        }
        if (done.size() > 1) {
            return none(Problem.SEVERAL_DONE_TRANSITIONS);
        }
        TrackerTransition only = done.getFirst();
        if (meansCancelled(only.statusName())) {
            return none(Problem.DONE_MEANS_CANCELLED);
        }
        return only.blocked() ? none(Problem.DONE_NEEDS_FIELD) : of(only.id());
    }

    public boolean isPresent() {
        return id != null;
    }

    private static boolean meansCancelled(String statusName) {
        String plain = MARKS.matcher(Normalizer.normalize(statusName, Normalizer.Form.NFD))
                .replaceAll("")
                .toLowerCase(Locale.ROOT)
                .replace('đ', 'd');
        return CANCELLED.matcher(plain).find();
    }
}
