package org.jebol.adapter.dbus;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class APrivateSessionBus implements AutoCloseable {

    private static final String CONFIGURATION_WITH_NO_SERVICES = """
            <!DOCTYPE busconfig PUBLIC "-//freedesktop//DTD D-Bus Bus Configuration 1.0//EN"
             "http://www.freedesktop.org/standards/dbus/1.0/busconfig.dtd">
            <busconfig>
              <type>session</type>
              <listen>unix:path=@SOCKET@</listen>
              <auth>EXTERNAL</auth>
              <policy context="default">
                <allow send_destination="*" eavesdrop="true"/>
                <allow eavesdrop="true"/>
                <allow own="*"/>
              </policy>
            </busconfig>
            """;

    private final Process daemon;
    private final Path folder;
    private final String address;
    private final List<DBusConnection> opened = new ArrayList<>();

    private APrivateSessionBus(Process daemon, Path folder, String address) {
        this.daemon = daemon;
        this.folder = folder;
        this.address = address;
    }

    public static APrivateSessionBus start() {
        try {
            Path folder = Files.createTempDirectory(Path.of("/tmp"), "jebol-bus");
            Path configuration = Files.writeString(folder.resolve("bus.conf"), CONFIGURATION_WITH_NO_SERVICES
                    .replace("@SOCKET@", folder.resolve("bus").toString()));
            Process daemon = new ProcessBuilder("dbus-daemon", "--config-file=" + configuration, "--nofork",
                    "--print-address=1")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            BufferedReader printed = new BufferedReader(
                    new InputStreamReader(daemon.getInputStream(), StandardCharsets.US_ASCII));
            String address = printed.readLine();
            if (address == null) {
                throw new IOException("dbus-daemon printed no address");
            }
            return new APrivateSessionBus(daemon, folder, address.trim());
        } catch (IOException unstarted) {
            throw new UncheckedIOException(unstarted);
        }
    }

    public String address() {
        return address;
    }

    public DBusConnection connect() {
        DBusConnection connection = DBusConnection.open(address);
        opened.add(connection);
        return connection;
    }

    @Override
    public void close() {
        opened.forEach(DBusConnection::close);
        daemon.destroy();
        try {
            daemon.waitFor();
            try (Stream<Path> inside = Files.walk(folder)) {
                inside.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException unremoved) {
            throw new UncheckedIOException(unremoved);
        }
    }
}
