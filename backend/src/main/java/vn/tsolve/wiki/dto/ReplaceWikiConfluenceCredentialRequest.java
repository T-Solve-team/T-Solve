package vn.tsolve.wiki.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReplaceWikiConfluenceCredentialRequest(
        @NotBlank(message = "MSG01") @Size(max = 255, message = "MSG02")
        String email,

        @NotBlank(message = "MSG01") @Size(max = 1000, message = "MSG02")
        String apiToken) {
    @Override
    public String toString() {
        return "ReplaceWikiConfluenceCredentialRequest[email=" + email + "]";
    }
}
