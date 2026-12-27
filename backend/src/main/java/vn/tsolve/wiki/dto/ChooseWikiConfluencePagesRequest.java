package vn.tsolve.wiki.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** AC-009.27; the service checks the marks themselves, so that every error is on the field {@code marks} (AC-009.29). */
public record ChooseWikiConfluencePagesRequest(
        @NotNull(message = "MSG01") Boolean defaultSelected,

        @NotNull(message = "MSG01") @Size(max = 5000, message = "MSG02")
        List<WikiConfluencePageMark> marks) {}
