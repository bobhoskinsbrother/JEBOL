package org.jebol.adapter.host;

import org.junit.jupiter.api.extension.AnnotatedElementContext;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDirFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public final class AShortFolderForASocket implements TempDirFactory {

    @Override
    public Path createTempDirectory(AnnotatedElementContext element, ExtensionContext context) throws IOException {
        Path machines = Path.of(Optional.ofNullable(System.getenv("TEMP")).orElse("/tmp"));
        return Files.createTempDirectory(machines, "j");
    }
}
