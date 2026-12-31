package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class PackageWinget extends PackageWindows {

    PackageWinget(Workshop workshop) {
        super(workshop);
    }

    @Override
    public void make() {
        Workshop.requireMachineFor(platform());
        requireFields(workshop.readDeclarationFor(platform()));
        super.make();
    }

    private static ManagersFields requireFields(AppDeclaration declaration) {
        return ManagersFields.require("WinGet", declaration, List.of(ManagersFields.Field.COMMAND,
                ManagersFields.Field.DOWNLOADS, ManagersFields.Field.LICENCE));
    }

    @Override
    protected String workFolderName() {
        return "winget";
    }

    @Override
    protected String launcherName(AppDeclaration declaration) {
        return requireFields(declaration).command();
    }

    @Override
    protected List<String> launchProperties(AppDeclaration declaration) {
        List<String> properties = new ArrayList<>(super.launchProperties(declaration));
        properties.add("-Djebol.started=typed");
        if (declaration.uses().containsKey(Service.NOTIFICATIONS)) {
            properties.add("-Djebol.notifies=true");
        }
        return properties;
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        return List.of(List.of("--type", "app-image", "--win-console",
                "--icon", resources.resolve(declaration.title() + ".ico").toString()));
    }

    @Override
    protected void finishPackages(AppDeclaration declaration, Path packages) {
        ManagersFields fields = requireFields(declaration);
        String architecture = architectureOf(System.getProperty("os.arch", ""));
        Path image = packages.resolve(fields.command());
        Path zip = packages.resolve(fields.command() + "-" + declaration.version() + "-" + architecture + ".zip");
        String address = fields.addressOf(zip.getFileName().toString());
        try {
            WingetZip.write(image, zip);
            WingetManifests manifests = new WingetManifests(declaration, address, Checksum.sha256(zip), architecture);
            manifests.writeUnder(packages);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
        AppFiles.deleteRecursively(image);
        workshop.tell("the zip is to be put at " + address);
        workshop.tell("the manifests are for a pull request to github.com/microsoft/winget-pkgs");
    }

    static String architectureOf(String javas) {
        return javas.equals("aarch64") ? "arm64" : "x64";
    }
}
