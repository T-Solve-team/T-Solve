package vn.tsolve.triage.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.triage.dto.SuggestionAccuracy;
import vn.tsolve.triage.dto.SuggestionAccuracy.Point;
import vn.tsolve.triage.exception.ProjectNotManagedException;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.AnsweredSuggestion;
import vn.tsolve.triage.service.ManagedProjects;
import vn.tsolve.triage.service.SuggestionAccuracyService;

@Service
public class SuggestionAccuracyServiceImpl implements SuggestionAccuracyService {

    private static final int MIN_ANSWERED = 30;
    private static final BigDecimal FIRST_THRESHOLD = new BigDecimal("0.50");
    private static final BigDecimal LAST_THRESHOLD = new BigDecimal("0.95");
    private static final BigDecimal THRESHOLD_STEP = new BigDecimal("0.05");
    // ponytail: the tracker has no answer enum yet (ck_suggestion_answer: YES/NO); switch to it when tracker
    // STORY-010/017 adds one.
    private static final String SOLVED = "YES";

    private final SuggestionResultRecordRepository repository;
    private final ManagedProjects managedProjects;

    public SuggestionAccuracyServiceImpl(SuggestionResultRecordRepository repository, ManagedProjects managedProjects) {
        this.repository = repository;
        this.managedProjects = managedProjects;
    }

    @Override
    @Transactional(readOnly = true)
    public SuggestionAccuracy getSuggestionAccuracy(String user, UUID projectId) {
        boolean managesProject = managedProjects.of(user).stream()
                .anyMatch(project -> projectId.equals(UUID.fromString(project.publicId())));
        if (!managesProject) {
            throw new ProjectNotManagedException();
        }

        List<AnsweredSuggestion> rows =
                repository.findByProjectIdAndReporterAnswerIsNotNullAndConfidenceIsNotNull(projectId);
        if (rows.size() < MIN_ANSWERED) {
            return new SuggestionAccuracy(false, List.of());
        }

        // ponytail: count in Java over one Project's answered rows; move to SQL FILTER aggregates above 100,000 rows.
        List<Point> points = new ArrayList<>();
        for (BigDecimal threshold = FIRST_THRESHOLD;
                threshold.compareTo(LAST_THRESHOLD) <= 0;
                threshold = threshold.add(THRESHOLD_STEP)) {
            points.add(accuracyAt(rows, threshold));
        }
        return new SuggestionAccuracy(true, List.copyOf(points));
    }

    private static Point accuracyAt(List<AnsweredSuggestion> rows, BigDecimal threshold) {
        int answered = 0;
        int solved = 0;
        for (AnsweredSuggestion row : rows) {
            if (row.getConfidence().compareTo(threshold) >= 0) {
                answered++;
                if (SOLVED.equals(row.getReporterAnswer())) {
                    solved++;
                }
            }
        }
        BigDecimal solvedShare = answered == 0
                ? null
                : BigDecimal.valueOf(solved).divide(BigDecimal.valueOf(answered), 3, RoundingMode.HALF_UP);
        return new Point(threshold, answered, solvedShare);
    }
}
