package org.jebol.optional.pdf;

import org.jebol.application.OptionalLibraryFile;

public final class PdfLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-pdf.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-pdb.reb";
    }
}
