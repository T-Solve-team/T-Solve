package vn.tsolve.console.dto;

import jakarta.validation.constraints.NotNull;

public record SignupRejectRequest(String reason, @NotNull Integer version) {}
