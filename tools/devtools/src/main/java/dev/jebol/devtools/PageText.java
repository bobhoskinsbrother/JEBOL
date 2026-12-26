package dev.jebol.devtools;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PageText {

    private static final Pattern MAIN = Pattern.compile("<main>(.*)</main>", Pattern.DOTALL);
    private static final Pattern PIECE = Pattern.compile("<(/?)([a-z0-9]+)([^>]*)>|([^<]+)");
    private static final Pattern ATTRIBUTE = Pattern.compile("([a-z-]+)=\"([^\"]*)\"");
    private static final Pattern ENTITY = Pattern.compile("&(lt|gt|amp|quot|nbsp|#\\d+);");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern SPACES_AT_END = Pattern.compile(" +\n");
    private static final Pattern MANY_BLANK_LINES = Pattern.compile("\n{3,}");
    private static final Pattern LANGUAGE = Pattern.compile("language-(\\w+)");
    private static final Map<String, String> ENTITIES = Map.of(
            "lt", "<", "gt", ">", "amp", "&", "quot", "\"", "nbsp", " ");
    private static final Map<String, String> HEADINGS = Map.of("h1", "# ", "h2", "## ", "h3", "### ");
    private static final Map<String, String> MARKS = Map.of("code", "`", "strong", "**", "i", "*");

    private final StringBuilder written = new StringBuilder();
    private final Deque<String> addresses = new ArrayDeque<>();
    private boolean isCode;
    private boolean isInTable;
    private int cellsInRow;
    private boolean isHeadingRow;

    private PageText() {
    }

    static String read(String page) {
        Matcher main = MAIN.matcher(page);
        PageText text = new PageText();
        Matcher pieces = PIECE.matcher(main.find() ? main.group(1) : page);
        while (pieces.find()) {
            if (pieces.group(4) != null) {
                text.write(pieces.group(4));
            } else if (pieces.group(1).isEmpty()) {
                text.open(pieces.group(2), pieces.group(3));
            } else {
                text.close(pieces.group(2));
            }
        }
        String lines = SPACES_AT_END.matcher(text.written).replaceAll("\n");
        return MANY_BLANK_LINES.matcher(lines).replaceAll("\n\n").strip();
    }

    private void write(String text) {
        String plain = isCode ? text : SPACES.matcher(text).replaceAll(" ");
        String readable = ENTITY.matcher(plain).replaceAll(found -> Matcher.quoteReplacement(
                found.group(1).startsWith("#") ? Character.toString(Integer.parseInt(found.group(1).substring(1)))
                        : ENTITIES.get(found.group(1))));
        boolean followsSpace = written.isEmpty() || Character.isWhitespace(written.charAt(written.length() - 1));
        written.append(!isCode && followsSpace ? readable.stripLeading() : readable);
    }

    private void open(String tag, String attributes) {
        switch (tag) {
            case "h1", "h2", "h3" -> written.append("\n\n").append(HEADINGS.get(tag));
            case "p", "ul", "ol" -> written.append("\n\n");
            case "table" -> {
                isInTable = true;
                written.append("\n\n");
            }
            case "tr" -> {
                cellsInRow = 0;
                isHeadingRow = false;
                written.append("|");
            }
            case "td", "th" -> {
                cellsInRow++;
                isHeadingRow |= tag.equals("th");
                written.append(" ");
            }
            case "li" -> written.append("\n- ");
            case "br" -> written.append("\n");
            case "img" -> write(readAttribute(attributes, "alt"));
            case "pre" -> {
                isCode = true;
                Matcher language = LANGUAGE.matcher(attributes);
                written.append("\n\n```").append(language.find() ? language.group(1) : "").append("\n");
            }
            case "code", "strong", "i" -> mark(tag);
            case "a" -> {
                addresses.push(readAttribute(attributes, "href"));
                written.append("[");
            }
            case "div" -> {
                String platform = readAttribute(attributes, "data-tab");
                written.append(platform.isEmpty() ? "" : "\n\n**" + platform + "**\n\n");
            }
            default -> {
            }
        }
    }

    private void close(String tag) {
        switch (tag) {
            case "td", "th" -> written.append(" |");
            case "tr" -> written.append(isHeadingRow ? "\n|" + " --- |".repeat(cellsInRow) + "\n" : "\n");
            case "table" -> {
                isInTable = false;
                written.append("\n");
            }
            case "pre" -> {
                isCode = false;
                written.append("\n```\n\n");
            }
            case "code", "strong", "i" -> mark(tag);
            case "a" -> written.append("](").append(addresses.pop()).append(")");
            case "h1", "h2", "h3", "p", "ul", "ol" -> written.append(isInTable ? " " : "\n\n");
            default -> {
            }
        }
    }

    private void mark(String tag) {
        if (!isCode) {
            written.append(MARKS.get(tag));
        }
    }

    private static String readAttribute(String attributes, String name) {
        Matcher each = ATTRIBUTE.matcher(attributes);
        while (each.find()) {
            if (each.group(1).equals(name)) {
                return each.group(2);
            }
        }
        return "";
    }
}
