package org.jebol.devtools;

import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

import javax.inject.Inject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public abstract class PackageIos extends AppTask {

    private static final String PACKAGES = "package";
    private static final Map<Product, String> RUNTIMES = Map.of(
            Product.CORE, "runtime/ios-core/JebolRuntime.xcframework",
            Product.FULL, "runtime/ios/JebolRuntime.xcframework");
    private static final Map<String, String> SLICE_FOR_PLATFORM = Map.of(
            "iphoneos", "ios-arm64",
            "iphonesimulator", "ios-arm64-simulator");
    private static final Map<String, Integer> ICONS = Map.of(
            "AppIcon60x60@2x.png", 120,
            "AppIcon60x60@3x.png", 180,
            "AppIcon76x76@2x~ipad.png", 152,
            "AppIcon83.5x83.5@2x~ipad.png", 167);

    @Inject
    protected abstract ExecOperations getExec();

    @Internal
    public abstract DirectoryProperty getWorkDirectory();

    @Internal
    public abstract Property<Boolean> getRelease();

    static boolean canPackage() {
        return RUNTIMES.values().stream().allMatch(Carried::has);
    }

    @TaskAction
    public void makePackage() {
        Platform.Machine here = Platform.Machine.runningHere(System.getProperty("os.name", ""));
        if (!Platform.IOS.canBuildOn(here)) {
            throw new GradleException(getName() + " builds only on " + Platform.IOS.buildsOn().named()
                    + ", and this is " + here.named());
        }
        AppDeclaration declaration = declarationFor(Platform.IOS);
        if (!canPackage()) {
            throw new GradleException("this jebol-devtools carries no iOS runtime: it was built on a machine without Xcode");
        }
        generate(Platform.IOS);
        boolean release = getRelease().get();
        Optional<IosSigning> signing = IosSigning.read(appDirectory(), System.getenv());
        if (release && signing.isEmpty()) {
            throw new GradleException("a release build is signed by your own Apple developer team, and none is named: "
                    + "put team = <your team ID> in " + IosSigning.FILE + ", or set " + IosSigning.TEAM_VARIABLE);
        }

        Path work = getWorkDirectory().get().getAsFile().toPath();
        AppFiles.deleteRecursively(work);
        AppFiles files = AppFiles.copy(declaration, Platform.IOS, work.resolve("jebol-app"), Set.of(AppFiles.LIST));
        files.writeList(declaration);
        warnOfLeftOut(files);
        SLICE_FOR_PLATFORM.forEach((platform, slice) -> Carried.copyFolder(
                RUNTIMES.get(declaration.product()) + "/" + slice + "/JebolRuntime.framework",
                work.resolve("runtime/" + platform + "/JebolRuntime.framework")));
        writeIcons(IconImage.read(declaration.icon()), declaration.colour(), work.resolve("icons"));
        Placeholders placeholders = Placeholders.of(declaration)
                .withWritten("iosUsageStrings", usageStrings(declaration.uses()))
                .withWritten("iosBackgroundModes", backgroundModes(declaration.uses()));
        Path project = Projects.folderFor(appDirectory(), Platform.IOS);
        FilledFiles.fill(project.resolve("Info.plist"), work.resolve("Info.plist"), placeholders);

        if (release) {
            buildRelease(declaration, signing.orElseThrow(), project, work,
                    work.resolve(PACKAGES).resolve(packageName(declaration) + "-release.ipa"));
        } else {
            getLogger().lifecycle("built for the simulator, as a dev build is");
            buildForSimulator(declaration, project, work, simulatorApp(work, declaration));
        }
    }

    static Path simulatorApp(Path work, AppDeclaration declaration) {
        return work.resolve(PACKAGES).resolve(packageName(declaration) + "-debug.app");
    }

    private static String packageName(AppDeclaration declaration) {
        return declaration.identity() + "-" + declaration.version();
    }

    static String usageStrings(Map<Service, String> uses) {
        Map<String, String> sentenceForKey = new LinkedHashMap<>();
        uses.forEach((service, sentence) -> service.macUsageKeys()
                .forEach(key -> sentenceForKey.putIfAbsent(key, sentence)));
        List<String> entries = new ArrayList<>();
        sentenceForKey.forEach((key, sentence) -> entries.add(
                "  <key>" + key + "</key>\n  <string>" + xml(sentence) + "</string>"));
        return String.join("\n", entries);
    }

    static String backgroundModes(Map<Service, String> uses) {
        List<String> modes = new ArrayList<>(List.of("fetch"));
        if (uses.containsKey(Service.LOCATION_ALWAYS)) {
            modes.add("location");
        }
        return String.join("\n", modes.stream().map(mode -> "    <string>" + mode + "</string>").toList());
    }

    static void writeIcons(BufferedImage icon, Colour colour, Path folder) {
        ICONS.forEach((name, size) -> {
            BufferedImage scaled = IconSizes.scaled(icon, size);
            BufferedImage opaque = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D painting = opaque.createGraphics();
            painting.setColor(new Color(colour.rgb()));
            painting.fillRect(0, 0, size, size);
            painting.drawImage(scaled, 0, 0, null);
            painting.dispose();
            write(folder.resolve(name), IconSizes.encodePng(opaque));
        });
    }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void buildForSimulator(AppDeclaration declaration, Path project, Path work, Path landed) {
        Path derived = work.resolve("derived");
        xcodebuild(project, List.of("-project", "App.xcodeproj", "-scheme", "App", "-configuration", "Debug",
                "-sdk", "iphonesimulator", "-destination", "generic/platform=iOS Simulator",
                "-derivedDataPath", derived.toString(), "JEBOL_WORK=" + work,
                "PRODUCT_BUNDLE_IDENTIFIER=" + declaration.identity(), "CODE_SIGNING_ALLOWED=NO", "build"));
        copyBundle(derived.resolve("Build/Products/Debug-iphonesimulator/App.app"), landed);
    }

    private void buildRelease(AppDeclaration declaration, IosSigning signing, Path project, Path work, Path landed) {
        Path archive = work.resolve("App.xcarchive");
        xcodebuild(project, List.of("-project", "App.xcodeproj", "-scheme", "App", "-configuration", "Release",
                "-destination", "generic/platform=iOS", "-archivePath", archive.toString(),
                "-derivedDataPath", work.resolve("derived").toString(), "-allowProvisioningUpdates",
                "JEBOL_WORK=" + work, "PRODUCT_BUNDLE_IDENTIFIER=" + declaration.identity(),
                "DEVELOPMENT_TEAM=" + signing.team(), "archive"));
        Path options = work.resolve("ExportOptions.plist");
        Path exported = work.resolve("export");
        write(options, exportOptions(signing));
        xcodebuild(project, List.of("-exportArchive", "-archivePath", archive.toString(),
                "-exportPath", exported.toString(), "-exportOptionsPlist", options.toString(),
                "-allowProvisioningUpdates"));
        try {
            Files.createDirectories(landed.getParent());
            Files.copy(exported.resolve("App.ipa"), landed);
        } catch (IOException uncopied) {
            throw new UncheckedIOException(uncopied);
        }
        getLogger().lifecycle("made " + landed);
    }

    static String exportOptions(IosSigning signing) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                  <key>method</key>
                  <string>%s</string>
                  <key>teamID</key>
                  <string>%s</string>
                  <key>signingStyle</key>
                  <string>automatic</string>
                </dict>
                </plist>
                """.formatted(xml(signing.exportMethod()), xml(signing.team()));
    }

    private void copyBundle(Path built, Path landed) {
        try {
            Files.createDirectories(landed.getParent());
        } catch (IOException unmade) {
            throw new UncheckedIOException(unmade);
        }
        run("ditto", List.of(built.toString(), landed.toString()), landed.getParent());
        getLogger().lifecycle("made " + landed);
    }

    private void xcodebuild(Path project, List<String> arguments) {
        run("xcodebuild", arguments, project);
    }

    private void run(String program, List<String> arguments, Path in) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        var result = getExec().exec(spec -> {
            spec.setExecutable(program);
            spec.setWorkingDir(in.toFile());
            spec.args(arguments);
            spec.setStandardOutput(output);
            spec.setErrorOutput(output);
            spec.setIgnoreExitValue(true);
        });
        if (result.getExitValue() != 0) {
            throw new GradleException("the app's iOS build failed at " + program + ":\n"
                    + output.toString(StandardCharsets.UTF_8));
        }
    }

    private static void write(Path file, String text) {
        write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void write(Path file, byte[] bytes) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }
}
