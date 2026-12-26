package dev.jebol.optional.htmlentities;

import dev.jebol.application.OptionalLibraryFile;

public final class HtmlEntitiesLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-html-entities.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-gzip.reb";
    }
}
