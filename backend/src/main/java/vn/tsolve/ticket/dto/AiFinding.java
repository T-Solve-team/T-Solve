package vn.tsolve.ticket.dto;

/**
 * One possible piece of sensitive data the {@code ai} scan found in an AI draft (AC-018.5): kind and section as the
 * {@code ai} enum names, the excerpt already masked by {@code ai}; label may be null.
 */
public record AiFinding(String kind, String section, String maskedExcerpt, String label) {}
