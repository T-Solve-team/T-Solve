package vn.tsolve.console.service;

import vn.tsolve.console.dto.SiteNameAnswer;

public interface SignupService {
    /** AC-002.2 to AC-002.4; a missing or dead token is a 401 and the limit is not charged. */
    SiteNameAnswer checkSiteName(String verificationToken, String siteName);
}
