package org.jebol.optional.prebol;

import org.jebol.application.OptionalLibraryFile;

public final class PrebolLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "prebol.reb";
    }

    @Override
    public String loadsAfter() {
        return "prot-tls.reb";
    }
}
