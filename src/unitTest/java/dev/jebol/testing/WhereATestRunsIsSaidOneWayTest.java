package dev.jebol.testing;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it reads the repository's test sources, which are the same everywhere")
class WhereATestRunsIsSaidOneWayTest {

    private static TestSources testSources;

    @BeforeAll
    static void findEveryTestSource() {
        testSources = TestSources.in(Path.of(""), "tools");
    }

    @Test
    @DisplayName("the search finds the test sources of the core, the desktop, the web and Android's device suites, and none of the tools'")
    void findsTheTestSources() {
        assertThat(testSources.paths())
                .anyMatch(path -> path.startsWith("src/functionalTest/java/"))
                .anyMatch(path -> path.startsWith("desktop/src/endToEndTest/java/"))
                .anyMatch(path -> path.startsWith("web/src/"))
                .anyMatch(path -> path.startsWith("android/app/src/androidTest/java/"))
                .anyMatch(path -> path.startsWith("android/endtoend/src/main/java/"))
                .noneMatch(path -> path.startsWith("tools/"));
    }

    @Test
    @DisplayName("no test chooses where it runs with JUnit's own conditions: @RunsOn says it")
    void noJunitConditionChoosesATarget() {
        assertThat(testSources.targetsChosenByJunitConditions()).isEmpty();
    }

    @Test
    @DisplayName("no test assumes its way out of running: it runs where @RunsOn says, or fails")
    void noTestAssumesItsWayOut() {
        assertThat(testSources.assumptions()).isEmpty();
    }

    @Test
    @DisplayName("no test branches on the system it runs on: each system's answer is a test with its own @RunsOn")
    void noTestBranchesOnTheSystem() {
        assertThat(testSources.branchesOnSystem()).isEmpty();
    }

    @Test
    @DisplayName("every @RunsOn gives its reason")
    void everyRunsOnGivesItsReason() {
        assertThat(testSources.emptyReasons()).isEmpty();
    }

    @Test
    @DisplayName("no list in a file says what a device skips")
    void noListSaysWhatADeviceSkips() {
        assertThat(testSources.listsOfSkippedTests()).isEmpty();
    }
}
