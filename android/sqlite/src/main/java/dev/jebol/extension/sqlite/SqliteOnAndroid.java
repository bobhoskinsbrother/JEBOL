package dev.jebol.extension.sqlite;

import dev.jebol.application.Extension;
import dev.jebol.application.ExtensionProvider;

public final class SqliteOnAndroid implements ExtensionProvider {

    @Override
    public Extension provide() {
        return SqliteModule.runningOn(AndroidSqliteEngine::new);
    }
}
