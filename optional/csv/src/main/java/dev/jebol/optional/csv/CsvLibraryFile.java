package dev.jebol.optional.csv;

import dev.jebol.application.OptionalLibraryFile;

public final class CsvLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-csv.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-css.reb";
    }
}
