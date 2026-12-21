package vn.tsolve.console.service;

import vn.tsolve.console.dto.SignupReceived;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.dto.SiteNameAnswer;

public interface SignupService {
    /** AC-002.5, AC-002.7 to AC-002.12; the email comes from the token, never from the body. */
    SignupReceived submit(String verificationToken, SignupSubmit body);

    /** AC-002.2 to AC-002.4; a missing or dead token is a 401 and the limit is not charged. */
    SiteNameAnswer checkSiteName(String verificationToken, String siteName);
}
