package vn.tsolve.console.service.impl;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import vn.tsolve.console.dto.WorkspaceActionRequest;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.worker.dto.OutboundEmail;

record WorkspaceActionEmail(String subject, String body) {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(
                    "d MMM yyyy, HH:mm '(GMT+7)'", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    static WorkspaceActionEmail compose(
            String site, WorkspaceStatus status, Instant actedAt, WorkspaceActionRequest request) {
        String action = status == WorkspaceStatus.SUSPENDED ? " was suspended" : " is active again";
        String subject = "Your T-Solve workspace " + site + action;
        String body = subject + " at " + TIME.format(actedAt);
        if (request.shareReason()) {
            body += ".\n\nReason: " + reasonLabel(request.reasonCode());
            if (request.note() != null && !request.note().isBlank()) {
                body += "\nNote: " + request.note();
            }
        } else {
            body += " for operational reasons.";
        }
        return new WorkspaceActionEmail(subject, body + "\n\nContact your T-Solve representative for assistance.");
    }

    OutboundEmail to(String recipient) {
        return new OutboundEmail(recipient, subject, body, null);
    }

    private static String reasonLabel(String code) {
        return switch (code) {
            case "LOAD" -> "Load affecting other Workspaces";
            case "SECURITY" -> "Security incident";
            case "COMPANY_REQUEST" -> "Requested by the company";
            case "TERMS" -> "Terms violation";
            case "OTHER" -> "Other";
            default -> throw new IllegalArgumentException("Unknown workspace action reason");
        };
    }
}
