package org.jebol.optional.ico;

import org.jebol.application.OptionalLibraryFile;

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
