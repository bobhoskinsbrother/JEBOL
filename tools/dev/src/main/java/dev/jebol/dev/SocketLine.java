package dev.jebol.dev;

import dev.jebol.debug.dap.ConnectedEditors;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

record SocketLine(Socket socket) implements ConnectedEditors.Line {

    @Override
    public InputStream arriving() throws IOException {
        socket.setTcpNoDelay(true);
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
