package org.jebol.optional.imagecodecs;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.LetsGoOfHeldFiles;
import org.jebol.application.PlatformUnderTest;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(LetsGoOfHeldFiles.class)
class ImageSaveIsNotCheckedByThePolicyFromTheSourceTest {

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("IMAGE/SAVE writes outside the script's folder, where WRITE is refused, as in R3")
    void writesWhereWriteIsRefused(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("app"));
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(LetsGoOfHeldFiles.rootFileSystem(root))
                        .withImages(PlatformUnderTest.current().images()),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));

        assertThat(answerTo(interpreter, """
                cd %/app/
                secure [file throw]
                e: try [write %../text.txt {t}]
                image/save %../img.png make image! 2x2
                e/id""")).isEqualTo("security");
        assertThat(root.resolve("text.txt")).doesNotExist();
        assertThat(root.resolve("img.png")).exists();
    }
}
