package dev.jebol.optional.imagecodecs;

import dev.jebol.application.OptionalLibraryFile;

public final class QoiLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-qoi.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-crt.reb";
    }
}
