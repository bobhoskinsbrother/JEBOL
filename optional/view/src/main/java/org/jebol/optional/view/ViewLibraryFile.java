package org.jebol.optional.view;

import org.jebol.application.OptionalLibraryFile;

public final class ViewLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "view-funcs.reb";
    }

    @Override
    public String loadsAfter() {
        return "repl-rebol-console.reb";
    }
}
