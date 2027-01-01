package dev.jebol.devtools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

record AppContents(AppDeclaration declaration) implements CommandContents {

    private static final String DESKTOP_TEMPLATE = "app.desktop";
    private static final String MENU_LAUNCHER = "launch";

    @Override
    public Launched launched() {
        return Launched.app(declaration);
    }

    @Override
    public String packagesNeededFromApt() {
        String whole = "openjdk-" + JavaRequired.VERSION + "-jre";
        return declaration.product() == Product.CORE ? whole + "-headless" : whole;
    }

    @Override
    public long changedAt() throws IOException {
        return Files.getLastModifiedTime(declaration.directory().resolve(AppReb.FILE)).toMillis() / 1000;
    }

    @Override
    public void copyInto(Path folder, Platform platform) {
        AppFiles.copy(declaration, platform, folder.resolve(DesktopPackage.CARRIED_FOLDER), Set.of());
        DesktopPackage.copyRuntime(declaration, folder);
    }

    @Override
    public List<Path> addToLinuxDesktop(Path root, String installed) throws IOException {
        String identity = declaration.identity();
        Path share = root.resolve("usr/share");
        String launcher = installed + "/" + MENU_LAUNCHER;
        Path written = AppFiles.writeText(root.resolve(launcher.substring(1)),
                StartScript.fromLinuxMenu(launched(), installed));
        IconSizes.writePng(IconImage.read(declaration.icon()), PackageDeb.ICON_SIZE,
                share.resolve("icons/hicolor/256x256/apps").resolve(identity + ".png"));
        Path template = Projects.folderFor(declaration.directory(), Platform.LINUX).resolve(DESKTOP_TEMPLATE);
        if (Files.isRegularFile(template)) {
            AppFiles.writeText(share.resolve("applications").resolve(identity + ".desktop"),
                    writeMenuEntry(template, launcher));
        }
        if (PackageDeb.isStartedByDBus(declaration.uses())) {
            AppFiles.writeText(share.resolve("dbus-1/services").resolve(identity + ".service"),
                    PackageDeb.dbusServiceFor(identity, launcher));
        }
        return List.of(written);
    }

    private String writeMenuEntry(Path template, String launcher) throws IOException {
        String filled = Placeholders.of(declaration).fill(Files.readString(template), Placeholders.Escaping.PLAIN);
        String jpackages = "/opt/" + Placeholders.packageName(declaration);
        String name = Placeholders.launcherName(declaration);
        return PackageDeb.desktopEntryFor(filled, declaration.uses())
                .replace(jpackages + "/bin/" + name, launcher)
                .replace(jpackages + "/lib/" + name + ".png", declaration.identity());
    }
}
