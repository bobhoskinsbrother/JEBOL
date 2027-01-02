package dev.jebol.devtools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PackageMac extends DesktopPackage {

    private static final int LONGEST_MAC_PACKAGE_NAME = 16;
    private static final String APPLICATION_NAME = "-Dapple.awt.application.name=";
    static final String MAC_GESTURES_EXPORTED = "--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED";

    PackageMac(Workshop workshop) {
        super(workshop);
    }

    @Override
    protected Platform platform() {
        return Platform.MACOS;
    }

    @Override
    protected String launcherName(AppDeclaration declaration) {
        return declaration.title();
    }

    @Override
    protected List<String> launchProperties(AppDeclaration declaration) {
        List<String> properties = new ArrayList<>(super.launchProperties(declaration));
        properties.add(MAC_GESTURES_EXPORTED);
        properties.add(APPLICATION_NAME + declaration.title());
        return properties;
    }

    @Override
    protected Placeholders placeholdersFor(AppDeclaration declaration) {
        return Placeholders.of(declaration)
                .withWritten("launcher", xml(declaration.title()))
                .withWritten("macUsageStrings", usageStrings(declaration.uses()));
    }

    static String usageStrings(Map<Service, String> uses) {
        Map<String, String> sentenceForKey = new LinkedHashMap<>();
        uses.forEach((service, sentence) -> service.macUsageKeys()
                .forEach(key -> sentenceForKey.putIfAbsent(key, sentence)));
        List<String> entries = new ArrayList<>();
        sentenceForKey.forEach((key, sentence) -> entries.add(keyAndString(key, sentence)));
        uses.entrySet().stream().filter(use -> use.getKey().readsLocation()).findFirst()
                .ifPresent(use -> entries.add(fineLocationPurpose(use.getValue())));
        return String.join("\n", entries);
    }

    private static String keyAndString(String key, String sentence) {
        return "  <key>" + key + "</key>\n  <string>" + xml(sentence) + "</string>";
    }

    private static String fineLocationPurpose(String sentence) {
        return "  <key>NSLocationTemporaryUsageDescriptionDictionary</key>\n  <dict>\n  "
                + keyAndString(Service.FINE_LOCATION_PURPOSE, sentence).replace("\n", "\n  ") + "\n  </dict>";
    }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    protected void writeIcons(AppDeclaration declaration, Path resources) {
        IcnsFile.write(IconImage.read(declaration.icon()), resources.resolve(declaration.title() + ".icns"));
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        String packageName = declaration.title().length() > LONGEST_MAC_PACKAGE_NAME
                ? declaration.title().substring(0, LONGEST_MAC_PACKAGE_NAME)
                : declaration.title();
        return List.of(List.of(
                "--type", "app-image",
                "--icon", resources.resolve(declaration.title() + ".icns").toString(),
                "--mac-package-identifier", declaration.identity(),
                "--mac-package-name", packageName,
                "--mac-app-category", declaration.category().macCategory()));
    }

    @Override
    protected void finishPackages(AppDeclaration declaration, Path packages) {
        Path app = packages.resolve(declaration.title() + ".app");
        if (Files.isDirectory(app)) {
            run("codesign", List.of("--force", "--deep", "--sign", "-", app.toString()));
        }
    }
}
