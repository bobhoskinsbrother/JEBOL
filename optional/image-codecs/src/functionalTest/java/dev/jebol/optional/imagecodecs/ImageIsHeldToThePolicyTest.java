package dev.jebol.optional.imagecodecs;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.LetsGoOfHeldFiles;
import dev.jebol.application.PlatformUnderTest;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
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
class ImageIsHeldToThePolicyTest {

    @TempDir
    Path root;

    @BeforeEach
    void makeFolder() throws IOException {
        Files.createDirectories(root.resolve("app"));
    }

    private Interpreter makeInterpreter(Bounds bounds) {
        return Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(LetsGoOfHeldFiles.rootFileSystem(root))
                        .withImages(PlatformUnderTest.current().images()),
                OutputPort.discard(),
                bounds);
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("IMAGE/SAVE and IMAGE/LOAD are refused outside the script's folder, where R3 checks neither")
    void refusedOutside() {
        Interpreter interpreter = makeInterpreter(
                Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));
        answerTo(interpreter, """
                cd %/app/
                image/save %../there.png make image! 2x2
                secure (compose [file throw (%/app/) allow])""");

        assertThat(answerTo(interpreter, """
                e: try [image/save %../img.png make image! 2x2] reduce [e/id e/arg1]"""))
                .isEqualTo("[security %/img.png]");
        assertThat(answerTo(interpreter, """
                e: try [image/load %../there.png] reduce [e/id e/arg1]"""))
                .isEqualTo("[security %/there.png]");
        assertThat(root.resolve("img.png")).doesNotExist();
    }

    @Test
    @DisplayName("and go ahead inside it")
    void allowedInside() {
        Interpreter interpreter = makeInterpreter(
                Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));

        assertThat(answerTo(interpreter, """
                cd %/app/
                secure (compose [file throw (%/app/) allow])
                image/save %img.png make image! 2x2
                loaded: image/load %img.png
                loaded/size""")).isEqualTo("2x2");
    }

    @Test
    @DisplayName("a host that grants no files has neither read nor written through IMAGE")
    void refusedWithoutTheGrant() {
        Interpreter interpreter = makeInterpreter(Bounds.standard());

        assertThat(answerTo(interpreter, """
                e: try [image/save %/img.png make image! 2x2] e/id""")).isEqualTo("no-service");
        assertThat(answerTo(interpreter, """
                e: try [image/load %/img.png] e/id""")).isEqualTo("no-service");
        assertThat(root.resolve("img.png")).doesNotExist();
    }
}
