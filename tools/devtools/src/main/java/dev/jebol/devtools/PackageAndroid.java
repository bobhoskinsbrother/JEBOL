package dev.jebol.devtools;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class PackageAndroid implements AppPackage {

    private static final String RUNTIME = "runtime/android";
    private static final String OPTIONAL_PARTS = "runtime/android-optional";
    private static final String DEBUGGER = "runtime/android-debug";
    private static final String PACKAGES = "package";
    private static final char QUOTE = '"';
    private static final String BACKSLASH = "\\";

    private final Workshop workshop;

    PackageAndroid(Workshop workshop) {
        this.workshop = workshop;
    }

    static Optional<String> explainWhyNotHere() {
        if (!Carried.has(RUNTIME)) {
            return Optional.of("this jebol-devtools carries no Android runtime: it was built on a machine "
                    + "with no Android SDK");
        }
        return AndroidSdk.find(System.getenv()).isPresent() ? Optional.empty()
                : Optional.of("a package for Android needs the Android SDK: set ANDROID_HOME to where it is");
    }

    @Override
    public void make() {
        AppDeclaration declaration = workshop.readDeclarationFor(Platform.ANDROID);
        explainWhyNotHere().ifPresent(why -> {
            throw new PackagingRefused(why);
        });
        Path sdk = AndroidSdk.find(System.getenv()).orElseThrow();
        workshop.generate(Platform.ANDROID);
        boolean release = workshop.release();
        Optional<SigningKey> key = SigningKey.read(workshop.app(), System.getenv());
        if (release && key.isEmpty()) {
            throw new PackagingRefused("a release build is signed with your own key, and there is none: make one with\n  "
                    + SigningKey.KEYTOOL_COMMAND + "\nthen name it in " + SigningKey.FILE + " ("
                    + String.join(", ", SigningKey.FIELDS) + ") or in "
                    + SigningKey.FIELDS.stream().map(SigningKey::variableFor).collect(Collectors.joining(", ")));
        }
        if (!release) {
            workshop.tell("signed with the debug key, as a dev build is");
        }
        warnIfTracked(SigningKey.FILE);
        key.ifPresent(own -> warnIfTracked(own.storeFile()));

        Path work = workFolderIn(workshop);
        AppFiles.deleteRecursively(work);
        AppFiles files = AppFiles.copy(declaration, Platform.ANDROID, work.resolve("resources/jebol-app"),
                Set.of(AppFiles.LIST));
        files.writeList(declaration);
        workshop.warnOfLeftOut(files);
        Carried.copyFolder("runtime/licences", work.resolve("resources/jebol-licences"));
        Carried.copyFolder(RUNTIME, work.resolve("runtime"));
        if (declaration.product() == Product.FULL) {
            Carried.copyFolder(OPTIONAL_PARTS, work.resolve("runtime"));
        }
        if (!release) {
            Carried.copyFolder(DEBUGGER, work.resolve("runtime-debug"));
        }
        for (String extension : declaration.requires()) {
            Carried.copyFolder("runtime/extensions/" + extension + "/android", work.resolve("runtime"));
        }
        writeResources(declaration, work.resolve("res"));
        Placeholders placeholders = Placeholders.of(declaration)
                .withWritten("androidPermissions", permissions(declaration.uses()))
                .withWritten("androidForegroundService", foregroundServicePurpose(declaration.uses()));
        FilledFiles.fill(Projects.folderFor(workshop.app(), Platform.ANDROID).resolve("AndroidManifest.xml"),
                work.resolve("AndroidManifest.xml"), placeholders);
        writeProperties(declaration, key, work.resolve("jebol.properties"));

        String variant = release ? "Release" : "Debug";
        runNestedBuild(sdk, work, List.of("assemble" + variant, "bundle" + variant));
        collectOutputs(work.resolve(PACKAGES), variant.toLowerCase(Locale.ROOT),
                packageName(declaration, variant.toLowerCase(Locale.ROOT)));
    }

    private static Path workFolderIn(Workshop workshop) {
        return workshop.work().resolve(Platform.ANDROID.folder());
    }

    static Path debugPackage(Workshop workshop, AppDeclaration declaration) {
        return workFolderIn(workshop).resolve(PACKAGES).resolve(packageName(declaration, "debug") + ".apk");
    }

    private static String packageName(AppDeclaration declaration, String variant) {
        return declaration.identity() + "-" + declaration.version() + "-" + variant;
    }

    static String permissions(Map<Service, String> uses) {
        return uses.keySet().stream()
                .flatMap(service -> service.androidPermissions().stream())
                .distinct()
                .map(permission -> "    <uses-permission android:name=" + QUOTE + permission + QUOTE + " />")
                .collect(Collectors.joining("\n"));
    }

    static String foregroundServicePurpose(Map<Service, String> uses) {
        return Optional.ofNullable(uses.get(Service.FOREGROUND_SERVICE)).map(sentence -> """
                        <service android:name="dev.jebol.adapter.android.JebolForegroundService" tools:node="merge">
                            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="%s" tools:replace="android:value" />
                        </service>
                """.formatted(escapedForXml(sentence))).orElse("");
    }

    private static String escapedForXml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace(String.valueOf(QUOTE), "&quot;").replace("'", "&apos;");
    }

    private static void writeResources(AppDeclaration declaration, Path res) {
        BufferedImage icon = IconImage.read(declaration.icon());
        Optional<BufferedImage> foreground = declaration.iconForeground().map(IconImage::read);
        AdaptiveIcon.DENSITIES.forEach((density, size) -> IconSizes.writePng(
                AdaptiveIcon.foreground(icon, foreground, size), size,
                res.resolve("mipmap-" + density + "/ic_launcher_foreground.png")));
        write(res.resolve("mipmap-anydpi-v26/ic_launcher.xml"), """
                <?xml version="1.0" encoding="utf-8"?>
                <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                    <background android:drawable="@color/jebol_icon_background" />
                    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
                </adaptive-icon>
                """);
        write(res.resolve("values/jebol.xml"), """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <string name="jebol_app_name">%s</string>
                    <color name="jebol_icon_background">%s</color>
                </resources>
                """.formatted(androidString(declaration.title()), declaration.colour().hex()));
    }

    private static String androidString(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("'", BACKSLASH + "'").replace(String.valueOf(QUOTE), BACKSLASH + QUOTE);
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private static void writeProperties(AppDeclaration declaration, Optional<SigningKey> key, Path file) {
        Properties properties = new Properties();
        properties.setProperty("identity", declaration.identity());
        properties.setProperty("version", declaration.version());
        properties.setProperty("build", Integer.toString(declaration.build()));
        properties.setProperty("title", declaration.title());
        key.ifPresent(own -> {
            properties.setProperty("storeFile", own.storeFile());
            properties.setProperty("storePassword", own.storePassword());
            properties.setProperty("keyAlias", own.keyAlias());
            properties.setProperty("keyPassword", own.keyPassword());
        });
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            properties.store(writer, null);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private void warnIfTracked(String file) {
        Path asked = workshop.app().resolve(file);
        if (Files.exists(asked) && isTracked(asked)) {
            workshop.warn("warning: " + file + " is tracked by git; a signing key and its passwords belong outside it");
        }
    }

    private boolean isTracked(Path file) {
        try {
            return !workshop.programs().run(List.of("git", "ls-files", "--error-unmatch", file.toString()),
                    workshop.app(), Map.of()).failed();
        } catch (RuntimeException noGit) {
            return false;
        }
    }

    private void runNestedBuild(Path sdk, Path work, List<String> tasks) {
        List<String> command = new ArrayList<>(workshop.gradle().get());
        command.addAll(tasks);
        command.addAll(List.of("-Pjebol.work=" + work, "--console=plain", "--no-configuration-cache"));
        workshop.run(command, Projects.folderFor(workshop.app(), Platform.ANDROID),
                Map.of("ANDROID_HOME", sdk.toString()), "the app's Android build failed");
    }

    private void collectOutputs(Path packages, String variant, String named) {
        Path outputs = Projects.folderFor(workshop.app(), Platform.ANDROID).resolve("build/outputs");
        try {
            Files.createDirectories(packages);
            for (Path folder : List.of(outputs.resolve("apk/" + variant), outputs.resolve("bundle/" + variant))) {
                if (!Files.isDirectory(folder)) {
                    continue;
                }
                try (Stream<Path> made = Files.list(folder)) {
                    for (Path each : made.filter(path -> path.toString().endsWith(".apk") || path.toString().endsWith(".aab")).toList()) {
                        String ending = each.toString().endsWith(".apk") ? ".apk" : ".aab";
                        Path landed = packages.resolve(named + ending);
                        Files.copy(each, landed, StandardCopyOption.REPLACE_EXISTING);
                        workshop.tell("made " + landed);
                    }
                }
            }
        } catch (IOException uncollected) {
            throw new UncheckedIOException(uncollected);
        }
    }
}
