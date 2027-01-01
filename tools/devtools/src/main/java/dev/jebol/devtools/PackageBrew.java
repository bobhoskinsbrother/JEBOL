package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class PackageBrew implements AppPackage {

    private final Workshop workshop;

    PackageBrew(Workshop workshop) {
        this.workshop = workshop;
    }

    @Override
    public void make() {
        make(new AppContents(workshop.readDeclarationFor(Platform.MACOS)));
    }

    void make(CommandContents contents) {
        AppDeclaration declaration = contents.declaration();
        ManagersFields fields = ManagersFields.require("Homebrew", declaration,
                List.of(ManagersFields.Field.COMMAND, ManagersFields.Field.DOWNLOADS, ManagersFields.Field.WEBSITE));
        Path work = workshop.work().resolve("brew");
        AppFiles.deleteRecursively(work);
        String folder = fields.command() + "-" + declaration.version();
        Path input = work.resolve("input").resolve(folder);
        contents.copyInto(input, Platform.MACOS);
        Path archive = work.resolve("downloads").resolve(folder + ".tar.gz");
        Path formula = work.resolve("tap/Formula").resolve(fields.command() + ".rb");
        String address = fields.addressOf(archive.getFileName().toString());
        try {
            Path script = AppFiles.writeText(input.resolve(fields.command()), StartScript.besideItsFiles(contents.launched()));
            Files.createDirectories(archive.getParent());
            try (TarArchive tar = TarArchive.gzippedTo(Files.newOutputStream(archive), contents.changedAt())) {
                tar.addTree(input, folder, List.of(script));
            }
            AppFiles.writeText(formula, new BrewFormula(declaration, fields.command(), address,
                    Checksum.sha256(archive)).write());
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
        workshop.tell("made " + archive + ", to put at " + address);
        workshop.tell("made " + formula + ", to put in the Formula folder of your tap");
    }
}
