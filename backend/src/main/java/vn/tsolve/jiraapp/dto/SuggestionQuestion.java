package vn.tsolve.jiraapp.dto;

import java.util.List;
import vn.tsolve.tracker.dto.AnswerKind;

public record SuggestionQuestion(String code, List<AnswerKind> answers) {
    public static final SuggestionQuestion MSG81 =
            new SuggestionQuestion("MSG81", List.of(AnswerKind.SOLVED, AnswerKind.NOT_SOLVED));
}
