package dev.jebol.domain.host;

public interface WebSocketPort {

    Connection connect(String address, Events events);

    interface Connection {
        boolean isOpen();
        void send(String text);
        void send(byte[] binary);
        void close();
    }

    interface Events {
        void connected();
        void textArrived(String text);
        void binaryArrived(byte[] binary);
        void closed();
        void refused(String reason);
    }
}
