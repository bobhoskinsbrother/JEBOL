package dev.jebol.devtools;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AWindowsCommandIsUndoneByItsInstallerTest {

    private static final Path FRAGMENT = Path.of(System.getProperty("jebol.templates"), "windows-command/os-condition.wxf");

    @TempDir
    Path directory;

    private AppDeclaration declaration;
    private Document fragment;

    @BeforeEach
    void fillTheFragment() throws Exception {
        declaration = ((AppReb.Declared) AppReb.read(ATestApp.completeIn(directory)
                .withAppReb(ATestApp.COMPLETE_APP_REB.replace("Example Ltd", "Example & Sons")).directory())).declaration();
        Path filled = directory.resolve("filled.wxf");
        FilledFiles.fill(FRAGMENT, filled, Placeholders.of(declaration));
        fragment = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(filled.toFile());
    }

    private Element only(String tag) {
        assertThat(fragment.getElementsByTagName(tag).getLength()).isEqualTo(1);
        return (Element) fragment.getElementsByTagName(tag).item(0);
    }

    @Test
    @DisplayName("its folder is added to the end of the user's own path, and taken away again with the command")
    void isOnTheUsersPath() {
        Element path = only("Environment");

        assertThat(path.getAttribute("Name")).isEqualTo("PATH");
        assertThat(path.getAttribute("Value")).isEqualTo("[INSTALLDIR]");
        assertThat(path.getAttribute("Part")).isEqualTo("last");
        assertThat(path.getAttribute("System")).isEqualTo("no");
        assertThat(path.getAttribute("Permanent")).isEqualTo("no");
    }

    @Test
    @DisplayName("removing it removes the two names the app registers with Windows to show a notification")
    void isNoLongerRegistered() {
        var removed = fragment.getElementsByTagName("RemoveRegistryKey");

        assertThat(removed.getLength()).isEqualTo(2);
        assertThat(((Element) removed.item(0)).getAttribute("Key"))
                .isEqualTo("Software\\Classes\\AppUserModelId\\com.example.notes");
        assertThat(((Element) removed.item(1)).getAttribute("Key"))
                .isEqualTo("Software\\Classes\\CLSID\\" + PackageWindows.toastActivator(declaration));
        for (int each = 0; each < removed.getLength(); each++) {
            assertThat(((Element) removed.item(each)).getAttribute("Action")).isEqualTo("removeOnUninstall");
        }
    }

    @Test
    @DisplayName("a publisher with an ampersand is written as XML")
    void isWellFormed() {
        assertThat(only("RegistryValue").getAttribute("Key")).isEqualTo("Software\\Example & Sons\\Notes");
    }
}
