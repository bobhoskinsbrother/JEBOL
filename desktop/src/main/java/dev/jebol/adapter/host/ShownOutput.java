package dev.jebol.adapter.host;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Optional;

public final class ShownOutput implements AutoCloseable {

    private final OutputStream shown;
    private boolean isAskedFor;
    private Optional<NamedPipe> pipe = Optional.empty();

    public ShownOutput(OutputStream shown) {
        this.shown = shown;
    }

    synchronized ProcessBuilder.Redirect redirect() {
        if (!isAskedFor) {
            isAskedFor = true;
            pipe = NamedPipe.open(shown);
        }
        return pipe.map(NamedPipe::redirect).orElse(ProcessBuilder.Redirect.PIPE);
    }

    void show(InputStream printed) {
        try (printed) {
            printed.transferTo(shown);
        } catch (IOException ignored) {
        }
    }

    void awaitShown() throws InterruptedException {
        Optional<NamedPipe> used = usedPipe();
        if (used.isPresent()) {
            used.get().awaitShown();
        }
    }

    private synchronized Optional<NamedPipe> usedPipe() {
        return pipe;
    }

    @Override
    public void close() {
        usedPipe().ifPresent(NamedPipe::close);
    }
}
