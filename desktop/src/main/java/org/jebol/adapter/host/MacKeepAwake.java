package org.jebol.adapter.host;

import java.io.IOException;
import java.util.Optional;

public final class MacKeepAwake implements KeepAwake {

    private Optional<Process> caffeinating = Optional.empty();

    @Override
    public synchronized void hold() {
        if (caffeinating.isPresent()) {
            return;
        }
        try {
            caffeinating = Optional.of(new ProcessBuilder("caffeinate", "-i", "-w",
                    String.valueOf(ProcessHandle.current().pid())).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start());
        } catch (IOException unstarted) {
            caffeinating = Optional.empty();
        }
    }

    @Override
    public synchronized void release() {
        caffeinating.ifPresent(Process::destroy);
        caffeinating = Optional.empty();
    }
}
