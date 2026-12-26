package dev.jebol.optional.plist;

import dev.jebol.application.OptionalLibraryFile;

public final class PlistLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-plist.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-pdb.reb";
    }
}
