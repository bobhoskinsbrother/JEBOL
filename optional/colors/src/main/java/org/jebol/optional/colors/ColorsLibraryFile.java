package org.jebol.optional.colors;

import org.jebol.application.OptionalLibraryFile;

public final class ColorsLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "mezz-colors.reb";
    }

    @Override
    public String loadsAfter() {
        return "mezz-banner.reb";
    }
}
