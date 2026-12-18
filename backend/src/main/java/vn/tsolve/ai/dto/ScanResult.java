package vn.tsolve.ai.dto;

import java.util.List;

public record ScanResult(List<SensitiveFinding> findings, boolean aiChecked) {}
