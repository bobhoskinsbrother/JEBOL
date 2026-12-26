package dev.jebol.extension.sqlite;

import dev.jebol.application.Extension;
import dev.jebol.application.WebExtensionProvider;

public final class SqliteInTheBrowser implements WebExtensionProvider {

    @Override
    public Extension provide() {
        return SqliteModule.runningOn(BrowserSqliteEngine::new);
    }
}
