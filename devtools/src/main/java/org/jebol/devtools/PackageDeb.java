package org.jebol.devtools;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public abstract class PackageDeb extends DesktopPackage {

    public static final int ICON_SIZE = 256;
    private static final String DESKTOP_TEMPLATE = "app.desktop";
    private static final String POSTINST = "postinst";
    private static final String DBUS_ACTIVATABLE = "DBusActivatable=true";
    private static final String DBUS_SERVICES = "/usr/share/dbus-1/services";

    @Override
    protected Platform platform() {
        return Platform.LINUX;
    }

    @Override
    protected void fillProject(Placeholders placeholders, Path resources, Path input) {
        super.fillProject(placeholders, resources, input);
        AppDeclaration declaration = declaration();
        Path filledDesktopEntry = resources.resolve(DESKTOP_TEMPLATE);
        if (filledDesktopEntry.toFile().isFile()) {
            Path entry = input.resolve(declaration.identity() + ".desktop");
            writeText(entry, desktopEntryFor(readText(filledDesktopEntry), declaration.uses()));
            deleteFile(filledDesktopEntry);
        }
        if (isStartedByDBus(declaration.uses())) {
            requireDBusServiceInstalled(readText(resources.resolve(POSTINST)));
            writeText(input.resolve(declaration.identity() + ".service"), dbusServiceFor(declaration.identity(),
                    "/opt/" + Placeholders.packageName(declaration) + "/bin/" + launcherName(declaration)));
        }
    }

    private static boolean isStartedByDBus(Map<Service, String> uses) {
        return uses.containsKey(Service.NOTIFICATIONS);
    }

    static String desktopEntryFor(String filled, Map<Service, String> uses) {
        if (!isStartedByDBus(uses) || filled.contains(DBUS_ACTIVATABLE)) {
            return filled;
        }
        String ended = filled.endsWith("\n") ? filled : filled + "\n";
        return ended + DBUS_ACTIVATABLE + "\n";
    }

    static String dbusServiceFor(String identity, String launcher) {
        return """
                [D-BUS Service]
                Name=%s
                Exec=%s
                """.formatted(identity, launcher);
    }

    static void requireDBusServiceInstalled(String postinst) {
        if (!postinst.contains(DBUS_SERVICES)) {
            throw new IllegalStateException("linux/postinst was written before JEBOL's apps could notify: an app that "
                    + "uses notifications installs its D-Bus service into " + DBUS_SERVICES
                    + ", as the postinst and prerm JEBOL now generates do. Copy their lines into this project's.");
        }
    }

    private static String readText(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException unread) {
            throw new UncheckedIOException(unread);
        }
    }

    private static void writeText(Path file, String text) {
        try {
            Files.writeString(file, text);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private static void deleteFile(Path file) {
        try {
            Files.delete(file);
        } catch (IOException undeleted) {
            throw new UncheckedIOException(undeleted);
        }
    }

    @Override
    protected void writeIcons(AppDeclaration declaration, Path resources) {
        BufferedImage icon = IconImage.read(declaration.icon());
        IconSizes.writePng(icon, ICON_SIZE, resources.resolve(launcherName(declaration) + ".png"));
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        return List.of(joined(List.of(
                "--type", "deb",
                "--icon", resources.resolve(launcherName(declaration) + ".png").toString(),
                "--linux-package-name", Placeholders.packageName(declaration),
                "--linux-deb-maintainer", declaration.contact(),
                "--linux-app-category", "misc"), aboutUrl(declaration)));
    }
}
