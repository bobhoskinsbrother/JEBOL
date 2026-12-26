package dev.jebol.adapter.host;

import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.Timing;
import dev.jebol.domain.value.Lists;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class KeptFirings {

    private static final String SEPARATOR = "\t";
    private static final int FIELDS = 4;

    private final Path kept;

    public KeptFirings(Path kept) {
        this.kept = kept;
    }

    public synchronized List<Firing> read() {
        if (!Files.exists(kept)) {
            return List.of();
        }
        try {
            return Files.readAllLines(kept, StandardCharsets.UTF_8).stream()
                    .filter(line -> !line.isBlank())
                    .map(line -> line.split(SEPARATOR, FIELDS))
                    .map(parts -> new Firing(Firing.Kind.valueOf(parts[0]), parts[1], Timing.read(parts[2]), parts[3])).collect(Lists.snapshot());
        } catch (IOException unread) {
            throw new UncheckedIOException(unread);
        }
    }

    public synchronized Optional<Firing> find(String name) {
        return read().stream().filter(each -> each.name().equals(name)).findFirst();
    }

    public synchronized void keep(Firing firing) {
        List<Firing> all = new ArrayList<>(read().stream().filter(each -> !each.name().equals(firing.name())).collect(Lists.snapshot()));
        all.add(firing);
        write(all);
    }

    public synchronized boolean forget(String name) {
        List<Firing> all = read();
        List<Firing> left = all.stream().filter(each -> !each.name().equals(name)).collect(Lists.snapshot());
        if (left.size() == all.size()) {
            return false;
        }
        write(left);
        return true;
    }

    private void write(List<Firing> firings) {
        List<String> lines = firings.stream().map(firing -> String.join(SEPARATOR, firing.kind().name(),
                firing.name(), Timing.write(firing.timing()), firing.script())).collect(Lists.snapshot());
        try {
            Files.createDirectories(kept.toAbsolutePath().getParent());
            Files.write(kept, lines, StandardCharsets.UTF_8);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }
}
