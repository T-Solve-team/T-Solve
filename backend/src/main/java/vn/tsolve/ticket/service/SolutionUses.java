package vn.tsolve.ticket.service;

import java.util.Collection;
import java.util.Map;

public interface SolutionUses {

    Map<String, SolutionUse> forIssues(Collection<String> issueKeys);
}
