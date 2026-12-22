package org.jebol.optional.imagecodecs;

import org.jebol.application.OptionalLibraryFile;

public final class ImageExtensionsLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-image-ext.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-image.reb";
    }
}
