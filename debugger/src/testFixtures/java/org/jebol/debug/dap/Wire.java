package org.jebol.debug.dap;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

public record Wire(Socket editors, Socket jebols) {

    public static Wire connect() throws IOException {
        try (ServerSocket meeting = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Socket editors = new Socket(meeting.getInetAddress(), meeting.getLocalPort());
            return new Wire(editors, meeting.accept());
        }
    }

    public AnEditor editor() throws IOException {
        return new AnEditor(editors.getInputStream(), editors.getOutputStream());
    }
}
