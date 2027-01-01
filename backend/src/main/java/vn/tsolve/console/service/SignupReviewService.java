package vn.tsolve.console.service;

import java.util.UUID;
import org.springframework.data.domain.Page;
import vn.tsolve.console.dto.SignupApproved;
import vn.tsolve.console.dto.SignupProgress;
import vn.tsolve.console.dto.SignupRejected;
import vn.tsolve.console.dto.SignupReview;

public interface SignupReviewService {
    Page<SignupReview> list(String view, int page, int size);

    SignupProgress progress(UUID signupId);

    SignupApproved approve(UUID signupId, int version, String actor);

    SignupRejected reject(UUID signupId, int version, String reason, String actor);

    void reconcile(SignupReview claim);
}
