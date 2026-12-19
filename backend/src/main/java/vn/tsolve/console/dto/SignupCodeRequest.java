package vn.tsolve.console.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignupCodeRequest(
        @NotBlank @Email(regexp = "[^\\s@]+@[^\\s@]+\\.[^\\s@]+") @Size(max = 320)
        String email) {
    @Override
    public String toString() {
        return "SignupCodeRequest[redacted]";
    }
}
