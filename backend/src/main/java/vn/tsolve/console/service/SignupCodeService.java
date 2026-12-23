package vn.tsolve.console.service;

import java.net.URI;
import vn.tsolve.console.dto.SignupAttemptState;
import vn.tsolve.console.dto.SignupCodeCheck;
import vn.tsolve.console.dto.SignupCodeSent;
import vn.tsolve.console.dto.SignupEmailCheck;
import vn.tsolve.console.dto.SignupVerified;

public interface SignupCodeService {
    SignupEmailCheck check(String email, String ip);

    SignupCodeSent request(String email, String ip);

    SignupVerified verify(SignupCodeCheck check);

    URI link(String token);

    SignupAttemptState poll(String attemptId);
}
