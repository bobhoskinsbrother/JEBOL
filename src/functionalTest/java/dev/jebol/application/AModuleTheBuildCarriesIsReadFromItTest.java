package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AModuleTheBuildCarriesIsReadFromItTest {

    @TempDir
    Path root;

    private Interpreter interpreter;

    @BeforeEach
    void openWithAModulesFolder() {
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(root)),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY));
        answerTo("""
                system/options/data: %/data/
                make-dir/deep system/options/data""");
        interpreter.followApplicationDataDirectory();
        answerTo("make-dir/deep system/options/modules");
    }

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("importing one leaves no copy of it in the modules folder")
    void leavesNoCopy() {
        assertThat(answerTo("""
                import 'soundex
                reduce [soundex "Robert" read system/options/modules]""")).isEqualTo("""
                ["R163" []]""");
    }

    @Test
    @DisplayName("a file of its name in the modules folder, an older copy or another's, is not run in its place")
    void ignoresAFileOfItsName() {
        answerTo("""
                write system/options/modules/soundex.reb {
                    Rebol [type: module name: soundex exports: [soundex]]
                    soundex: func [text] ["replaced"]
                }""");

        assertThat(answerTo("import 'soundex equal? {R163} soundex {Robert}")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("while a module the build does not carry is still found there")
    void findsAnothersModule() {
        answerTo("""
                write system/options/modules/greeting.reb {
                    Rebol [type: module name: greeting exports: [greeting-value]]
                    greeting-value: 42
                }""");

        assertThat(answerTo("import 'greeting greeting-value")).isEqualTo("42");
    }

    @Test
    @DisplayName("and a script's own version of one is imported by its file name")
    void importsAnotherVersionByItsFileName() {
        answerTo("""
                write %/data/mine.reb {
                    Rebol [type: module name: soundex exports: [soundex]]
                    soundex: func [text] [42]
                }""");

        assertThat(answerTo("import %/data/mine.reb soundex {Robert}")).isEqualTo("42");
    }

    @Test
    @DisplayName("one asked for in a version the build does not have is refused, not looked for elsewhere")
    void refusesAVersionItDoesNotHave() {
        assertThat(answerTo("""
                failure: try [import/version 'soundex 99.0.0]
                either error? failure ['refused] ['imported]""")).isEqualTo("refused");
    }

    @Test
    @DisplayName("and it needs no modules folder at all")
    void needsNoFolder() {
        Interpreter withoutFiles = AnInterpreter.create();
        String source = "import 'soundex equal? {R163} soundex {Robert}";
        withoutFiles.defineNewWordsIn(source);

        assertThat(withoutFiles.display(withoutFiles.run(source))).isEqualTo("#(true)");
    }
}
