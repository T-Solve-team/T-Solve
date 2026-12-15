package vn.tsolve.triage.service;

import java.util.UUID;
import vn.tsolve.triage.dto.AssistSetting;

public interface AssistSettings {
    /** Reads settings by Project public id. A failed read must throw so the tracker can retry. */
    AssistSetting of(UUID projectId);
}
