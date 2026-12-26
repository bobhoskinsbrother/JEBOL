package dev.jebol.optional.whois;

import dev.jebol.application.OptionalLibraryFile;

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
