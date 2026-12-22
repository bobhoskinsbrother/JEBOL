package org.jebol.optional.mysql;

import org.jebol.application.OptionalLibraryFile;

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
