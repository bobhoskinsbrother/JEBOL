package org.jebol.optional.plist;

import org.jebol.application.OptionalLibraryFile;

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
