package vn.tsolve.tracker.dto;

public record AutoClose(boolean enabled, int reminderHours, int closeHours) {}
