package dev.jebol.optional.swf;

import dev.jebol.application.OptionalLibraryFile;

public final class SwfLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-swf.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-safe.reb";
    }
}
