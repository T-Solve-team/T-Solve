package vn.tsolve.console.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.entity.OperatorAuditEntry;

/** Appends to and reads {@code operator_audit_entry} over the catalog's {@code registryJdbcClient}. Never updates. */
public class OperatorAuditEntryRepository {

    private static final String COLUMNS = "operator_audit_entry_id, at, actor, action, target_type, target_id, "
            + "company_name, site_name, signup_email_masked, reason_code, note, share_reason, result, detail";

    private final JdbcClient jdbc;

    public OperatorAuditEntryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Joins the caller's catalog transaction when there is one. */
    public void append(OperatorAuditEntry entry) {
        jdbc.sql("INSERT INTO operator_audit_entry (at, actor, action, target_type, target_id, company_name, "
                        + "site_name, signup_email_masked, reason_code, note, share_reason, result, detail) "
                        + "VALUES (:at, :actor, :action, :targetType, :targetId, :companyName, :siteName, "
                        + ":signupEmailMasked, :reasonCode, :note, :shareReason, :result, :detail)")
                .param("at", Timestamp.from(entry.at()))
                .param("actor", entry.actor())
                .param("action", entry.action())
                .param(
                        "targetType",
                        entry.targetType() == null ? null : entry.targetType().name())
                .param("targetId", entry.targetId())
                .param("companyName", entry.companyName())
                .param("siteName", entry.siteName())
                .param("signupEmailMasked", entry.signupEmailMasked())
                .param("reasonCode", entry.reasonCode())
                .param("note", entry.note())
                .param("shareReason", entry.shareReason())
                .param("result", entry.result())
                .param("detail", entry.detail())
                .update();
    }

    /** Newest first; the id breaks ties so that pages never overlap. */
    public List<OperatorAuditEntry> find(OperatorAuditQuery query, long offset, int limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        String where = where(query, params);
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql("SELECT " + COLUMNS + " FROM operator_audit_entry" + where
                        + " ORDER BY at DESC, operator_audit_entry_id DESC LIMIT :limit OFFSET :offset")
                .params(params)
                .query(OperatorAuditEntryRepository::map)
                .list();
    }

    public long count(OperatorAuditQuery query) {
        Map<String, Object> params = new LinkedHashMap<>();
        String where = where(query, params);
        return jdbc.sql("SELECT count(*) FROM operator_audit_entry" + where)
                .params(params)
                .query(Long.class)
                .single();
    }

    private static String where(OperatorAuditQuery query, Map<String, Object> params) {
        List<String> parts = new ArrayList<>();
        if (query.action() != null) {
            parts.add("action = :action");
            params.put("action", query.action());
        }
        if (query.actor() != null) {
            parts.add("actor = :actor");
            params.put("actor", query.actor());
        }
        if (query.targetId() != null) {
            parts.add("target_type = :targetType AND target_id = :targetId");
            params.put("targetType", query.targetType().name());
            params.put("targetId", query.targetId());
        }
        if (query.from() != null) {
            parts.add("at >= :from");
            params.put("from", Timestamp.from(query.from()));
        }
        if (query.to() != null) {
            parts.add("at < :to");
            params.put("to", Timestamp.from(query.to()));
        }
        return parts.isEmpty() ? "" : " WHERE " + String.join(" AND ", parts);
    }

    private static OperatorAuditEntry map(ResultSet row, int rowNum) throws SQLException {
        String targetType = row.getString("target_type");
        Object shareReason = row.getObject("share_reason");
        return new OperatorAuditEntry(
                row.getObject("operator_audit_entry_id", UUID.class),
                row.getTimestamp("at").toInstant(),
                row.getString("actor"),
                row.getString("action"),
                targetType == null ? null : AuditTargetType.valueOf(targetType),
                row.getObject("target_id", UUID.class),
                row.getString("company_name"),
                row.getString("site_name"),
                row.getString("signup_email_masked"),
                row.getString("reason_code"),
                row.getString("note"),
                shareReason == null ? null : (Boolean) shareReason,
                row.getString("result"),
                row.getString("detail"));
    }
}
