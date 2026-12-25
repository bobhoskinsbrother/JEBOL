package org.jebol.testing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TestSourcesTest {

    @TempDir
    Path root;

    @BeforeEach
    void writeOneTestThatBreaksEveryRule() throws IOException {
        write("some/src/unitTest/java/ABreaker.java", """
                @%s(because = "%s")
                %s(true);
                if (File.%s == '/') {}
                read("%s.txt");
                """.formatted("Enabled" + "OnOs", "", "assume" + "True", "separator" + "Char", "not-on" + "-a-device"));
        write("some/src/main/java/NotATest.java", "@" + "EnabledOnOs");
        write("some/build/src/unitTest/java/Built.java", "@" + "EnabledOnOs");
        write("another/src/unitTest/java/OfAnotherBuild.java", "@" + "EnabledOnOs");
    }

    private void write(String path, String content) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    @DisplayName("only test sources are found, none that were built and none of a build that is named as another")
    void findsOnlyTestSources() {
        assertThat(TestSources.in(root, "another").paths()).containsExactly("some/src/unitTest/java/ABreaker.java");
    }

    @Test
    @DisplayName("each way to break the rule is found on its own line")
    void findsEachWayToBreakTheRule() {
        TestSources sources = TestSources.in(root, "another");

        assertThat(sources.targetsChosenByJunitConditions()).singleElement().asString().contains("ABreaker.java:1:");
        assertThat(sources.emptyReasons()).singleElement().asString().contains("ABreaker.java:1:");
        assertThat(sources.assumptions()).singleElement().asString().contains("ABreaker.java:2:");
        assertThat(sources.branchesOnSystem()).singleElement().asString().contains("ABreaker.java:3:");
        assertThat(sources.listsOfSkippedTests()).singleElement().asString().contains("ABreaker.java:4:");
    }

    @Test
    @DisplayName("a fixture may branch on the system, as it stands for the system's own answer")
    void letsAFixtureBranchOnTheSystem() throws IOException {
        write("some/src/testFixtures/java/AFixture.java", "File." + "separatorChar == '/'");
        write("src/testFixtures/java/AFixtureAtTheRoot.java", "File." + "separatorChar == '/'");

        assertThat(TestSources.in(root, "another").branchesOnSystem()).singleElement().asString().contains("ABreaker");
    }
}
