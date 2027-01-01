package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

final class PackageApt implements AppPackage {

    private static final int KILOBYTE = 1024;

    private final Workshop workshop;

    PackageApt(Workshop workshop) {
        this.workshop = workshop;
    }

    @Override
    public void make() {
        AppContents app = new AppContents(workshop.readDeclarationFor(Platform.LINUX));
        ManagersFields fields = requireFields(app.declaration());
        AptSigning signing = AptSigning.require(workshop, app.declaration(), System.getenv());
        workshop.generate(Platform.LINUX);
        make(app, fields, signing);
    }

    void make(CommandContents contents) {
        ManagersFields fields = requireFields(contents.declaration());
        make(contents, fields, AptSigning.require(workshop, contents.declaration(), System.getenv()));
    }

    private static ManagersFields requireFields(AppDeclaration declaration) {
        return ManagersFields.require("APT", declaration,
                List.of(ManagersFields.Field.COMMAND, ManagersFields.Field.REPOSITORY));
    }

    private void make(CommandContents contents, ManagersFields fields, AptSigning signing) {
        AppDeclaration declaration = contents.declaration();
        Path work = workshop.work().resolve("apt");
        AppFiles.deleteRecursively(work);
        Path root = work.resolve("root");
        AptRepository repository = new AptRepository(work.resolve("repository"));
        try {
            List<Path> runnable = layOut(contents, fields.command(), root);
            Files.createDirectories(repository.folder());
            Path deb = repository.folder().resolve(fields.command() + "_" + declaration.version() + "_all.deb");
            String control = writeControl(contents, fields.command(), root);
            DebArchive.write(deb, control, root, runnable, contents.changedAt());
            repository.writeIndex(control, deb);
            repository.writeSignedRelease(declaration, Instant.now(), signing, workshop, work.resolve("Release"));
            Path publicKey = work.resolve("key.asc");
            signing.exportPublicKey(workshop, publicKey);
            Path sources = repository.writeSources(fields.command(), fields.repositoryAddress(), Files.readAllLines(publicKey));
            workshop.tell("made " + repository.folder() + ", whose files are to be put at " + fields.repositoryAddress());
            workshop.tell("made " + sources + ", which people put in /etc/apt/sources.list.d");
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private static List<Path> layOut(CommandContents contents, String command, Path root) throws IOException {
        String installed = "/usr/share/" + command;
        contents.copyInto(root.resolve(installed.substring(1)), Platform.LINUX);
        List<Path> runnable = new ArrayList<>(contents.addToLinuxDesktop(root, installed));
        runnable.add(AppFiles.writeText(root.resolve("usr/bin").resolve(command),
                StartScript.typedOnLinux(contents.launched(), installed)));
        return runnable;
    }

    private static String writeControl(CommandContents contents, String command, Path root) throws IOException {
        AppDeclaration declaration = contents.declaration();
        return """
                Package: %s
                Version: %s
                Architecture: all
                Maintainer: %s
                Installed-Size: %d
                Depends: %s
                Section: misc
                Priority: optional
                %sDescription: %s
                """.formatted(command, declaration.version(), AptSigning.maintainer(declaration), kilobytesIn(root),
                contents.packagesNeededFromApt(),
                declaration.website().map(website -> "Homepage: " + website + "\n").orElse(""),
                AptRepository.onOneLine(declaration.summary()));
    }

    private static long kilobytesIn(Path folder) throws IOException {
        long bytes = 0;
        try (Stream<Path> walked = Files.walk(folder)) {
            for (Path each : walked.filter(Files::isRegularFile).toList()) {
                bytes += Files.size(each);
            }
        }
        return Math.ceilDiv(bytes, KILOBYTE);
    }
}
