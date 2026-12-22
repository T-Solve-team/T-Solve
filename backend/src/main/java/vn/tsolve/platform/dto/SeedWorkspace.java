package vn.tsolve.platform.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

/** The contributor receives only its own module's data. */
public record SeedWorkspace(UUID id, String siteName, JsonNode data) {}
