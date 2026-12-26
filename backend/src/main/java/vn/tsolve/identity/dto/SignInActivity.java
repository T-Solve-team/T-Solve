package vn.tsolve.identity.dto;

import java.time.Instant;
import java.util.Optional;

/** Latest sign-in of a Workspace and the number of Accounts that signed in since a given time. */
public record SignInActivity(Optional<Instant> lastSignInAt, long signedInSince) {}
