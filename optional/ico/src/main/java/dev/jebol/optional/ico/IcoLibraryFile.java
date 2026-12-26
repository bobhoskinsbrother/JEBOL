package dev.jebol.optional.ico;

import dev.jebol.application.OptionalLibraryFile;

public final class IcoLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-ico.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-crt.reb";
    }
}
