package dev.jebol.optional.wav;

import dev.jebol.application.OptionalLibraryFile;

public final class WavLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-wav.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-utc-time.reb";
    }
}
