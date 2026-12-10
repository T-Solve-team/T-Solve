package vn.tsolve.tracker.service;

import java.util.UUID;
import vn.tsolve.tracker.dto.AutoClose;

public interface AutoCloseSettings {

    /** Project-level automatic closing settings (STORY-018, TR4). */
    AutoClose of(UUID projectId);
}
