package dev.jebol.optional.imagecodecs;

import dev.jebol.application.OptionalLibraryFile;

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
