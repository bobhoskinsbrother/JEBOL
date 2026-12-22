package org.jebol.optional.bbcode;

import org.jebol.application.OptionalLibraryFile;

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
