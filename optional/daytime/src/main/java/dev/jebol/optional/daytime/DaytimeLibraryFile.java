package dev.jebol.optional.daytime;

import dev.jebol.application.OptionalLibraryFile;

public final class DaytimeLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "prot-daytime.reb";
    }

    @Override
    public String loadsAfter() {
        return "dial-text.reb";
    }
}
