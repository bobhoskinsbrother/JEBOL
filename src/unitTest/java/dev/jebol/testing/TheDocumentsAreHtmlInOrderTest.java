package dev.jebol.testing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it reads the repository's documents, which are the same everywhere")
class TheDocumentsAreHtmlInOrderTest {

    private static final Path DOCS = Paths.get("docs");
    private static final Path DOMAIN = DOCS.resolve("CNAME");
    private static final String PUBLISHED = "https://jebol.dev/";
    private static final Pattern REFERENCE = Pattern.compile("(?:href|src|srcset)=\"([^\"#]*)(?:#([^\"]+))?\"");
    private static final Pattern ID = Pattern.compile(" id=\"([^\"]+)\"");
    private static final Pattern PICTURE = Pattern.compile("(assets/[a-z-]+\\.svg)");
    private static final Pattern PAGE_IN_MENU = Pattern.compile("'([a-z][a-z0-9/-]*\\.html)(?:#([a-z0-9-]+))?'");
    private static final Pattern PAGE_NAMED = Pattern.compile(
            "(?:" + Pattern.quote(PUBLISHED) + "|(?<![\\w/])docs/)([a-z0-9/-]+\\.html)");

    @Test
    @DisplayName("docs/ holds HTML pages, what they share and the site's domain, and no Markdown")
    void holdsHtmlOnly() throws IOException {
        assertThat(filesUnder(DOCS)).filteredOn(file -> !file.equals(DOMAIN))
                .allMatch(file -> file.toString().endsWith(".html") || file.startsWith(DOCS.resolve("assets")));
    }

    @Test
    @DisplayName("the front page is the only page outside a folder")
    void onlyFrontPageIsAtTop() throws IOException {
        assertThat(filesUnder(DOCS).stream().filter(file -> file.getParent().equals(DOCS) && !file.equals(DOMAIN)))
                .containsExactly(DOCS.resolve("index.html"));
    }

    @Test
    @DisplayName("every link between pages names a page that is there, and a heading that page has")
    void everyLinkLeadsSomewhere() throws IOException {
        List<String> broken = new ArrayList<>();
        for (Path page : pages()) {
            Matcher references = REFERENCE.matcher(read(page));
            while (references.find()) {
                String named = references.group(1);
                boolean isElsewhere = named.contains(":") && !named.startsWith(PUBLISHED);
                if (!isElsewhere && isMissing(targetOf(page, named), references.group(2))) {
                    broken.add(page + " links to " + references.group());
                }
            }
        }
        assertThat(broken).isEmpty();
    }

    @Test
    @DisplayName("no page gives two of its parts the same id, which would leave a link to the second at the first")
    void everyIdIsGivenOnce() throws IOException {
        List<String> repeated = new ArrayList<>();
        for (Path page : pages()) {
            Set<String> given = new HashSet<>();
            Matcher ids = ID.matcher(read(page));
            while (ids.find()) {
                if (!given.add(ids.group(1))) {
                    repeated.add(page + " has two of " + ids.group());
                }
            }
        }
        assertThat(repeated).isEmpty();
    }

    @Test
    @DisplayName("every page shows the logo in a light and a dark form, and both files are there")
    void logoIsShownForEachTheme() throws IOException {
        List<String> shown = new ArrayList<>();
        Matcher pictures = PICTURE.matcher(read(DOCS.resolve("assets").resolve("pages.js")));
        while (pictures.find()) {
            shown.add(pictures.group(1));
        }

        assertThat(shown).contains("assets/logo-light.svg", "assets/logo-dark.svg")
                .allMatch(picture -> Files.isRegularFile(DOCS.resolve(picture)));
    }

    @Test
    @DisplayName("the two menus between them list every page once, and nothing that is not there")
    void menusListEveryPage() throws IOException {
        List<Path> listed = new ArrayList<>();
        for (String menu : List.of("guide-menu.js", "project-menu.js")) {
            String source = read(DOCS.resolve("assets").resolve(menu));
            Matcher entries = PAGE_IN_MENU.matcher(source.substring(source.indexOf("const menu")));
            while (entries.find()) {
                Path page = DOCS.resolve(entries.group(1));
                assertThat(isMissing(page, entries.group(2))).as(menu + " lists " + entries.group()).isFalse();
                if (entries.group(2) == null) {
                    listed.add(page);
                }
            }
        }

        assertThat(listed).containsExactlyInAnyOrderElementsOf(pages());
    }

    @ParameterizedTest(name = "every {1} is listed once, with its own number and page")
    @CsvSource({"decisions, decision", "findings, finding"})
    @DisplayName("the lists of decisions and findings match the pages")
    void everyNumberIsListedOnce(String folder, String kind) throws IOException {
        Path pages = DOCS.resolve("project").resolve(folder);
        Pattern heading = Pattern.compile("<h2 id=\"" + kind + "-(\\d+)\">\\1\\. ");
        Pattern entry = Pattern.compile("<li><span>(\\d+)</span><a href=\"([a-z-]+\\.html)#" + kind + "-\\1\">");
        List<String> written = new ArrayList<>();
        for (Path page : filesUnder(pages)) {
            Matcher headings = heading.matcher(read(page));
            while (headings.find()) {
                written.add(headings.group(1) + " in " + page.getFileName());
            }
        }
        List<String> listed = new ArrayList<>();
        List<String> numbers = new ArrayList<>();
        Matcher entries = entry.matcher(read(pages.resolve("index.html")));
        while (entries.find()) {
            numbers.add(entries.group(1));
            listed.add(entries.group(1) + " in " + entries.group(2));
        }

        assertThat(numbers).isNotEmpty().doesNotHaveDuplicates();
        assertThat(listed).containsExactlyInAnyOrderElementsOf(written);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"CLAUDE.md", "goals.md", "nice-to-have.md", "NOTICE", "gradle.properties",
            "scripts/obligations.py", "tools/editors/intellij-debugger/template.json", "spec/natives.allium",
            "spec/parse.allium", "spec/values.allium"})
    @DisplayName("every page this file names is there")
    void pagesNamedElsewhereAreThere(String file) throws IOException {
        List<String> missing = new ArrayList<>();
        Matcher named = PAGE_NAMED.matcher(read(Paths.get(file)));
        while (named.find()) {
            if (!Files.isRegularFile(DOCS.resolve(named.group(1)))) {
                missing.add(named.group());
            }
        }
        assertThat(missing).isEmpty();
    }

    private static Path targetOf(Path page, String named) {
        if (named.startsWith(PUBLISHED)) {
            return DOCS.resolve(named.substring(PUBLISHED.length()));
        }
        return named.isEmpty() ? page : page.getParent().resolve(named).normalize();
    }

    private static boolean isMissing(Path target, String heading) throws IOException {
        return !Files.isRegularFile(target)
                || heading != null && !read(target).contains("id=\"" + heading + "\"");
    }

    private static List<Path> pages() throws IOException {
        return filesUnder(DOCS).stream()
                .filter(path -> path.toString().endsWith(".html"))
                .collect(Collectors.toList());
    }

    private static List<Path> filesUnder(Path folder) throws IOException {
        try (Stream<Path> walked = Files.walk(folder)) {
            return walked.filter(Files::isRegularFile).collect(Collectors.toList());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
