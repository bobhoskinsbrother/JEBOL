package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "the Android app carries the image codecs, so what is missing without them shows only in the core's own run")
class ImageCodecsAreAbsentFromTheCoreFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg", "gif", "bmp", "qoi", "dds", "tiff"})
    @DisplayName("decoding with an image codec raises no-codec, as R3's Core product does")
    void refusesDecoding(String codec) {
        assertThat(answerTo("e: try [decode '" + codec + " #{00}] reduce [e/id e/arg1]"))
                .isEqualTo("[no-codec " + codec + "]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg", "gif", "bmp", "qoi", "dds", "tiff"})
    @DisplayName("and so does encoding with one")
    void refusesEncoding(String codec) {
        assertThat(answerTo("e: try [encode '" + codec + " make image! 1x1] reduce [e/id e/arg1]"))
                .isEqualTo("[no-codec " + codec + "]");
    }

    @Test
    @DisplayName("IMAGE has no value, and the catalogue of natives leaves it out")
    void leavesOutTheNative() {
        assertThat(answerTo("e: try [image] reduce [e/id e/arg1 find system/catalog/natives 'image]"))
                .isEqualTo("[no-value image _]");
    }

    @Test
    @DisplayName("no image suffix is listed among the file types")
    void listsNoImageSuffix() {
        assertThat(answerTo("""
                collect [foreach suffix [%.png %.jpg %.jpeg %.gif %.bmp %.qoi] [
                    if find system/catalog/file-types suffix [keep suffix]
                ]]""")).isEqualTo("[]");
    }

    @Test
    @DisplayName("LOAD reads a picture's file as REBOL, and SAVE writes the picture as text")
    void treatsAPictureFileAsText(@TempDir Path directory) throws IOException {
        Files.copy(CarriedFixtures.file("rebol-suite/units/files/r3.png"), directory.resolve("r3.png"));
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(directory)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES));
        String source = """
                e: try [load %r3.png]
                save %out.png make image! 1x1
                reduce [e/type e/id read/part %out.png 8]""";
        interpreter.defineNewWordsIn(source);

        assertThat(interpreter.display(interpreter.run(source)))
                .isEqualTo("[Script invalid-chars #{6D616B6520696D61}]");
    }

    @Test
    @DisplayName("the module table does not offer image-ext")
    void leavesOutTheModule() {
        assertThat(answerTo("find words-of system/modules 'image-ext")).isEqualTo("_");
    }
}
