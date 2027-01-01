package dev.jebol.devtools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

interface CommandContents {

    AppDeclaration declaration();

    Launched launched();

    String packagesNeededFromApt();

    long changedAt() throws IOException;

    void copyInto(Path folder, Platform platform);

    List<Path> addToLinuxDesktop(Path root, String installed) throws IOException;
}
