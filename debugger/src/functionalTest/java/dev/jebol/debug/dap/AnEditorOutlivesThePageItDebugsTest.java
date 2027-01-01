package dev.jebol.debug.dap;

import dev.jebol.debug.Debugger;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnEditorOutlivesThePageItDebugsTest {

    private static final String FILE = "/main.reb";
    private static final String COUNTING = """
            a: 1
            b: a + 1
            print b
            """;
    private static final String NO_PAGE = "the app is not open";
    private static final String ENDED = "The app has ended.";

    private final OneFile files = new OneFile(COUNTING);
    private final Debugger debuggerHere = new Debugger(files);
    private final RunElsewhere elsewhere = new RunElsewhere(debuggerHere);
    private final List<APage> pages = new ArrayList<>();
    private final List<String> askedOfApp = new ArrayList<>();
    private ConnectedEditors editors;
    private AnEditor editor;

    private final class AppElsewhere implements ConnectedEditors.RunningApp {

        @Override
        public void startAgain() {
            askedOfApp.add("start again");
        }

        @Override
        public void end() {
            askedOfApp.add("end");
        }

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            return elsewhere.describeRun(follower, List.of());
        }
    }

    private APage newPage() {
        APage page = new APage(elsewhere, files, FILE);
        pages.add(page);
        return page;
    }

    private record WireLine(Socket socket) implements ConnectedEditors.Line {

        @Override
        public InputStream arriving() throws IOException {
            return socket.getInputStream();
        }

        @Override
        public OutputStream leaving() throws IOException {
            return socket.getOutputStream();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    @BeforeEach
    void connect() throws Exception {
        editors = new ConnectedEditors(debuggerHere, files, elsewhere, new AppElsewhere(), askedOfApp::add);
        editor = connectEditor();
    }

    private AnEditor connectEditor() throws Exception {
        Wire wire = Wire.connect();
        editors.accept(new WireLine(wire.jebols()));
        return wire.editor();
    }

    @AfterEach
    void end() throws IOException {
        pages.forEach(APage::close);
        editor.vanish();
        editors.close();
    }

    private void attach(Integer... lines) {
        editor.initialize();
        editor.attach();
        editor.setBreakpoints(FILE, lines);
        editor.ask("configurationDone");
    }

    @Test
    @DisplayName("breakpoints set before any page is open are shown where they stand, and stop the page's script")
    void stopsFirstPage() throws Exception {
        editor.initialize();
        editor.attach();
        assertThat(editor.setBreakpoints(FILE, 2, 9)).isEqualTo("2, there is no code on this line or below it");
        editor.ask("configurationDone");

        APage page = newPage().open();

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");
        assertThat(editor.evaluate("a: a + 10")).isEqualTo("11");
        editor.ask("next");
        assertThat(editor.awaitStop()).isEqualTo("step main.reb:3");
        editor.ask("continue");
        assertThat(page.nextPrinted()).isEqualTo("12");
    }

    @Test
    @DisplayName("a page loaded again while its script is held has the breakpoints, moved with the code they stand on")
    void keepsBreakpoints() throws Exception {
        attach(2);
        APage before = newPage().open();
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");

        files.change("""
                a: 1

                ; two is no line of code any more
                b: a + 5
                print b
                """);
        before.vanish();
        editor.awaitWentOn();
        APage after = newPage().open();

        assertThat(editor.awaitMoved()).isEqualTo("first to 4");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:4");
        editor.ask("continue");
        assertThat(after.nextPrinted()).isEqualTo("6");
    }

    @Test
    @DisplayName("an editor that let its script go on is not told again that it did when the page goes")
    void isToldOnce() throws Exception {
        attach(2);
        APage before = newPage().open();
        editor.awaitStop();
        editor.ask("continue");
        assertThat(before.nextPrinted()).isEqualTo("2");
        assertThat(before.nextPrinted()).isEqualTo("over");

        before.vanish();
        newPage().open();
        editor.awaitStop();

        assertThat(editor.listArrivals()).doesNotContain("continued");
    }

    @Test
    @DisplayName("a breakpoint set or taken away while a page is open counts in it and in the next one")
    void changesBreakpoints() throws Exception {
        attach(2);
        APage before = newPage().open();
        editor.awaitStop();
        editor.setBreakpoints(FILE, 3);
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");

        before.vanish();
        editor.awaitWentOn();
        newPage().open();

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
    }

    @Test
    @DisplayName("an error stops the script of every page, once the editor has asked for that")
    void stopsAtErrors() throws Exception {
        files.change("a: 1 / 0");
        editor.initialize();
        editor.attach();
        editor.stopAtErrors("uncaught");
        editor.ask("configurationDone");

        APage before = newPage().open();
        assertThat(editor.awaitStop()).startsWith("exception");
        before.vanish();
        editor.awaitWentOn();
        newPage().open();

        assertThat(editor.awaitStop()).startsWith("exception");
    }

    @Test
    @DisplayName("while no page is open there is nothing to look at, and what was asked of a page that went is refused")
    void refusesWithoutPage() throws Exception {
        attach(2);
        assertThat(editor.refusalOf("stackTrace", Message.empty())).isEqualTo(NO_PAGE);
        assertThat(editor.refusalOf("pause", Message.empty())).isEqualTo(NO_PAGE);
        APage page = newPage().open();
        editor.awaitStop();

        CompletableFuture<Message> unanswered = editor.send("evaluate", Message.empty().with("expression", "forever []")
                .with("frameId", 1).with("context", "repl"));
        page.vanish();

        assertThat(unanswered.get().text("message")).contains(NO_PAGE);
        assertThat(editor.refusalOf("continue", Message.empty())).isEqualTo(NO_PAGE);
    }

    @Test
    @DisplayName("the page opened last is debugged, and the one before it runs on")
    void debugsTheLastPage() throws Exception {
        attach(2);
        APage first = newPage().open();
        editor.awaitStop();

        APage second = newPage().open();

        assertThat(first.nextPrinted()).isEqualTo("2");
        editor.awaitWentOn();
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");
        editor.ask("continue");
        assertThat(second.nextPrinted()).isEqualTo("2");
    }

    @Test
    @DisplayName("when the page opened last is closed, the one still open is debugged again, as a run of its own")
    void debugsAnEarlierPageAgain() throws Exception {
        files.change("wait none");
        attachToFollow();
        newPage().open();
        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        editor.awaitRunWaits();
        APage second = newPage().open();
        assertThat(editor.awaitRunBegan()).isEqualTo(2);
        editor.awaitRunWaits();

        second.vanish();

        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
        assertThat(editor.awaitRunBegan()).isEqualTo(3);
        editor.awaitRunWaits();
        assertThat(editor.checkFiles()).isEqualTo("run 3");
    }

    @Test
    @DisplayName("a breakpoint set while another page was debugged stops the earlier one once it is debugged again")
    void givesAnEarlierPageTheBreakpointsOfNow() throws Exception {
        files.change("""
                forever [
                    wait 0:00:00.01
                    a: 1
                ]
                """);
        attach();
        newPage().open();
        APage second = newPage().open();
        editor.setBreakpoints(FILE, 3);
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");

        second.vanish();

        editor.awaitWentOn();
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
    }

    @Test
    @DisplayName("an earlier page whose script ended while another was debugged says that it ended")
    void saysThatAnEarlierPageHasEnded() throws Exception {
        attachToFollow(2);
        APage first = newPage().open();
        editor.awaitRunBegan();
        editor.awaitStop();
        APage second = newPage().open();
        editor.awaitWentOn();
        editor.awaitRunBegan();
        assertThat(first.nextPrinted()).isEqualTo("2");
        assertThat(first.nextPrinted()).isEqualTo("over");
        editor.awaitStop();

        second.vanish();

        editor.awaitWentOn();
        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
        assertThat(editor.awaitRunBegan()).isEqualTo(3);
        assertThat(editor.awaitRunEnded()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("of several pages still open, the one opened last is debugged, and never one that has closed")
    void choosesTheLastPageStillOpen() throws Exception {
        files.change("wait none");
        attachToFollow();
        newPage().open();
        editor.awaitRunBegan();
        APage second = newPage().open();
        editor.awaitRunBegan();
        APage third = newPage().open();
        editor.awaitRunBegan();

        second.vanish();
        assertThat(editor.checkFiles()).isEqualTo("run 3");
        third.vanish();

        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
        assertThat(editor.awaitRunBegan()).isEqualTo(4);
        editor.awaitRunWaits();
        assertThat(editor.checkFiles()).isEqualTo("run 4");
    }

    @Test
    @DisplayName("an earlier page with the files from before the last save is not debugged again")
    void leavesOutAnEarlierPageWithOldFiles() throws Exception {
        files.change("wait none");
        attachToFollow();
        newPage().open();
        editor.awaitRunBegan();
        elsewhere.willStartAgain();
        APage second = newPage().open();
        assertThat(editor.awaitRunBegan()).isEqualTo(2);

        second.vanish();

        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
        assertThat(editor.checkFiles()).isEqualTo("run 2, not open: The app was closed.");
    }

    @Test
    @DisplayName("an editor whose connection is lost lets the page run on")
    void lostEditorLetsGo() throws Exception {
        attach(2);
        APage page = newPage().open();
        editor.awaitStop();

        editor.vanish();

        assertThat(page.nextPrinted()).isEqualTo("2");
        assertThat(page.nextPrinted()).isEqualTo("over");
    }

    @Test
    @DisplayName("the next editor finds none of the breakpoints of the one that left, and can end the app")
    void beginsAfresh() throws Exception {
        attach(2);
        editor.leave(false);
        editor = connectEditor();
        attach(3);

        APage page = newPage().open();

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
        editor.leave(true);
        assertThat(page.nextPrinted()).isEqualTo("told to end");
        assertThat(askedOfApp).containsExactly("end");
    }

    @Test
    @DisplayName("an app told to restart is started again here, whichever page is open")
    void startsAgain() throws Exception {
        attach();
        editor.ask("restart");
        editor.leave(false);
        editor.awaitConnectionEnded();

        assertThat(askedOfApp).containsExactly("start again");
    }

    private String attachToFollow(Integer... lines) {
        editor.initialize();
        editor.attach();
        editor.setBreakpoints(FILE, lines);
        String copy = editor.checkFiles();
        editor.ask("configurationDone");
        return copy;
    }

    @Test
    @DisplayName("an editor that asks which run has the files is told as a page begins, what it prints and how it ended")
    void followsPage() throws Exception {
        assertThat(attachToFollow()).isEqualTo("run 1, not open");

        newPage().open();

        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        assertThat(editor.awaitPrinted("2")).startsWith("2");
        assertThat(editor.awaitRunEnded()).isEqualTo(ENDED);
        assertThat(editor.checkFiles()).isEqualTo("run 1: " + ENDED);
    }

    @Test
    @DisplayName("once the app is to start again, the run that has the files is the one of the page that opens next")
    void namesTheRunToCome() throws Exception {
        attachToFollow(2);
        APage before = newPage().open();
        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        editor.awaitStop();
        assertThat(editor.checkFiles()).isEqualTo("run 1");

        elsewhere.willStartAgain();
        assertThat(editor.checkFiles()).isEqualTo("run 2");
        before.vanish();
        assertThat(editor.checkFiles()).isEqualTo("run 2, not open");
        newPage().open();

        editor.awaitWentOn();
        assertThat(editor.awaitRunBegan()).isEqualTo(2);
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");
        assertThat(editor.checkFiles()).isEqualTo("run 2");
    }

    @Test
    @DisplayName("a page given its files before the last save is not the run that has them, though it opens after it")
    void leavesOutAPageThatWasOvertaken() throws Exception {
        attachToFollow();
        elsewhere.willStartAgain();
        APage overtaken = newPage();
        elsewhere.willStartAgain();

        overtaken.open();
        assertThat(overtaken.nextPrinted()).isEqualTo("2");
        assertThat(overtaken.nextPrinted()).isEqualTo("over");
        assertThat(editor.checkFiles()).isEqualTo("run 1");
        newPage().open();

        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        assertThat(editor.awaitRunEnded()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a page that is closed with nothing changed has ended its run")
    void saysThePageWasClosed() throws Exception {
        attachToFollow(2);
        APage page = newPage().open();
        editor.awaitRunBegan();
        editor.awaitStop();

        page.vanish();

        editor.awaitWentOn();
        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
        assertThat(editor.checkFiles()).isEqualTo("run 1, not open: The app was closed.");
    }

    @Test
    @DisplayName("a page that stopped listening without a goodbye has ended its run, and is told apart from a closed one")
    void saysThePageWentAway() throws Exception {
        attachToFollow(2);
        APage page = newPage().open();
        editor.awaitRunBegan();
        editor.awaitStop();

        page.crash();

        editor.awaitWentOn();
        assertThat(editor.awaitRunEnded()).startsWith("The app's page went away without being closed.");
        assertThat(editor.checkFiles()).startsWith("run 1, not open: The app's page went away");
    }

    @Test
    @DisplayName("a page loaded again with nothing changed is a run of its own")
    void countsEachPage() throws Exception {
        attachToFollow();
        newPage().open();
        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        assertThat(editor.awaitRunEnded()).isEqualTo(ENDED);

        newPage().open();

        assertThat(editor.awaitRunBegan()).isEqualTo(2);
        assertThat(editor.awaitRunEnded()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a page whose script stops at an error says which, and that it ended so")
    void saysItsError() throws Exception {
        files.change("a: 1 / 0");
        attachToFollow();

        newPage().open();

        editor.awaitRunBegan();
        assertThat(editor.awaitRunEnded()).isEqualTo("The app stopped at an error.");
        assertThat(editor.everythingPrinted()).startsWith("** math error:").contains("zero");
    }

    @Test
    @DisplayName("a page that waits for something to happen says so to an editor that follows it")
    void saysItWaits() throws Exception {
        files.change("wait none");
        attachToFollow();

        newPage().open();

        editor.awaitRunBegan();
        editor.awaitRunWaits();
    }

    @Test
    @DisplayName("an editor that has not asked is told of no run, and what a page prints stays on the page")
    void tellsNobodyElse() throws Exception {
        attachToFollow();
        editor.leave(false);
        editor = connectEditor();
        attach(3);

        APage page = newPage().open();
        editor.awaitStop();
        editor.ask("continue");
        assertThat(page.nextPrinted()).isEqualTo("2");
        assertThat(page.nextPrinted()).isEqualTo("over");
        editor.ask("threads");

        assertThat(editor.listArrivals()).doesNotContain("runBegan", "runEnded", "runWaits");
        assertThat(editor.everythingPrinted()).isEmpty();
    }

    @Test
    @DisplayName("everything the editor is sent is numbered one after the other, whichever page it came from")
    void numbersOneAfterAnother() throws Exception {
        attach(2);
        APage before = newPage().open();
        editor.awaitStop();
        before.vanish();
        newPage().open();
        editor.awaitWentOn();
        editor.awaitStop();

        List<Integer> numbers = editor.listNumbers();
        for (int at = 0; at < numbers.size(); at++) {
            assertThat(numbers.get(at)).isEqualTo(at + 1);
        }
    }
}
