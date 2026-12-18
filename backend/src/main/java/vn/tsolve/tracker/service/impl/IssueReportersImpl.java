package vn.tsolve.tracker.service.impl;

import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueReporters;

@Service
public class IssueReportersImpl implements IssueReporters {

    private final SuggestionResultRepository repository;

    public IssueReportersImpl(SuggestionResultRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> issueKeysReportedBy(String email) {
        if (email == null || email.isBlank()) {
            return Set.of();
        }
        return Set.copyOf(repository.findIssueKeysByReporterEmail(email.strip()));
    }
}
