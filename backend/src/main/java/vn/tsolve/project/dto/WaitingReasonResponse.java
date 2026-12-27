package vn.tsolve.project.dto;

import java.util.List;
import java.util.stream.Collectors;
import vn.tsolve.common.session.dto.DepartmentRef;

/** HTTP representation of a Project's waiting reason (AC-015.6). */
public record WaitingReasonResponse(WaitingReasonCode code, List<Person> people) {
    public WaitingReasonResponse {
        people = people == null ? List.of() : List.copyOf(people);
    }

    /** {@code departmentName} names every Department of the person, separated by commas, or is null without one. */
    public record Person(String fullName, String departmentName) {
        static Person from(PersonDepartments person) {
            String names =
                    person.departments().stream().map(DepartmentRef::name).collect(Collectors.joining(", "));
            return new Person(person.fullName(), names.isEmpty() ? null : names);
        }
    }

    public static WaitingReasonResponse from(WaitingReason reason) {
        if (reason == null) {
            return null;
        }
        return new WaitingReasonResponse(
                reason.code(), reason.people().stream().map(Person::from).toList());
    }
}
