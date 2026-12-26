package dev.jebol.extension.postgres;

import dev.jebol.domain.host.NetworkPort;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.net.SocketImpl;
import java.net.SocketTimeoutException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

final class HostSocket extends Socket {

    private static final int BUFFER_SIZE = 65_536;

    private static final int NO_LINGER = -1;

    private final HostRoute route;

    private final Object lock = new Object();

    private final Deque<byte[]> arrived = new ArrayDeque<>();

    private final InputStream input = new Arriving();

    private final OutputStream output = new StartupWithoutTimeZone(new Leaving());

    private int readFromFirst;

    private String address;

    private NetworkPort.Connection connection;

    private boolean connected;

    private boolean reading;

    private boolean writing;

    private boolean ended;

    private boolean closed;

    private String failure;

    private Runnable whenReadable;

    private volatile int readLimit;

    HostSocket(HostRoute route) throws SocketException {
        super((SocketImpl) null);
        this.route = route;
    }

    @Override
    public void connect(SocketAddress placeholder, int milliseconds) throws IOException {
        try {
            NetworkPort network = route.network();
            String name = network.asciiHostName(route.host())
                    .orElseThrow(() -> new IOException("no host of that name"));
            network.lookUp(name, new Answering());
            synchronized (lock) {
                await(() -> address != null, milliseconds);
            }
            NetworkPort.Connection made = network.connect(address, route.port(), new Happening());
            synchronized (lock) {
                connection = made;
                if (closed) {
                    made.close();
                }
                await(() -> connected, milliseconds);
            }
        } catch (NetworkPort.Refused refused) {
            route.rememberFailure(refused.getMessage());
            throw new IOException(refused.getMessage(), refused);
        } catch (IOException failed) {
            route.rememberFailure(failed.getMessage());
            throw failed;
        }
    }

    private void await(BooleanSupplier ready, int milliseconds) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milliseconds);
        while (!ready.getAsBoolean()) {
            if (closed) {
                throw new SocketException("the connection was closed");
            }
            if (failure != null) {
                throw new SocketException(failure);
            }
            try {
                if (milliseconds == 0) {
                    lock.wait();
                } else {
                    long left = deadline - System.nanoTime();
                    if (left <= 0) {
                        throw new SocketTimeoutException("nothing arrived in time");
                    }
                    TimeUnit.NANOSECONDS.timedWait(lock, left);
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }
        }
    }

    private void change(Runnable happened) {
        synchronized (lock) {
            happened.run();
            lock.notifyAll();
            tellWhenReadable();
        }
    }

    void whenReadable(Runnable wanted) {
        synchronized (lock) {
            whenReadable = wanted;
            tellWhenReadable();
            if (whenReadable != null) {
                startReading();
            }
        }
    }

    void forgetWhenReadable() {
        synchronized (lock) {
            whenReadable = null;
        }
    }

    private void tellWhenReadable() {
        if (whenReadable != null && (!arrived.isEmpty() || ended || failure != null || closed)) {
            Runnable told = whenReadable;
            whenReadable = null;
            told.run();
        }
    }

    private void startReading() {
        if (arrived.isEmpty() && !ended && !reading && !closed && failure == null) {
            reading = true;
            connection.read();
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (!closed) {
                closed = true;
                if (connection != null) {
                    connection.close();
                }
                lock.notifyAll();
            }
        }
        route.forget(this);
    }

    @Override
    public InputStream getInputStream() {
        return input;
    }

    @Override
    public OutputStream getOutputStream() {
        return output;
    }

    @Override
    public boolean isConnected() {
        synchronized (lock) {
            return connected;
        }
    }

    @Override
    public boolean isClosed() {
        synchronized (lock) {
            return closed;
        }
    }

    @Override
    public InetAddress getInetAddress() {
        return InetAddress.getLoopbackAddress();
    }

    @Override
    public int getPort() {
        return route.port();
    }

    @Override
    public void setSoTimeout(int milliseconds) {
        readLimit = milliseconds;
    }

    @Override
    public int getSoTimeout() {
        return readLimit;
    }

    @Override
    public void setTcpNoDelay(boolean wanted) {
    }

    @Override
    public boolean getTcpNoDelay() {
        return true;
    }

    @Override
    public void setKeepAlive(boolean wanted) {
    }

    @Override
    public boolean getKeepAlive() {
        return false;
    }

    @Override
    public void setSoLinger(boolean wanted, int seconds) {
    }

    @Override
    public int getSoLinger() {
        return NO_LINGER;
    }

    @Override
    public void setSendBufferSize(int size) {
    }

    @Override
    public int getSendBufferSize() {
        return BUFFER_SIZE;
    }

    @Override
    public void setReceiveBufferSize(int size) {
    }

    @Override
    public int getReceiveBufferSize() {
        return BUFFER_SIZE;
    }

    @Override
    public void shutdownInput() {
    }

    @Override
    public void shutdownOutput() {
    }

    @Override
    public boolean isInputShutdown() {
        return false;
    }

    @Override
    public boolean isOutputShutdown() {
        return false;
    }

    @Override
    public String toString() {
        return route.host() + ":" + route.port();
    }

    private final class Answering implements NetworkPort.Lookup {

        @Override
        public void found(String ipv4Address) {
            change(() -> address = ipv4Address);
        }

        @Override
        public void missing(String why) {
            change(() -> failure = why);
        }
    }

    private final class Happening implements NetworkPort.ConnectionEvents {

        @Override
        public void connected() {
            change(() -> connected = true);
        }

        @Override
        public void arrived(byte[] bytes) {
            change(() -> {
                arrived.add(bytes);
                reading = false;
            });
        }

        @Override
        public void wrote() {
            change(() -> writing = false);
        }

        @Override
        public void closed() {
            change(() -> ended = true);
        }

        @Override
        public void failed(String why) {
            change(() -> failure = why);
        }
    }

    private final class Arriving extends InputStream {

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(one[0]);
        }

        @Override
        public int read(byte[] into, int from, int count) throws IOException {
            if (count == 0) {
                return 0;
            }
            synchronized (lock) {
                startReading();
                await(() -> !arrived.isEmpty() || ended, readLimit);
                if (arrived.isEmpty()) {
                    return -1;
                }
                byte[] first = arrived.getFirst();
                int taken = Math.min(count, first.length - readFromFirst);
                System.arraycopy(first, readFromFirst, into, from, taken);
                readFromFirst += taken;
                if (readFromFirst == first.length) {
                    arrived.removeFirst();
                    readFromFirst = 0;
                }
                return taken;
            }
        }

        @Override
        public int available() {
            synchronized (lock) {
                return arrived.isEmpty() ? 0 : arrived.getFirst().length - readFromFirst;
            }
        }

        @Override
        public void close() {
            HostSocket.this.close();
        }
    }

    private final class Leaving extends OutputStream {

        @Override
        public void write(int octet) throws IOException {
            write(new byte[]{(byte) octet}, 0, 1);
        }

        @Override
        public void write(byte[] octets, int from, int count) throws IOException {
            if (count == 0) {
                return;
            }
            synchronized (lock) {
                await(() -> !writing, 0);
                if (closed) {
                    throw new SocketException("the connection was closed");
                }
                writing = true;
                connection.write(Arrays.copyOfRange(octets, from, from + count));
                await(() -> !writing, 0);
            }
        }

        @Override
        public void close() {
            HostSocket.this.close();
        }
    }
}
