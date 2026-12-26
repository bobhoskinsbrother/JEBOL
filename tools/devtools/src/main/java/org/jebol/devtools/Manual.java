package org.jebol.devtools;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public record Manual(List<Page> pages) {

    private static final Pattern PAGE_IN_MENU = Pattern.compile("\\['([a-z0-9/-]+)\\.html', '([^']+)'");
    private static final String FOLDER = "manual/";

    public record Page(String name, String title) {

        public String read() {
            return PageText.read(readCarried(name + ".html"));
        }
    }

    public static Manual carried() {
        String menu = readCarried("assets/guide-menu.js");
        return new Manual(PAGE_IN_MENU.matcher(menu.substring(menu.indexOf("const menu"))).results()
                .map(entry -> new Page(entry.group(1), entry.group(2))).toList());
    }

    public Optional<Page> find(String name) {
        String asked = name.replaceFirst("\\.html$", "");
        return pages.stream().filter(page -> page.name().equals(asked)).findFirst();
    }

    String read(String name) {
        return find(name).map(Page::read)
                .orElseThrow(() -> new PackagingRefused("the manual has no page " + name + ". Its pages:\n" + list()));
    }

    String list() {
        return pages.stream().map(page -> "  " + page.name() + "  " + page.title()).collect(Collectors.joining("\n"));
    }

    String readWhole() {
        return "The pages of this manual, each also printed alone by its name:\n" + list() + "\n\n"
                + pages.stream().map(page -> "<!-- " + page.name() + " -->\n\n" + page.read())
                        .collect(Collectors.joining("\n\n"));
    }

    private static String readCarried(String name) {
        try (InputStream page = Manual.class.getResourceAsStream(FOLDER + name)) {
            if (page == null) {
                throw new IllegalStateException("jebol-devtools carries no " + FOLDER + name);
            }
            return new String(page.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
