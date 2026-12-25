package org.jebol.dev;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.WatchService;

@FunctionalInterface
interface FolderRegistration {

    void register(Path folder, WatchService changes) throws IOException;
}
