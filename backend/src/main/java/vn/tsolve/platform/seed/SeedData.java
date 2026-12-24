package vn.tsolve.platform.seed;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

record SeedData(List<Workspace> workspaces) {
    record Workspace(String siteName, String adminEmail, String googleDomain, String companyName, JsonNode modules) {}
}
