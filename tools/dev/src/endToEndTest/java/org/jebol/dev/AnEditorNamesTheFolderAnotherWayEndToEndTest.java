package org.jebol.dev;

import org.jebol.debug.Debugger;
import org.jebol.debug.dap.AnEditor;
import org.jebol.debug.dap.EditorOnComputer;
import org.jebol.debug.dap.EditorsNames;
import org.jebol.debug.dap.OneEditorAtATime;
import org.jebol.debug.dap.RunElsewhere;
import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.jebol.testing.TestTarget.DESKTOP_MAC;

@Timeout(60)
@RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows lets only an administrator make a folder link")
class AnEditorNamesTheFolderAnotherWayEndToEndTest {

    @TempDir
    Path directory;

    private final HttpClient app = HttpClient.newHttpClient();
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private Path folder;
    private String asTheEditorNamesIt;
    private EditorsNames names;

    private record NothingToStart() implements OneEditorAtATime.RunningApp {

        @Override
        public void startAgain() {
        }

        @Override
        public void end() {
        }
    }

    @BeforeEach
    void linkTheFolder() throws IOException {
        folder = Files.createDirectory(directory.toRealPath().resolve("notes"));
        Files.writeString(folder.resolve("main.reb"), "Rebol []\nprint 1\n");
        asTheEditorNamesIt = Files.createSymbolicLink(directory.resolve("linked"), folder)
                .resolve("main.reb").toString();
        names = new EditorsNames(folder.toString(), new FolderOnThisMachine(folder)::findNameIn);
    }

    private static AnEditor connect(Socket connection) throws IOException {
        return new AnEditor(connection.getInputStream(), connection.getOutputStream());
    }

    private String describeStop(String request) {
        String asked = request.replaceAll(".*\"seq\":(\\d+).*", "$1");
        return """
                {"type":"response","request_seq":%s,"success":true,"command":"stackTrace","body":{"stackFrames":[\
                {"id":1,"name":"main.reb","line":2,"source":{"path":"%s"}}]}}"""
                .formatted(asked, folder.resolve("main.reb"));
    }

    @Test
    @DisplayName("an app on a page or in the simulator is told its file by the name it knows, and the editor by its own")
    void isDebuggedElsewhere() throws Exception {
        FilesOnThisMachine files = new FilesOnThisMachine(url -> Optional.empty());
        Debugger breakpoints = new Debugger(files);
        RunElsewhere run = new RunElsewhere(breakpoints, names);
        OneEditorAtATime editors =
                new OneEditorAtATime(breakpoints, files, run, new NothingToStart(), said::add);
        try (DevServer server = DevServer.serveSimulator(folder,
                Optional.of(new EditorsPages(run, List.of(folder.toString()))), 0);
             DebugPort port = DebugPort.open(0, editors, said::add);
             Socket connection = new Socket(InetAddress.getLoopbackAddress(), portIn(port.address()))) {
            AnEditor editor = connect(connection);
            editor.initialize();
            editor.attach();
            assertThat(editor.setBreakpoints(asTheEditorNamesIt, 2)).isEqualTo("2");
            editor.ask("configurationDone");
            String page = ask(server, "jebol-dev/debugged").lines().toList().get(0);

            try (BufferedReader events = listen(server, page)) {
                assertThat(readUntil(events, "setBreakpoints")).contains(folder.resolve("main.reb").toString())
                        .doesNotContain("linked");
                Thread answering = Thread.ofVirtual().start(() -> answerStackTrace(server, page, events));
                assertThat(editor.findPathOfNewestCall()).isEqualTo(asTheEditorNamesIt);
                answering.join();
            }
        }
    }

    private void answerStackTrace(DevServer server, String page, BufferedReader events) {
        try {
            HttpRequest answer = HttpRequest.newBuilder(editorsAddress(server, page))
                    .POST(HttpRequest.BodyPublishers.ofString(describeStop(readUntil(events, "stackTrace")))).build();
            app.send(answer, HttpResponse.BodyHandlers.discarding());
        } catch (IOException | InterruptedException lost) {
            throw new AssertionError(lost);
        }
    }

    private static int portIn(String address) {
        return Integer.parseInt(address.substring(address.lastIndexOf(':') + 1));
    }

    private static URI editorsAddress(DevServer server, String page) {
        return URI.create(server.address() + "jebol-dev/editor?page=" + page);
    }

    private String ask(DevServer server, String path) throws Exception {
        return app.send(HttpRequest.newBuilder(URI.create(server.address() + path)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    private BufferedReader listen(DevServer server, String page) throws Exception {
        InputStream events = app.send(HttpRequest.newBuilder(editorsAddress(server, page)).build(),
                HttpResponse.BodyHandlers.ofInputStream()).body();
        return new BufferedReader(new InputStreamReader(events, StandardCharsets.UTF_8));
    }

    private static String readUntil(BufferedReader events, String wanted) throws IOException {
        String line = events.readLine();
        while (!line.contains(wanted)) {
            line = events.readLine();
        }
        return line;
    }

    @Test
    @DisplayName("so is an app on a phone, whose debugger is reached through a port carried here")
    void isDebuggedOnAPhone() throws Exception {
        FilesOnThisMachine files = new FilesOnThisMachine(url -> Optional.empty());
        BlockingQueue<String> askedOfPhone = new LinkedBlockingQueue<>();
        NotedFiles onPhone = new NotedFiles(files, askedOfPhone);
        Debugger breakpoints = new Debugger(files);
        RunElsewhere run = new RunElsewhere(breakpoints, names);
        OneEditorAtATime editors =
                new OneEditorAtATime(breakpoints, files, run, new NothingToStart(), said::add);
        PhonesDebugger phone = new PhonesDebugger(run, List.of(folder.toString()), said::add);
        try (ServerSocket listening = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
             EditorOnComputer computer = new EditorOnComputer(new Debugger(onPhone), onPhone, () -> { }, said::add);
             DebugPort port = DebugPort.open(0, editors, said::add);
             Socket connection = new Socket(InetAddress.getLoopbackAddress(), portIn(port.address()))) {
            AnEditor editor = connect(connection);
            editor.initialize();
            editor.attach();
            assertThat(editor.setBreakpoints(asTheEditorNamesIt, 2)).isEqualTo("2");
            editor.ask("configurationDone");

            phone.connect(listening.getLocalPort());
            computer.accept(new SocketLine(listening.accept()));

            assertThat(askedOfPhone.take()).isEqualTo(folder.resolve("main.reb").toString());
            phone.close();
        }
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("an app on a phone that cannot be reached is said")
    void saysTheAppCannotBeReached() throws Exception {
        int closed;
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closed = taken.getLocalPort();
        }
        RunElsewhere run = new RunElsewhere(new Debugger(new FilesOnThisMachine(url -> Optional.empty())), names);

        new PhonesDebugger(run, List.of(), said::add).connect(closed);

        assertThat(said.take()).startsWith("The app cannot be reached for an editor: ");
    }

    @Test
    @DisplayName("a file outside the folder keeps the name the editor gave it, whether it is there or not")
    void leavesOtherFilesAlone() {
        FolderOnThisMachine here = new FolderOnThisMachine(folder);

        assertThat(here.findNameIn(directory.resolve("other.reb").toString())).isEmpty();
        assertThat(here.findNameIn("/no/such/folder/main.reb")).isEmpty();
        assertThat(here.findNameIn(asTheEditorNamesIt)).contains(directory.resolve("linked").toString());
        assertThat(here.findNameIn(directory.resolve("linked/gone/new.reb").toString()))
                .contains(directory.resolve("linked").toString());
    }
}
