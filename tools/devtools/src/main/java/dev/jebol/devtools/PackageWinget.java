package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

class PackageWinget extends PackageWindows {

    private static final String COMMAND_CONDITION = "templates/windows-command/" + CONDITION;
    private static final String USERS_PROGRAMS = "Programs\\";

    PackageWinget(Workshop workshop) {
        super(workshop);
    }

    static String commandUpgradeCode(AppDeclaration declaration) {
        return nameUuid("jebol:command:" + declaration.identity());
    }

    static String installFolder(AppDeclaration declaration) {
        return USERS_PROGRAMS + declaration.command().orElseThrow();
    }

    @Override
    public void make() {
        Workshop.requireMachineFor(platform());
        requireFields(workshop.readDeclarationFor(platform()));
        WixToolset.require();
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
    protected void fillProject(Placeholders placeholders, Path resources, Path input) {
        super.fillProject(placeholders, resources, input);
        fillCommandCondition(placeholders, resources);
    }

    protected static void fillCommandCondition(Placeholders placeholders, Path resources) {
        replaceCondition(COMMAND_CONDITION, resources, placeholders);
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
        return List.of(joined(List.of(
                "--type", "msi",
                "--icon", resources.resolve(declaration.title() + ".ico").toString(),
                "--win-console"), installerArguments(declaration)));
    }

    protected static List<String> installerArguments(AppDeclaration declaration) {
        return joined(List.of(
                "--win-per-user-install",
                "--install-dir", installFolder(declaration),
                "--win-upgrade-uuid", commandUpgradeCode(declaration)), aboutUrl(declaration));
    }

    @Override
    protected void finishPackages(AppDeclaration declaration, Path packages) {
        ManagersFields fields = requireFields(declaration);
        String architecture = architectureOf(System.getProperty("os.arch", ""));
        String named = fields.command() + "-" + declaration.version();
        Path installer = packages.resolve(named + "-" + architecture + ".msi");
        String address = fields.addressOf(installer.getFileName().toString());
        try {
            Files.move(packages.resolve(named + ".msi"), installer);
            WingetManifests manifests = new WingetManifests(declaration, address, Checksum.sha256(installer),
                    commandUpgradeCode(declaration), architecture, neededPackages());
            manifests.writeUnder(packages);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
        workshop.tell("the installer is to be put at " + address);
        workshop.tell("the manifests are for a pull request to github.com/microsoft/winget-pkgs");
    }

    protected List<String> neededPackages() {
        return List.of();
    }

    static String architectureOf(String javas) {
        return javas.equals("aarch64") ? "arm64" : "x64";
    }
}
