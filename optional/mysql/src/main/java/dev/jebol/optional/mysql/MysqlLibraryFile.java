package dev.jebol.optional.mysql;

import dev.jebol.application.OptionalLibraryFile;

public final class MysqlLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "prot-mysql.reb";
    }

    @Override
    public String loadsAfter() {
        return "prot-tls.reb";
    }
}
