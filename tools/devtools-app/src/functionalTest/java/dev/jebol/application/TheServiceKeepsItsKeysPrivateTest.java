package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheServiceKeepsItsKeysPrivateTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;
    private Path file;

    @BeforeEach
    void startService() {
        app = TheDevtoolsApp.copiedIntoOnTheWholeMachine(scratch).load("service.reb");
        file = scratch.resolve("data/service/connection.reb");
        assertThat(app.answerTo("service-socket/start")).isEqualTo("#(true)");
    }

    @AfterEach
    void stopService() {
        app.answerTo("if service-socket/server [service-socket/close-listener]");
    }

    @Test
    @DisplayName("the listener serves the address on disk until the owner's last message and removes the file")
    void servesUntilStopped() throws Exception {
        URI address = URI.create(app.answerTo("""
                details: make map! transcode read %data/service/connection.reb
                to url! ajoin ["ws://127.0.0.1:" details/port "/" details/owner]
                """));
        var heard = new CopyOnWriteArrayList<String>();
        var last = new CompletableFuture<String>();
        HttpClient http = HttpClient.newHttpClient();
        try {
            http.newWebSocketBuilder().buildAsync(address, new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean complete) {
                    heard.add(data.toString());
                    if (data.toString().startsWith("[service-stopped")) {
                        last.complete(data.toString());
                    }
                    return WebSocket.Listener.super.onText(socket, data, complete);
                }
            }).thenCompose(socket -> socket.sendText("[1 stop-service]", true));
            app.answerTo("service-socket/serve");
            assertThat(last.get(5, TimeUnit.SECONDS)).contains("stop-service was requested");
            assertThat(heard).endsWith("[1 succeeded]", last.join());
            assertThat(file).doesNotExist();
        } finally {
            http.shutdownNow();
        }
    }

    @Test
    @DisplayName("the private file names the actual port and two distinct keys that change with every service")
    void writesFreshKeys() {
        assertThat(app.answerTo("""
                details: make map! transcode read %data/service/connection.reb
                all [
                    details/port = query service-socket/server/extra/subport 'local-port
                    64 = length? details/owner
                    64 = length? details/llm
                    details/owner <> details/llm
                    service-socket/owner-path = join "/" details/owner
                    service-socket/viewer-path = join "/" details/llm
                ]
                """)).isEqualTo("#(true)");
        app.answerTo("service-socket/close-listener");
        assertThat(file).doesNotExist();
        assertThat(app.answerTo("""
                service-socket/start
                fresh: make map! transcode read %data/service/connection.reb
                all [fresh/owner <> details/owner fresh/llm <> details/llm]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a second service cannot replace the running service's connection file")
    void refusesASecondInstance() throws IOException {
        byte[] before = Files.readAllBytes(file);
        TheDevtoolsApp second = TheDevtoolsApp.copiedIntoOnTheWholeMachine(
                Files.createDirectory(scratch.resolve("other"))).load("service.reb");
        assertThat(second.answerTo("""
                own-folder: dirize clean-path %../data/
                all [string? service-socket/start none? service-socket/server]
                """)).isEqualTo("#(true)");
        assertThat(Files.readAllBytes(file)).isEqualTo(before);
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "the folder's access is expressed in POSIX permissions")
    @DisplayName("only the user can enter the connection folder")
    void limitsTheFolderToTheOwner() throws IOException {
        assertThat(Files.getPosixFilePermissions(file.getParent())).containsExactlyInAnyOrder(
                PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);
    }

    @Test
    @RunsOn(value = DESKTOP_WINDOWS, because = "access on Windows is expressed by the file's ACL")
    @DisplayName("the file grants access to the signed-in user alone")
    void limitsTheFileToTheOwner() throws IOException {
        var signedIn = file.getFileSystem().getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
        assertThat(Files.getOwner(file.getParent())).isEqualTo(signedIn);
        assertThat(Files.getFileAttributeView(file, AclFileAttributeView.class).getAcl())
                .filteredOn(entry -> entry.type() == AclEntryType.ALLOW)
                .extracting(entry -> entry.principal()).containsOnly(signedIn);
    }
}
