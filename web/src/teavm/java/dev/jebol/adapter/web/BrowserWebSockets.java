package dev.jebol.adapter.web;

import dev.jebol.domain.host.WebSocketPort;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.typedarrays.Int8Array;

final class BrowserWebSockets implements WebSocketPort {

    @Override
    public Connection connect(String address, Events events) {
        JSObject socket = openSocket(address, (kind, text, bytes) -> {
            switch (kind) {
                case "open" -> events.connected();
                case "text" -> events.textArrived(text);
                case "binary" -> events.binaryArrived(octets(bytes));
                case "close" -> events.closed();
                case "error" -> events.refused(text);
            }
        });
        if (socket == null) {
            throw new IllegalArgumentException("The browser could not open this WebSocket address.");
        }
        return new BrowserConnection(socket);
    }

    private static byte[] octets(Int8Array array) {
        byte[] bytes = new byte[array.getLength()];
        for (int at = 0; at < bytes.length; at++) {
            bytes[at] = array.get(at);
        }
        return bytes;
    }

    private record BrowserConnection(JSObject socket) implements Connection {
        @Override
        public boolean isOpen() {
            return socketIsOpen(socket);
        }

        @Override
        public void send(String text) {
            sendText(socket, text);
        }

        @Override
        public void send(byte[] binary) {
            Int8Array data = new Int8Array(binary.length);
            for (int at = 0; at < binary.length; at++) {
                data.set(at, binary[at]);
            }
            sendBinary(socket, data);
        }

        @Override
        public void close() {
            closeSocket(socket);
        }
    }

    @JSFunctor
    interface HearSocket extends JSObject {
        void hear(String kind, String text, Int8Array binary);
    }

    @JSBody(params = {"address", "hear"}, script = """
            var socket;
            try {
                socket = new WebSocket(address);
            } catch (failure) {
                return null;
            }
            socket.binaryType = 'arraybuffer';
            socket.onopen = function () { hear('open', '', null); };
            socket.onmessage = function (message) {
                if (typeof message.data === 'string') {
                    hear('text', message.data, null);
                } else {
                    hear('binary', '', new Int8Array(message.data));
                }
            };
            socket.onclose = function () { hear('close', '', null); };
            socket.onerror = function () { hear('error', 'The browser reported a WebSocket error.', null); };
            return socket;
            """)
    private static native JSObject openSocket(String address, HearSocket hear);

    @JSBody(params = "socket", script = "return socket.readyState === WebSocket.OPEN;")
    private static native boolean socketIsOpen(JSObject socket);

    @JSBody(params = {"socket", "text"}, script = "socket.send(text);")
    private static native void sendText(JSObject socket, String text);

    @JSBody(params = {"socket", "data"}, script = "socket.send(data);")
    private static native void sendBinary(JSObject socket, Int8Array data);

    @JSBody(params = "socket", script = """
            socket.onopen = socket.onmessage = socket.onclose = socket.onerror = null;
            socket.close();
            """)
    private static native void closeSocket(JSObject socket);
}
