package dev.jebol.optional.bbcode;

import dev.jebol.application.OptionalLibraryFile;

public final class BbcodeLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-bbcode.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-ar.reb";
    }
}
