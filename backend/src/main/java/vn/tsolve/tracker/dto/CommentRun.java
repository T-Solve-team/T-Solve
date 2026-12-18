package vn.tsolve.tracker.dto;

/** A piece of a comment paragraph: plain text, or a link when {@code href} is set (the answer links, AC-016.1). */
public record CommentRun(String text, String href) {

    public static CommentRun text(String text) {
        return new CommentRun(text, null);
    }

    public static CommentRun link(String text, String href) {
        return new CommentRun(text, href);
    }

    @Override
    public String toString() {
        return href == null ? "CommentRun[text]" : "CommentRun[link]";
    }
}
