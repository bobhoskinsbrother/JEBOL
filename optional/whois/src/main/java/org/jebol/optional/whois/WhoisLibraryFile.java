package org.jebol.optional.whois;

import org.jebol.application.OptionalLibraryFile;

public final class WhoisLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "prot-whois.reb";
    }

    @Override
    public String loadsAfter() {
        return "prot-tls.reb";
    }
}
