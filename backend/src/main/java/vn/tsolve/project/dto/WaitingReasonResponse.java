package vn.tsolve.project.dto;

import java.util.List;

/** HTTP representation of a Project's waiting reason (AC-015.6). */
public record WaitingReasonResponse(WaitingReasonCode code, List<Person> people) {
    public WaitingReasonResponse {
        people = people == null ? List.of() : List.copyOf(people);
    }

    public record Person(String fullName, String departmentName) {}

    public static WaitingReasonResponse from(WaitingReason reason) {
        if (reason == null) {
            return null;
        }
        return new WaitingReasonResponse(
                reason.code(),
                reason.people().stream()
                        .map(person -> new Person(person.fullName(), person.departmentName()))
                        .toList());
    }
}
