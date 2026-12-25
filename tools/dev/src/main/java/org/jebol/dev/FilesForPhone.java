package org.jebol.dev;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class FilesForPhone implements ServedApp {

    private static final String LIST = "jebol-dev/files";

    private final WatchedFiles app;

    FilesForPhone(WatchedFiles app) {
        this.app = app;
    }

    @Override
    public Optional<byte[]> read(String name) throws IOException {
        return name.equals(LIST) ? Optional.of(writeList()) : app.readPackaged(name);
    }

    @Override
    public Optional<OpenPages> pages() {
        return Optional.empty();
    }

    private byte[] writeList() throws IOException {
        StringBuilder list = new StringBuilder();
        app.checksumPackaged().forEach((name, checksum) ->
                list.append(checksum).append(' ').append(DevServer.encode(name)).append('\n'));
        return list.toString().getBytes(StandardCharsets.UTF_8);
    }
}
