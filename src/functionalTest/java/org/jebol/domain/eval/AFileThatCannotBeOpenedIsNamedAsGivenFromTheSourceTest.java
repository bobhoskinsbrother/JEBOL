package org.jebol.domain.eval;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AFileThatCannotBeOpenedIsNamedAsGivenFromTheSourceTest {

    @TempDir
    private Path folder;

    private String errorFrom(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(folder)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));
        return Molder.form(interpreter.run(String.format("""
                error: try [%s]
                mold/all/flat reduce [error/id error/arg1 error/arg2]""", source)).value());
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a file standing away from its head is named with its position, a folder without")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            read %nofile                | [cannot-open %nofile 3]
            read next %nofile           | [cannot-open #(file! "nofile" 2) 3]
            load next %nofile           | [cannot-open #(file! "nofile" 2) 3]
            write next %none/such/a "a" | [cannot-open #(file! "none/such/a" 2) 3]
            read next %nofolder/        | [cannot-open %ofolder/ 3]
            """)
    void nameWithPosition(String source, String expected) {
        assertThat(errorFrom(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a name with nothing in it is no file")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            read %""        | [read-error %"" 7]
            read tail %name | [read-error #(file! "name" 5) 7]
            write %"" "a"   | [cannot-open %"" 3]
            open %""        | [cannot-open %"" 3]
            """)
    void refuseEmptyName(String source, String expected) {
        assertThat(errorFrom(source)).isEqualTo(expected);
    }
}
