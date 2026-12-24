package org.jebol.dev;

import org.jebol.debug.dap.EditorsNames;
import org.jebol.debug.dap.MessageStream;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.function.Consumer;

final class DebugRelay implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int WAITING_TO_CONNECT = 5;

    private final ServerSocket listening;
    private final EditorsNames names;
    private final Consumer<String> say;

    private interface Carrying {

        void run() throws IOException;
    }

    private DebugRelay(ServerSocket listening, EditorsNames names, Consumer<String> say) {
        this.listening = listening;
        this.names = names;
        this.say = say;
    }

    static DebugRelay open(int port, EditorsNames names, Consumer<String> say) throws IOException {
        return new DebugRelay(
                new ServerSocket(port, WAITING_TO_CONNECT, InetAddress.getByAddress(LOOPBACK)), names, say);
    }

    int port() {
        return listening.getLocalPort();
    }

    void passTo(int appsPort) {
        Thread.ofPlatform().daemon().name("jebol-debug-relay").start(() -> acceptEditors(appsPort));
    }

    private void acceptEditors(int appsPort) {
        try {
            while (true) {
                connect(listening.accept(), appsPort);
            }
        } catch (IOException closed) {
            if (!listening.isClosed()) {
                say.accept("No editor can connect any more: " + closed.getMessage());
            }
        }
    }

    private void connect(Socket editor, int appsPort) throws IOException {
        try {
            Socket app = new Socket(InetAddress.getByAddress(LOOPBACK), appsPort);
            editor.setTcpNoDelay(true);
            app.setTcpNoDelay(true);
            MessageStream ofEditor = new MessageStream(editor.getInputStream(), editor.getOutputStream());
            MessageStream ofApp = new MessageStream(app.getInputStream(), app.getOutputStream());
            carry(editor, app, () -> names.passOnRequests(ofEditor, ofApp));
            carry(editor, app, () -> names.passOnAnswers(ofApp, ofEditor));
        } catch (IOException unreachable) {
            editor.close();
            say.accept("The app cannot be reached for an editor: " + unreachable.getMessage());
        }
    }

    private static void carry(Socket editor, Socket app, Carrying messages) {
        Thread.ofPlatform().daemon().name("jebol-debug-relay-messages").start(() -> {
            try (editor; app) {
                messages.run();
            } catch (IOException theOtherSideHasClosedBoth) {
            }
        });
    }

    @Override
    public void close() throws IOException {
        listening.close();
    }
}
