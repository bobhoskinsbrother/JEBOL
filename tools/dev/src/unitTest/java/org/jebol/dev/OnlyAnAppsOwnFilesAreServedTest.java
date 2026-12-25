package org.jebol.dev;

import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.jebol.testing.TestTarget.DESKTOP_MAC;

class OnlyAnAppsOwnFilesAreServedTest {

    @TempDir
    Path directory;

    private Path app;
    private ServedFolder served;

    @BeforeEach
    void makeApp() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        write("app/main.reb");
        write("app/pictures/a photo.png");
        write("app/.env");
        write("app/.git/config");
        write("app/upload.JKS");
        write("app/keys/release.p12");
        write("secret.txt");
        write("app-two/main.reb");
        served = ServedFolder.at(app);
    }

    private void write(String name) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, name);
    }

    private boolean isServed(String pathInUrl) {
        return served.locate(pathInUrl).filter(served::isServed).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/main.reb", "/pictures/a photo.png"})
    @DisplayName("a file in the folder is served, and one in a folder below it")
    void servesItsFiles(String path) {
        assertThat(isServed(path)).isTrue();
        assertThat(served.name(served.locate(path).orElseThrow())).isEqualTo(path.substring(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "", "/nothing.reb", "/pictures", "/pictures/", "/../secret.txt",
            "/pictures/../../secret.txt", "/../app-two/main.reb", "/pictures/../main.reb", "/./main.reb", "//main.reb",
            "/..\\secret.txt", "/pictures\\a photo.png", "/main.reb\0.txt"})
    @DisplayName("a folder, a path that climbs and one that names nothing are not")
    void refusesWhatIsNotAFileInIt(String path) {
        assertThat(isServed(path)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/.env", "/.git/config", "/upload.JKS", "/keys/release.p12"})
    @DisplayName("a file whose name or folder begins with a dot, and a signing key, are not there")
    void keepsSecretsBack(String path) {
        assertThat(isServed(path)).isFalse();
        assertThat(served.locate(path)).isEmpty();
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows makes a link only for an administrator")
    @DisplayName("a link is what it leads to: out of the folder or to a secret it is not there, inside it is")
    void followsLinksToWhatTheyAre() throws IOException {
        Files.createSymbolicLink(app.resolve("outside.txt"), directory.resolve("secret.txt"));
        Files.createSymbolicLink(app.resolve("settings.txt"), app.resolve(".env"));
        Files.createSymbolicLink(app.resolve("elsewhere"), directory.resolve("app-two"));
        Files.createSymbolicLink(app.resolve("start.reb"), app.resolve("main.reb"));

        assertThat(isServed("/outside.txt")).isFalse();
        assertThat(isServed("/settings.txt")).isFalse();
        assertThat(isServed("/elsewhere/main.reb")).isFalse();
        assertThat(isServed("/start.reb")).isTrue();
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows makes a link only for an administrator")
    @DisplayName("a folder that is itself reached by a link serves its files")
    void servesAFolderReachedByALink() throws IOException {
        Path link = Files.createSymbolicLink(directory.resolve("link"), app);

        served = ServedFolder.at(link);

        assertThat(isServed("/main.reb")).isTrue();
    }
}
