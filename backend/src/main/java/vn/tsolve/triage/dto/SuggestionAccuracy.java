package vn.tsolve.triage.dto;

import java.math.BigDecimal;
import java.util.List;

public record SuggestionAccuracy(boolean enoughData, List<Point> points) {

    public record Point(BigDecimal threshold, int answered, BigDecimal solvedShare) {}
}
