package vn.tsolve.ai.service;

import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SolutionSections;

public interface SensitiveDataScanner {

    ScanResult scan(SolutionSections sections);
}
