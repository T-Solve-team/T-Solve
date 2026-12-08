package vn.tsolve.identity.dto;

import java.util.UUID;

public record DirectoryAccount(UUID id, String email, String fullName, boolean active) {}
