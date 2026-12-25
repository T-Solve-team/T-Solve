package vn.tsolve.console.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The code is MSG125, MSG126 or MSG139 when the name is refused; suggestions come with MSG125 only. */
@Schema(name = "SignupSiteNameCheck")
public record SiteNameAnswer(boolean available, String code, List<String> suggestions) {}
