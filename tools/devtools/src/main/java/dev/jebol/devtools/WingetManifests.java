package dev.jebol.devtools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

record WingetManifests(AppDeclaration declaration, String address, String checksum, String upgradeCode,
                       String architecture, List<String> needed) {

    private static final int LONGEST_PART = 32;
    private static final int LONGEST_SUMMARY = 256;
    private static final String FORMAT = "1.10.0";
    private static final String LANGUAGE = "en-US";

    String identifier() {
        return publisherPart() + "." + namePart();
    }

    String folder() {
        String publisher = publisherPart();
        return "manifests/" + publisher.substring(0, 1).toLowerCase(Locale.ROOT) + "/" + publisher + "/" + namePart()
                + "/" + declaration.version();
    }

    void writeUnder(Path parent) throws IOException {
        Path folder = Files.createDirectories(parent.resolve(folder()));
        Files.writeString(folder.resolve(identifier() + ".yaml"), version());
        Files.writeString(folder.resolve(identifier() + ".installer.yaml"), installer());
        Files.writeString(folder.resolve(identifier() + ".locale." + LANGUAGE + ".yaml"), locale());
    }

    String version() {
        return start("version") + "DefaultLocale: " + LANGUAGE + "\n" + end("version");
    }

    String installer() {
        return start("installer") + """
                InstallerType: wix
                Scope: user
                UpgradeBehavior: install
                Commands:
                - %s
                AppsAndFeaturesEntries:
                - DisplayName: %s
                  Publisher: %s
                  UpgradeCode: %s
                %sInstallers:
                - Architecture: %s
                  InstallerUrl: %s
                  InstallerSha256: %s
                """.formatted(quote(command()), quote(command()), quote(declaration.publisher()),
                quote("{" + upgradeCode.toUpperCase(Locale.ROOT) + "}"), dependencies(), architecture, quote(address),
                checksum.toUpperCase(Locale.ROOT)) + end("installer");
    }

    private String dependencies() {
        return needed.isEmpty() ? "" : needed.stream().map(each -> "  - PackageIdentifier: " + quote(each) + "\n")
                .collect(Collectors.joining("", "Dependencies:\n  PackageDependencies:\n", ""));
    }

    String locale() {
        return start("defaultLocale") + """
                PackageLocale: %s
                Publisher: %s
                PackageName: %s
                %sLicense: %s
                ShortDescription: %s
                Moniker: %s
                """.formatted(LANGUAGE, quote(declaration.publisher()), quote(declaration.title()),
                declaration.website().map(website -> "PackageUrl: " + quote(website) + "\n").orElse(""),
                quote(declaration.licence().orElseThrow()), quote(shorten(declaration.summary(), LONGEST_SUMMARY)),
                quote(command())) + end("defaultLocale");
    }

    private String start(String type) {
        return """
                # yaml-language-server: $schema=https://aka.ms/winget-manifest.%s.%s.schema.json
                PackageIdentifier: %s
                PackageVersion: %s
                """.formatted(type, FORMAT, quote(identifier()), quote(declaration.version()));
    }

    private static String end(String type) {
        return "ManifestType: " + type + "\nManifestVersion: " + FORMAT + "\n";
    }

    private String command() {
        return declaration.command().orElseThrow();
    }

    private String publisherPart() {
        return partFrom(declaration.publisher());
    }

    private String namePart() {
        return partFrom(declaration.title());
    }

    private String partFrom(String words) {
        String kept = words.replaceAll("[^\\p{L}\\p{N}-]", "");
        return shorten(kept.isEmpty() ? command() : kept, LONGEST_PART);
    }

    private static String shorten(String text, int longest) {
        return text.length() <= longest ? text : text.substring(0, longest);
    }

    private static String quote(String text) {
        return '"' + Json.escape(text) + '"';
    }
}
