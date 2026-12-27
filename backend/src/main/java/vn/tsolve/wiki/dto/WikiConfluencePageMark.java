package vn.tsolve.wiki.dto;

/** The Knowledge Manager's choice for one content of the Confluence page tree and everything below it (AC-009.28). */
public record WikiConfluencePageMark(String contentId, Boolean selected) {}
