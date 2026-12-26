package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AFileFromAScriptsUrlIsTheNetRulesToJudgeTest {

    private static final String AT_URL = "https://a.test/app/";
    private static final Map<String, String> SERVED = Map.of(
            AT_URL + "words.txt", "served",
            AT_URL + "part.reb", "Rebol [] 42",
            AT_URL + "both.txt", "served too");

    private final MemoryFiles here = new MemoryFiles();
    private Interpreter interpreter;

    @BeforeEach
    void startInWork() {
        here.makeDirectory("/work/", true);
        here.changeDirectory("/work/");
        here.write("/work/mine.txt", bytes("mine"));
        here.write("/work/both.txt", bytes("mine too"));
        FilesBesideUrlScript files = new FilesBesideUrlScript(
                here, new FilesBesideUrlScript.Place(AT_URL + "main.reb", "/work/"));
        interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withFiles(files), OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));
        files.fetchThrough(url -> Optional.ofNullable(SERVED.get(url)).map(AFileFromAScriptsUrlIsTheNetRulesToJudgeTest::bytes));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private String answer(String source) {
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{served} = read/string %words.txt",
            "42 = do %part.reb",
            "{42} = form load %part.reb",
            "{served} = to string! read open/read %words.txt",
            "6 = size? %words.txt",
    })
    @DisplayName("SECURE's file rule is not asked about reading a file the script's url served")
    void letsAServedFileBeRead(String reading) {
        assertThat(answer("secure [file throw] " + reading)).isEqualTo("#(true)");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "read %mine.txt",
            "read %both.txt",
            "read %/work/mine.txt",
            "read %not-there.txt",
            "write %words.txt {changed}",
            "write/append %words.txt {more}",
            "open/write %words.txt",
            "write %new.txt {new}",
            "delete %mine.txt",
            "rename %mine.txt %yours.txt",
            "read %./",
    })
    @DisplayName("it is asked about this machine's own files, and about every write")
    void judgesThisMachinesFiles(String touching) {
        assertThat(answer("secure [file throw] e: try [" + touching + "] e/id")).isEqualTo("security");
        assertThat(here.readBytes("/work/mine.txt")).isEqualTo(bytes("mine"));
        assertThat(here.listFileNames("/work/")).containsExactlyInAnyOrder("mine.txt", "both.txt");
    }

    @Test
    @DisplayName("the net rule judges the fetch")
    void asksTheNetRule() {
        FilesBesideUrlScript files = new FilesBesideUrlScript(
                here, new FilesBesideUrlScript.Place("https://127.0.0.1:1/app/main.reb", "/work/"));
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(AnInterpreter.socket()).withFiles(files), OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES).grant(HostService.NETWORK).grant(HostService.CERTIFICATES));

        assertThat(answer("secure [net throw] e: try [read %words.txt] reduce [e/id e/arg1]"))
                .isEqualTo("[security tcp://127.0.0.1:1]");
    }
}
