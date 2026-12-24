package vn.tsolve.wiki.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

/** A Confluence page body in storage format (XHTML with {@code ac:} and {@code ri:} tags) as plain text (AC-009.7). */
@Component
public class ConfluenceStorageText {
    private static final Set<String> BLOCKS = Set.of(
            "h1",
            "h2",
            "h3",
            "h4",
            "h5",
            "h6",
            "p",
            "li",
            "ul",
            "ol",
            "div",
            "blockquote",
            "pre",
            "br",
            "ac:plain-text-body",
            "ac:rich-text-body",
            "ac:task");
    // Macro settings (a code block's language, a page's id) are not content.
    private static final Set<String> SKIPPED = Set.of("ac:parameter", "ac:task-id", "ac:task-status");
    private static final Set<String> PREFORMATTED = Set.of("pre", "ac:plain-text-body");

    private final TextCleaner cleaner;

    public ConfluenceStorageText(TextCleaner cleaner) {
        this.cleaner = cleaner;
    }

    public String toText(String storage) {
        // The XML parser keeps CDATA (code macros) as text and still decodes HTML entities such as &nbsp;.
        var document = Jsoup.parse(storage == null ? "" : storage, "", Parser.xmlParser());
        var lines = new ArrayList<String>();
        var line = new StringBuilder();
        walk(document, false, line, lines);
        flush(line, false, lines);
        return cleaner.clean(String.join("\n", lines)).strip();
    }

    private void walk(Node node, boolean preformatted, StringBuilder line, List<String> lines) {
        if (node instanceof TextNode textNode) {
            line.append(preformatted ? textNode.getWholeText() : textNode.text());
            return;
        }
        if (!(node instanceof Element element)) {
            for (Node child : node.childNodes()) walk(child, preformatted, line, lines);
            return;
        }
        String tag = element.tagName().toLowerCase();
        if (SKIPPED.contains(tag)) return;
        if (tag.equals("table")) {
            flush(line, preformatted, lines);
            table(element, lines);
            return;
        }
        boolean block = BLOCKS.contains(tag);
        boolean pre = preformatted || PREFORMATTED.contains(tag);
        if (block) flush(line, preformatted, lines);
        for (Node child : element.childNodes()) walk(child, pre, line, lines);
        if (block) flush(line, pre, lines);
    }

    private static void flush(StringBuilder line, boolean preformatted, List<String> lines) {
        String text = line.toString();
        line.setLength(0);
        for (String piece : preformatted ? text.split("\n") : new String[] {text}) {
            String clean = piece.replaceAll("\\s+", " ").strip();
            if (!clean.isEmpty()) lines.add(clean);
        }
    }

    /** Each row as {@code <header>: <cell>} pairs joined by {@code "; "}, as AC-007.4 writes table rows. */
    private static void table(Element table, List<String> lines) {
        List<String> headers = null;
        for (Element row : table.select("tr")) {
            var cells = row.children().stream()
                    .filter(cell ->
                            cell.tagName().equals("th") || cell.tagName().equals("td"))
                    .map(cell -> cell.text().strip())
                    .toList();
            if (headers == null) {
                headers = cells;
                continue;
            }
            var pairs = new ArrayList<String>();
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i).isEmpty()) continue;
                String header = i < headers.size() && !headers.get(i).isEmpty() ? headers.get(i) : "Column " + (i + 1);
                pairs.add(header + ": " + cells.get(i));
            }
            if (!pairs.isEmpty()) lines.add(String.join("; ", pairs));
        }
    }
}
