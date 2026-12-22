package org.jebol.optional.wav;

import org.jebol.application.OptionalLibraryFile;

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
