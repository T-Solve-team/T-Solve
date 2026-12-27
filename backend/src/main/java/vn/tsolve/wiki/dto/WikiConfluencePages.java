package vn.tsolve.wiki.dto;

import java.util.List;

/** The page tree of a linked Confluence space with the saved selection (AC-009.26). */
public record WikiConfluencePages(boolean defaultSelected, List<WikiConfluencePageMark> marks, List<Item> items) {
    /** {@code parentId} is null at the top of the space. */
    public record Item(String contentId, String parentId, String type, String title) {}
}
