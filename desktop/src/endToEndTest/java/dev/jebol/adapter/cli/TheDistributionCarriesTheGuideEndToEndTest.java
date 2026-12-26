package dev.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TheDistributionCarriesTheGuideEndToEndTest {

    private static final Pattern LOCAL_REFERENCE = Pattern.compile("(?:href|src)=\"(?!https?:|#)([^\"#]+)");

    private static final Pattern LINK_TO_HEADING = Pattern.compile("href=\"(?!https?:)([^\"#]*)#([^\"]+)");
    private static final Pattern PAGE_IN_SIDE_NAVIGATION = Pattern.compile("'([a-z][a-z0-9/-]*\\.html)(?:#([a-z-]+))?'");

    private final Path installed = Path.of(System.getProperty("jebol.installedLauncher")).getParent().getParent();

    @Test
    @DisplayName("the distribution carries the guide with its stylesheet, its script and every extension's page")
    void carriesTheGuide() {
        assertThat(installed.resolve("docs/index.html")).isRegularFile();
        assertThat(installed.resolve("docs/assets/material.css")).isRegularFile();
        assertThat(installed.resolve("docs/assets/pages.css")).isRegularFile();
        assertThat(installed.resolve("docs/assets/pages.js")).isRegularFile();
        assertThat(installed.resolve("docs/assets/logo-light.svg")).isRegularFile();
        assertThat(installed.resolve("docs/assets/logo-dark.svg")).isRegularFile();
        assertThat(installed.resolve("docs/assets/icon.svg")).isRegularFile();
        assertThat(installed.resolve("docs/extensions/sqlite.html")).isRegularFile();
        assertThat(installed.resolve("docs/extensions/postgres.html")).isRegularFile();
    }

    @Test
    @DisplayName("the distribution leaves out the pages for people who change JEBOL, and their menu")
    void leavesOutProjectPages() {
        assertThat(installed.resolve("docs/project")).doesNotExist();
        assertThat(installed.resolve("docs/assets/project-menu.js")).doesNotExist();
    }

    @Test
    @DisplayName("the distribution carries every extension that needs no library from outside JEBOL")
    void carriesExtensions() throws IOException {
        try (Stream<Path> folders = Files.list(installed.resolve("extensions"))) {
            assertThat(folders.map(folder -> folder.getFileName().toString()))
                    .containsExactlyInAnyOrder("jebol-blend2d", "jebol-blurhash", "jebol-brotli", "jebol-bzip2",
                            "jebol-deflate", "jebol-easing", "jebol-mathpresso", "jebol-vault", "jebol-zlib-ng",
                            "jebol-zstd")
                    .allMatch(name -> Files.isRegularFile(
                            installed.resolve("extensions").resolve(name).resolve(name + ".jar")));
        }
    }

    @Test
    @DisplayName("every page's links, stylesheet and script that are not on the web are files the distribution carries")
    void everyLocalReferenceIsThere() throws IOException {
        List<Path> pages = pages();

        assertThat(pages).hasSizeGreaterThan(10);
        for (Path page : pages) {
            Matcher references = LOCAL_REFERENCE.matcher(Files.readString(page));
            while (references.find()) {
                assertThat(page.getParent().resolve(references.group(1)).normalize())
                        .as(page + " refers to " + references.group(1))
                        .isRegularFile();
            }
        }
    }

    @Test
    @DisplayName("every link to a heading, on its own page or another, names a heading that page has")
    void everyHeadingLinkedToIsThere() throws IOException {
        for (Path page : pages()) {
            Matcher links = LINK_TO_HEADING.matcher(Files.readString(page));
            while (links.find()) {
                Path target = links.group(1).isEmpty() ? page : page.getParent().resolve(links.group(1)).normalize();
                assertThat(Files.readString(target)).as(page + " links to " + links.group())
                        .contains("id=\"%s\"".formatted(links.group(2)));
            }
        }
    }

    @Test
    @DisplayName("the side navigation lists every page, and nothing that is not there")
    void sideNavigationListsEveryPage() throws IOException {
        Path docs = installed.resolve("docs");
        Matcher entries = PAGE_IN_SIDE_NAVIGATION.matcher(Files.readString(docs.resolve("assets/guide-menu.js")));
        Set<Path> listed = new TreeSet<>();
        while (entries.find()) {
            Path page = docs.resolve(entries.group(1));
            listed.add(page);
            if (entries.group(2) != null) {
                assertThat(Files.readString(page)).contains("id=\"%s\"".formatted(entries.group(2)));
            }
        }

        assertThat(listed).containsExactlyInAnyOrderElementsOf(pages());
    }

    private List<Path> pages() throws IOException {
        try (Stream<Path> walked = Files.walk(installed.resolve("docs"))) {
            return walked.filter(path -> path.toString().endsWith(".html")).toList();
        }
    }
}
