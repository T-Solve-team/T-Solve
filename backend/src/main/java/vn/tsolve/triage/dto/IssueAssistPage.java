package vn.tsolve.triage.dto;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel.PageMetadata;

public record IssueAssistPage(List<IssueAssistSummary> content, PageMetadata page) {

    public IssueAssistPage(Page<IssueAssistSummary> results) {
        this(
                results.getContent(),
                new PageMetadata(
                        results.getSize(), results.getNumber(), results.getTotalElements(), results.getTotalPages()));
    }
}
