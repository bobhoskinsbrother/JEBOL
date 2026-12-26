package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AWindowsServiceIsRegisteredByItsInstallerTest {

    private static final char QUOTE = '"';
    private static final Path FRAGMENT = Path.of(System.getProperty("jebol.templates"), "windows-service/os-condition.wxf");

    @Test
    @DisplayName("the service installer's fragment is well-formed XML")
    void isWellFormed() throws Exception {
        Document read = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(FRAGMENT.toFile());

        assertThat(read.getElementsByTagName("CustomAction").getLength()).isEqualTo(4);
    }

    @Test
    @DisplayName("installing creates and starts the service with Windows' own sc.exe, named for the identity, and removing stops and deletes it")
    void registersWithScExe() throws Exception {
        String fragment = Files.readString(FRAGMENT);

        assertThat(fragment)
                .contains("sc.exe&quot; create ${jebol.identity}")
                .contains("start= auto")
                .contains("sc.exe&quot; start ${jebol.identity}")
                .contains("sc.exe&quot; stop ${jebol.identity}")
                .contains("sc.exe&quot; delete ${jebol.identity}")
                .contains("Impersonate=" + QUOTE + "no" + QUOTE);
    }
}
