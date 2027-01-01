package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class PackageWindows extends DesktopPackage {

    static final String CONDITION = "os-condition.wxf";

    PackageWindows(Workshop workshop) {
        super(workshop);
    }

    @Override
    protected Platform platform() {
        return Platform.WINDOWS;
    }

    @Override
    protected String launcherName(AppDeclaration declaration) {
        return declaration.title();
    }

    static String upgradeCode(AppDeclaration declaration) {
        return nameUuid("jebol:" + declaration.identity());
    }

    static String nameUuid(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String toastActivator(AppDeclaration declaration) {
        return "{" + nameUuid("jebol:toast-activator:" + declaration.identity()).toUpperCase(Locale.ROOT) + "}";
    }

    static void replaceCondition(String carriedTemplate, Path resources, Placeholders placeholders) {
        try {
            Path unfilled = Files.createTempDirectory("jebol-condition");
            Path template = unfilled.resolve(CONDITION);
            Carried.copy(carriedTemplate, template);
            FilledFiles.fill(template, resources.resolve(CONDITION), placeholders);
            Files.delete(template);
            Files.delete(unfilled);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    @Override
    protected void writeIcons(AppDeclaration declaration, Path resources) {
        IcoFile.write(IconImage.read(declaration.icon()), resources.resolve(declaration.title() + ".ico"));
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        List<String> portable = List.of("--type", "app-image", "--icon", iconIn(resources, declaration));
        if (WixToolset.isInstalled(System::getenv)) {
            return List.of(installerArguments(declaration, resources), portable);
        }
        workshop.warn("only the app's folder and its zip are made: " + WixToolset.HOW_TO_GET_IT);
        return List.of(portable);
    }

    protected static List<String> installerArguments(AppDeclaration declaration, Path resources) {
        return joined(List.of(
                "--type", "exe",
                "--icon", iconIn(resources, declaration),
                "--win-shortcut",
                "--win-per-user-install",
                "--win-upgrade-uuid", upgradeCode(declaration)), aboutUrl(declaration));
    }

    private static String iconIn(Path resources, AppDeclaration declaration) {
        return resources.resolve(declaration.title() + ".ico").toString();
    }

    @Override
    protected void finishPackages(AppDeclaration declaration, Path packages) {
        Path folder = packages.resolve(declaration.title());
        if (Files.isDirectory(folder)) {
            ZippedFolder.write(folder, packages.resolve(declaration.title() + "-" + declaration.version() + ".zip"));
        }
    }
}
