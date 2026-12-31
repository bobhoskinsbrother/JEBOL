package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

final class PackageBrew implements AppPackage {

    private final Workshop workshop;

    PackageBrew(Workshop workshop) {
        this.workshop = workshop;
    }

    @Override
    public void make() {
        AppDeclaration declaration = workshop.readDeclarationFor(Platform.MACOS);
        ManagersFields fields = ManagersFields.require("Homebrew", declaration,
                List.of(ManagersFields.Field.COMMAND, ManagersFields.Field.DOWNLOADS, ManagersFields.Field.WEBSITE));
        Path work = workshop.work().resolve("brew");
        AppFiles.deleteRecursively(work);
        String folder = fields.command() + "-" + declaration.version();
        Path input = work.resolve("input").resolve(folder);
        AppFiles.copy(declaration, Platform.MACOS, input.resolve(DesktopPackage.CARRIED_FOLDER), Set.of());
        DesktopPackage.copyRuntime(declaration, input);
        Path archive = work.resolve("downloads").resolve(folder + ".tar.gz");
        Path formula = work.resolve("tap/Formula").resolve(fields.command() + ".rb");
        String address = fields.addressOf(archive.getFileName().toString());
        try {
            Path script = input.resolve(fields.command());
            Files.writeString(script, StartScript.besideTheApp(declaration));
            Files.createDirectories(archive.getParent());
            Files.createDirectories(formula.getParent());
            long changedAt = Files.getLastModifiedTime(declaration.directory().resolve(AppReb.FILE)).toMillis() / 1000;
            try (TarArchive tar = TarArchive.gzippedTo(Files.newOutputStream(archive), changedAt)) {
                tar.addTree(input, folder, List.of(script));
            }
            Files.writeString(formula, new BrewFormula(declaration, fields.command(), address,
                    Checksum.sha256(archive)).write());
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
        workshop.tell("made " + archive + ", to put at " + address);
        workshop.tell("made " + formula + ", to put in the Formula folder of your tap");
    }
}
