package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TheDistributionCarriesTheGuideEndToEndTest {

    private static final Pattern LOCAL_REFERENCE = Pattern.compile("(?:href|src)=\"(?!https?:|#)([^\"#]+)");

    private final Path installed = Path.of(System.getProperty("jebol.installedLauncher")).getParent().getParent();

    @Test
    @DisplayName("the distribution carries the guide with its stylesheet, its script and every extension's page")
    void carriesTheGuide() {
        assertThat(installed.resolve("docs/index.html")).isRegularFile();
        assertThat(installed.resolve("docs/guide.css")).isRegularFile();
        assertThat(installed.resolve("docs/guide.js")).isRegularFile();
        assertThat(installed.resolve("docs/extensions/sqlite.html")).isRegularFile();
        assertThat(installed.resolve("docs/extensions/postgres.html")).isRegularFile();
    }

    @Test
    @DisplayName("every page's links, stylesheet and script that are not on the web are files the distribution carries")
    void everyLocalReferenceIsThere() throws IOException {
        List<Path> pages;
        try (Stream<Path> walked = Files.walk(installed.resolve("docs"))) {
            pages = walked.filter(path -> path.toString().endsWith(".html")).toList();
        }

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
}
