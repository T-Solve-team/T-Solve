package vn.tsolve.console.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record WorkspaceActionRequest(
        @NotBlank @Pattern(regexp = "LOAD|SECURITY|COMPANY_REQUEST|TERMS|OTHER")
        String reasonCode,

        @Size(max = 500) String note,
        @NotNull Boolean shareReason,
        @NotNull Integer version) {}
