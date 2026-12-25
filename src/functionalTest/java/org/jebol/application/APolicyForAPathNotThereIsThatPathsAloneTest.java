package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(LetsGoOfHeldFiles.class)
class APolicyForAPathNotThereIsThatPathsAloneTest {

    @TempDir
    Path root;

    private Interpreter interpreter;

    @BeforeEach
    void layOutAnApp() throws IOException {
        Files.createDirectories(root.resolve("app"));
        TextFiles.write(root.resolve("app").resolve("in.txt"), "inside");
        Bounds everything = Bounds.standard();
        for (HostService service : HostService.values()) {
            everything = everything.grant(service);
        }
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(LetsGoOfHeldFiles.rootFileSystem(root)),
                printed -> {
                },
                everything);
        answerTo("cd %/app/");
    }

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String refusalOf(String source) {
        return answerTo("e: try [" + source + "] either error? e [reduce [e/id e/arg1]] ['no-error]");
    }

    @Test
    @DisplayName("allowing a folder that is not there allows no other file")
    void allowingAnAbsentFolderAllowsNoOther() {
        answerTo("secure [file throw %/missing/ allow]");

        assertThat(refusalOf("read %/app/in.txt")).isEqualTo("[security %/app/in.txt]");
        assertThat(refusalOf("write %/app/in.txt {x}")).isEqualTo("[security %/app/in.txt]");
    }

    @Test
    @DisplayName("a folder allowed before it is there may be made and used")
    void anAbsentFolderAllowedMayBeMade() {
        answerTo("secure [file throw %/missing/ allow]");

        assertThat(refusalOf("make-dir %/missing/ write %/missing/a.txt {kept} read %/missing/a.txt"))
                .isEqualTo("no-error");
    }

    @Test
    @DisplayName("a folder several levels short of being there is the folder named")
    void aFolderSeveralLevelsShortIsTheOneNamed() {
        answerTo("secure [file throw %/missing/further/on/ allow]");

        assertThat(refusalOf("write %/app/in.txt {x}")).isEqualTo("[security %/app/in.txt]");
        assertThat(answerTo("select secure query %/missing/further/on/")).isEqualTo("allow");
    }

    @Test
    @DisplayName("a file refused before it is there cannot be made, and the files beside it can")
    void anAbsentFileRefusedCannotBeMade() {
        answerTo("secure [file allow %/app/key.txt throw]");

        assertThat(refusalOf("write %/app/key.txt {x}")).isEqualTo("[security %/app/key.txt]");
        assertThat(refusalOf("write %/app/other.txt {x}")).isEqualTo("no-error");
    }

    @Test
    @DisplayName("a path that is not there is taken from the current folder, with its dots worked out")
    void anAbsentPathIsTakenFromTheCurrentFolder() {
        answerTo("secure [file allow %../app/./key.txt throw]");

        assertThat(refusalOf("write %/app/key.txt {x}")).isEqualTo("[security %/app/key.txt]");
    }

    @Test
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC}, because = "Windows lets only an administrator make a link")
    @DisplayName("a file refused through a link to its folder is refused at its real place too")
    void anAbsentFileIsNamedWhereItsFolderReallyIs() throws IOException {
        Files.createSymbolicLink(root.resolve("link"), root.resolve("app"));

        answerTo("secure [file allow %/link/key.txt throw]");

        assertThat(refusalOf("write %/app/key.txt {x}")).isEqualTo("[security %/app/key.txt]");
        assertThat(refusalOf("write %/link/key.txt {x}")).startsWith("[security");
    }
}
