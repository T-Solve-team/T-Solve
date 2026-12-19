package vn.tsolve.console.service.impl;

import vn.tsolve.platform.web.HostClassifier;
import vn.tsolve.worker.dto.OutboundEmail;

final class SignupCodeEmail {
    private SignupCodeEmail() {}

    static OutboundEmail create(String email, String code, String token, String template) {
        String base = HostClassifier.fromTemplate(template).baseDomain();
        return new OutboundEmail(
                email,
                code + " is your T-Solve verification code",
                "Your T-Solve verification code is " + code + ".\n\nVerify: https://" + base + "/api/v1/signups/links/"
                        + token,
                null);
    }
}
