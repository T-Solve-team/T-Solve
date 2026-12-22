package vn.tsolve.identity.session;

import java.util.Set;

/**
 * The requests an Operator session may make on {@code admin.}: every other request, whatever its path, is refused with
 * MSG08 by {@link WebSessionFilter} before the endpoint runs. Entries are {@code "METHOD /path"}, matched exactly by
 * method and path. A whole {@code {name}} segment stands for one non-empty segment.
 */
public record ConsolePaths(Set<String> entries) {

    public ConsolePaths {
        entries = Set.copyOf(entries);
    }

    public static ConsolePaths of(String... entries) {
        return new ConsolePaths(Set.of(entries));
    }

    public boolean allows(String method, String path) {
        if (entries.contains(method + " " + path)) return true;
        String[] segments = path.split("/", -1);
        for (String entry : entries) {
            if (entry.startsWith(method + " ")
                    && entry.contains("{")
                    && matches(entry.substring(method.length() + 1), segments)) return true;
        }
        return false;
    }

    private static boolean matches(String template, String[] segments) {
        String[] parts = template.split("/", -1);
        if (parts.length != segments.length) return false;
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.startsWith("{") && part.endsWith("}") && part.length() > 2) {
                if (segments[i].isEmpty()) return false;
            } else if (!part.equals(segments[i])) {
                return false;
            }
        }
        return true;
    }
}
