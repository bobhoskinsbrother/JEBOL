package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

final class PackageApt implements AppPackage {

    private static final String DESKTOP_TEMPLATE = "app.desktop";
    private static final String MENU_LAUNCHER = "launch";
    private static final int KILOBYTE = 1024;

    private final Workshop workshop;

    PackageApt(Workshop workshop) {
        this.workshop = workshop;
    }

    @Override
    public void make() {
        AppDeclaration declaration = workshop.readDeclarationFor(Platform.LINUX);
        ManagersFields fields = ManagersFields.require("APT", declaration,
                List.of(ManagersFields.Field.COMMAND, ManagersFields.Field.REPOSITORY));
        AptSigning signing = AptSigning.require(workshop, declaration, System.getenv());
        workshop.generate(Platform.LINUX);
        Path work = workshop.work().resolve("apt");
        AppFiles.deleteRecursively(work);
        Path root = work.resolve("root");
        AptRepository repository = new AptRepository(work.resolve("repository"));
        try {
            List<Path> runnable = layOut(declaration, fields.command(), root);
            Files.createDirectories(repository.folder());
            Path deb = repository.folder().resolve(fields.command() + "_" + declaration.version() + "_all.deb");
            String control = writeControl(declaration, fields.command(), root);
            long changedAt = Files.getLastModifiedTime(declaration.directory().resolve(AppReb.FILE)).toMillis() / 1000;
            DebArchive.write(deb, control, root, runnable, changedAt);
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

    private List<Path> layOut(AppDeclaration declaration, String command, Path root) throws IOException {
        String installed = "/usr/share/" + command;
        String identity = declaration.identity();
        Path share = root.resolve("usr/share");
        Path own = share.resolve(command);
        AppFiles.copy(declaration, Platform.LINUX, own.resolve(DesktopPackage.CARRIED_FOLDER), Set.of());
        DesktopPackage.copyRuntime(declaration, own);
        Path typed = writeText(root.resolve("usr/bin").resolve(command), StartScript.typedOnLinux(declaration, installed));
        Path launcher = writeText(own.resolve(MENU_LAUNCHER), StartScript.fromLinuxMenu(declaration, installed));
        IconSizes.writePng(IconImage.read(declaration.icon()), PackageDeb.ICON_SIZE,
                share.resolve("icons/hicolor/256x256/apps").resolve(identity + ".png"));
        Path template = Projects.folderFor(workshop.app(), Platform.LINUX).resolve(DESKTOP_TEMPLATE);
        if (Files.isRegularFile(template)) {
            writeText(share.resolve("applications").resolve(identity + ".desktop"),
                    writeMenuEntry(declaration, template, installed + "/" + MENU_LAUNCHER));
        }
        if (PackageDeb.isStartedByDBus(declaration.uses())) {
            writeText(share.resolve("dbus-1/services").resolve(identity + ".service"),
                    PackageDeb.dbusServiceFor(identity, installed + "/" + MENU_LAUNCHER));
        }
        return List.of(typed, launcher);
    }

    private static String writeMenuEntry(AppDeclaration declaration, Path template, String launcher) throws IOException {
        String filled = Placeholders.of(declaration).fill(Files.readString(template), Placeholders.Escaping.PLAIN);
        String jpackages = "/opt/" + Placeholders.packageName(declaration);
        String name = Placeholders.launcherName(declaration);
        return PackageDeb.desktopEntryFor(filled, declaration.uses())
                .replace(jpackages + "/bin/" + name, launcher)
                .replace(jpackages + "/lib/" + name + ".png", declaration.identity());
    }

    private static String writeControl(AppDeclaration declaration, String command, Path root) throws IOException {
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
                requiredPackage(declaration.product()),
                declaration.website().map(website -> "Homepage: " + website + "\n").orElse(""),
                AptRepository.onOneLine(declaration.summary()));
    }

    private static String requiredPackage(Product product) {
        String whole = "openjdk-" + JavaRequired.VERSION + "-jre";
        return product == Product.CORE ? whole + "-headless" : whole;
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

    private static Path writeText(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }
}
