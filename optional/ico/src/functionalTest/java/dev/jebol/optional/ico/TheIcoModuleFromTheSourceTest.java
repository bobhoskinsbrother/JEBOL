package dev.jebol.optional.ico;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.CarriedFixtures;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheIcoModuleFromTheSourceTest {

    private static final Path PNG_ICONS = CarriedFixtures.directory("rebol-suite/units/files/ico");

    private static String answerTo(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(PNG_ICONS)),
                OutputPort.discard(),
                AnInterpreter.stretchForThePlatform(Bounds.standard().grant(HostService.FILES)));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the codec appears once the module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("""
                before: none? find codecs 'ico
                import 'ico
                reduce [before object? codecs/ico]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("two PNG files encode to the icon R3 writes, byte for byte")
    void encodesPngFiles() {
        assertThat(answerTo("""
                import 'ico
                icon: encode 'ico [%icon_16.png %icon_32.png]
                reduce [
                    length? icon
                    #{C33DF23E05C56E2F28FA481F04A0E294} = checksum icon 'md5
                    codecs/ico/identify icon
                ]""")).isEqualTo("[348 #(true) #(true)]");
    }

    @Test
    @DisplayName("and that icon decodes to each picture's width, depth and the PNG it was made from")
    void decodesToThePictures() {
        assertThat(answerTo("""
                import 'ico
                pictures: decode 'ico encode 'ico [%icon_16.png %icon_32.png]
                reduce [
                    pictures/1/1 pictures/1/2 pictures/1/3 = read %icon_16.png
                    pictures/2/1 pictures/2/2 pictures/2/3 = read %icon_32.png
                ]""")).isEqualTo("[16 32 #(true) 32 32 #(true)]");
    }
}
