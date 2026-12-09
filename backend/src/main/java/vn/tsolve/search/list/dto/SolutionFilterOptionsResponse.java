package vn.tsolve.search.list.dto;

import java.util.List;
import vn.tsolve.search.scope.dto.TicketDepartmentRef;
import vn.tsolve.search.scope.dto.TicketProjectRef;

public record SolutionFilterOptionsResponse(List<TicketProjectRef> projects, List<TicketDepartmentRef> departments) {}
