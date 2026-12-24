package org.jebol.android.debugging;

import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import org.jebol.android.AppDebugger;
import org.jebol.application.Extension;
import org.jebol.application.Interpreter;
import org.jebol.debug.Debugger;
import org.jebol.debug.FilesOfAppElsewhere;
import org.jebol.debug.dap.OneEditorAtATime;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Set;

public final class DebuggerOnPhone implements AppDebugger {

    private static final String SOCKET_START = "jebol-debug-";
    private static final int ROOT = 0;
    private static final int SHELL = 2000;
    private static final Set<Integer> USERS_ADB_RUNS_AS = Set.of(ROOT, SHELL);

    private final DebuggedActivity activity;
    private final Debugger debugger;
    private final OneEditorAtATime editors;
    private final LocalServerSocket listening;
    private final Thread accepting = new Thread(this::acceptEditors, "jebol-debug-socket");
    private volatile boolean isClosed;

    private DebuggerOnPhone(DebuggedActivity activity) throws IOException {
        this.activity = activity;
        FilesOfAppElsewhere files = new FilesOfAppElsewhere(activity.namesOfFolderOnComputer(), activity::readText);
        this.debugger = new Debugger(files);
        this.editors = new OneEditorAtATime(debugger, files, new AppOnThisPhone(activity), activity::say);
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
    public void watch(Interpreter interpreter) {
        debugger.watch(interpreter);
    }

    private void acceptEditors() {
        try {
            while (true) {
                accept(listening.accept());
            }
        } catch (IOException closed) {
            if (!isClosed) {
                activity.say("No editor can connect any more: " + closed.getMessage());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private void accept(LocalSocket socket) throws IOException, InterruptedException {
        if (isFromAdb(socket)) {
            editors.accept(new SocketLine(socket));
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
        editors.close();
        try {
            Os.shutdown(listening.getFileDescriptor(), OsConstants.SHUT_RDWR);
            listening.close();
        } catch (ErrnoException | IOException unclosed) {
            activity.say("The debugger's socket was not closed: " + unclosed.getMessage());
        }
        accepting.interrupt();
        awaitEndOfAccepting();
    }

    private void awaitEndOfAccepting() {
        try {
            accepting.join();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class AppOnThisPhone implements OneEditorAtATime.RunningApp {

        private final DebuggedActivity activity;

        private AppOnThisPhone(DebuggedActivity activity) {
            this.activity = activity;
        }

        @Override
        public void startAgain() {
            activity.startAgain();
        }

        @Override
        public void end() {
            activity.end();
        }
    }

    private static final class SocketLine implements OneEditorAtATime.Line {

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
            socket.close();
        }
    }
}
