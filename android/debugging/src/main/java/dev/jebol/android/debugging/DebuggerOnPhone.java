package dev.jebol.android.debugging;

import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import dev.jebol.android.AppDebugger;
import dev.jebol.application.Extension;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.FilesOfAppElsewhere;
import dev.jebol.debug.dap.EditorOnComputer;
import dev.jebol.debug.dap.ConnectedEditors;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Set;

public final class DebuggerOnPhone implements AppDebugger {

    private static final String SOCKET_START = "jebol-debug-";
    private static final Duration LONGEST_WAIT_FOR_COMPUTER = Duration.ofSeconds(5);
    private static final int ROOT = 0;
    private static final int SHELL = 2000;
    private static final Set<Integer> USERS_ADB_RUNS_AS = Set.of(ROOT, SHELL);

    private final DebuggedActivity activity;
    private final Debugger debugger;
    private final EditorOnComputer computer;
    private final LocalServerSocket listening;
    private final Thread accepting = new Thread(this::acceptComputers, "jebol-debug-socket");
    private volatile boolean isClosed;

    private DebuggerOnPhone(DebuggedActivity activity) throws IOException {
        this.activity = activity;
        FilesOfAppElsewhere files = new FilesOfAppElsewhere(activity.namesOfFolderOnComputer(), activity::readText);
        this.debugger = new Debugger(files);
        this.computer = new EditorOnComputer(debugger, files, activity::end, activity::say);
        this.listening = new LocalServerSocket(SOCKET_START + activity.identity());
        accepting.setDaemon(true);
        accepting.start();
    }

    public static final class Maker implements AppDebugger.Maker {

        @Override
        public AppDebugger make(DebuggedActivity activity) throws IOException {
            return new DebuggerOnPhone(activity);
        }
    }

    @Override
    public Extension breakpointWord() {
        return debugger.breakpointWord();
    }

    @Override
    public void runBegins(Interpreter interpreter, int start) {
        debugger.watch(interpreter);
        computer.awaitSetUp(LONGEST_WAIT_FOR_COMPUTER);
        computer.runBegan(start);
    }

    @Override
    public void runPrinted(String text) {
        computer.runPrinted(text);
    }

    @Override
    public void runEnded(ScriptOutcome outcome) {
        computer.runEnded(outcome);
    }

    private void acceptComputers() {
        try {
            while (true) {
                accept(listening.accept());
            }
        } catch (IOException closed) {
            if (!isClosed) {
                activity.say("No editor can connect any more: " + closed.getMessage());
            }
        }
    }

    private void accept(LocalSocket socket) throws IOException {
        if (isFromAdb(socket)) {
            computer.accept(new SocketLine(socket));
        } else {
            socket.close();
        }
    }

    private static boolean isFromAdb(LocalSocket socket) {
        try {
            return USERS_ADB_RUNS_AS.contains(socket.getPeerCredentials().getUid());
        } catch (IOException alreadyGone) {
            return false;
        }
    }

    @Override
    public void close() {
        isClosed = true;
        try {
            Os.shutdown(listening.getFileDescriptor(), OsConstants.SHUT_RDWR);
            listening.close();
        } catch (ErrnoException | IOException unclosed) {
            activity.say("The debugger's socket was not closed: " + unclosed.getMessage());
        }
        accepting.interrupt();
        awaitEndOfAccepting();
        computer.close();
    }

    private void awaitEndOfAccepting() {
        try {
            accepting.join();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class SocketLine implements ConnectedEditors.Line {

        private final LocalSocket socket;

        private SocketLine(LocalSocket socket) {
            this.socket = socket;
        }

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
            try {
                socket.shutdownInput();
            } catch (IOException shutAlready) {
            } finally {
                socket.close();
            }
        }
    }
}
