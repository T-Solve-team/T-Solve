package vn.tsolve.identity.service;

import java.util.Optional;
import vn.tsolve.identity.dto.JiraDirectoryCredential;

public interface JiraDirectoryCredentials {
    Optional<JiraDirectoryCredential> current();
}
