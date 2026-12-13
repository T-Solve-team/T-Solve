package vn.tsolve.triage.service;

import java.util.UUID;
import vn.tsolve.triage.dto.SuggestionAccuracy;

public interface SuggestionAccuracyService {

    SuggestionAccuracy getSuggestionAccuracy(String user, UUID projectId);
}
