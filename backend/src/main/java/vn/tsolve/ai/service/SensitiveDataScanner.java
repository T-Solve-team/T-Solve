package vn.tsolve.ai.service;

import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SolutionSections;

public interface SensitiveDataScanner {

    ScanResult scan(SolutionSections sections);

    /** {@link #scan} for a background batch: its AI call waits longer for a free slot ({@code ai} AC-009.8). */
    default ScanResult scanInBatch(SolutionSections sections) {
        return scan(sections);
    }
}
