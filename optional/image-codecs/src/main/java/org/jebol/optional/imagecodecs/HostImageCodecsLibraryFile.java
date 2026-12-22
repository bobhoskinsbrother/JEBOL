package org.jebol.optional.imagecodecs;

import org.jebol.application.OptionalLibraryFile;

public final class HostImageCodecsLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-image.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-crt.reb";
    }
}
