package vn.tsolve.review.service.impl;

import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.review.config.ReviewDeadlineNoticeDays;
import vn.tsolve.review.dto.DeadlineNearTicket;
import vn.tsolve.review.repository.ReviewExpiryRepository;
import vn.tsolve.review.service.ReviewDeadlineService;

@Service
public class ReviewDeadlineServiceImpl implements ReviewDeadlineService {
    private final ReviewExpiryRepository repository;
    private final ReviewDeadlineNoticeDays noticeDays;
    private final WorkingHours hours;

    public ReviewDeadlineServiceImpl(
            ReviewExpiryRepository repository, ReviewDeadlineNoticeDays noticeDays, WorkingHours hours) {
        this.repository = repository;
        this.noticeDays = noticeDays;
        this.hours = hours;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeadlineNearTicket> deadlineNear(LocalDate today) {
        return repository.deadlineNear(
                today,
                WorkingDays.plus(today, noticeDays.value(), hours.current().weekdays()));
    }
}
