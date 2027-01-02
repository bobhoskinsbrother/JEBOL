package dev.jebol.devtools;

import dev.jebol.testing.Needs;
import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@RunsOn(value = DESKTOP_MAC, requires = Needs.HOMEBREW_WITH_JAVA, because = "Homebrew installs the command on a Mac")
class TheJebolCommandIsInstalledAndRemovedByHomebrewEndToEndTest {

    private static final String COMMAND = "jebol-under-test";
    private static final String FIRST = "3.22.5.8";
    private static final String SECOND = "3.22.5.9";

    @TempDir
    static Path directory;

    private static JebolPackaged packaged;
    private static HomebrewOnThisMac homebrew;
    private static List<String> before;

    @BeforeAll
    static void findHomebrew() throws Exception {
        packaged = JebolPackaged.as(COMMAND, directory);
        homebrew = new HomebrewOnThisMac(directory, COMMAND);
        before = homebrew.listWhatItHas();
        homebrew.tap();
    }

    @AfterAll
    static void removeWhatIsLeft() throws Exception {
        if (homebrew != null) {
            homebrew.clearAway();
        }
    }

    private static String versionInstalled() throws Exception {
        return homebrew.run("brew list --versions " + COMMAND).said().strip();
    }

    @Test
    @Order(1)
    @DisplayName("installed from a tap, it is the command, and runs on the Java Homebrew has")
    void isInstalled() throws Exception {
        homebrew.offer(packaged.forHomebrew(FIRST));

        homebrew.run("brew install " + homebrew.formula()).requireSuccess();

        assertThat(versionInstalled()).isEqualTo(COMMAND + " " + FIRST);
        assertThat(Files.readString(HomebrewOnThisMac.HOME.resolve("bin/" + COMMAND))).contains("openjdk@");
        homebrew.run("brew test " + homebrew.formula()).requireSuccess();
    }

    @Test
    @Order(2)
    @DisplayName("it runs a script, which has its arguments and the folder it is typed in, and ends with the script's status")
    void runsAScript() throws Exception {
        EndedProgram ended = homebrew.run("""
                mkdir mine && cd mine && echo "to do" > todo.txt
                echo 'REBOL [] print [mold system/options/args read/string %%todo.txt] quit/return 3' > list.reb
                %s list.reb "two words"
                """.formatted(COMMAND));

        assertThat(ended.said()).contains("""
                ["two words"] to do""");
        assertThat(ended.status()).isEqualTo(3);
    }

    @Test
    @Order(3)
    @DisplayName("upgraded to a release whose fourth number alone is higher, it is the new one and still runs")
    void isUpgraded() throws Exception {
        homebrew.offer(packaged.forHomebrew(SECOND));

        homebrew.run("brew upgrade " + homebrew.formula()).requireSuccess();

        assertThat(versionInstalled()).endsWith(" " + SECOND);
        assertThat(homebrew.run("cd mine && " + COMMAND + " list.reb").status()).isEqualTo(3);
    }

    @Test
    @Order(4)
    @DisplayName("uninstalled, the command is gone and Homebrew is as it was found")
    void leavesHomebrewAsItWas() throws Exception {
        homebrew.run("brew uninstall " + COMMAND).requireSuccess();
        assertThat(homebrew.run("command -v " + COMMAND).status()).isNotZero();

        homebrew.clearAway();

        assertThat(homebrew.listWhatItHas()).isEqualTo(before);
    }
}
