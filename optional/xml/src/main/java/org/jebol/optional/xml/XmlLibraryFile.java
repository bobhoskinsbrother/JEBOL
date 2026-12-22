package org.jebol.optional.xml;

import org.jebol.application.OptionalLibraryFile;

public final class XmlLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "codec-xml.reb";
    }

    @Override
    public String loadsAfter() {
        return "codec-tar.reb";
    }
}
