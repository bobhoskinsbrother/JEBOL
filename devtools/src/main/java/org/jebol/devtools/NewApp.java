package org.jebol.devtools;

import org.jebol.domain.value.Molder;
import org.jebol.domain.value.StringValue;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record NewApp(Path folder, String title, String identity, Set<Platform> platforms) {

    private static final Colour BLUE = new Colour(0, 120, 215);
    private static final String ICON = "icon.png";
    private static final String NOT_LETTERS_OR_DIGITS = "[^A-Za-z0-9]+";
    private static final List<String> WRAPPER = List.of("gradlew", "gradlew.bat",
            "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties",
            "gradle/gradle-daemon-jvm.properties");

    public static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Refused(String because) {
            super(because);
        }
    }

    public static NewApp in(Path folder, Optional<String> title, Optional<String> identity, Set<Platform> platforms) {
        Path placed = folder.toAbsolutePath().normalize();
        List<String> words = Arrays.stream(placed.getFileName().toString().split(NOT_LETTERS_OR_DIGITS))
                .filter(word -> !word.isEmpty()).toList();
        return new NewApp(placed, title.orElseGet(() -> titleFrom(words)),
                identity.orElseGet(() -> identityFrom(words)), platforms);
    }

    public static void main(String[] arguments) {
        Path jebol = Path.of(arguments[0]);
        Set<Platform> platforms = Arrays.stream(arguments[4].split(","))
                .map(Platform::inFolder)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Platform.class)));
        NewApp app = in(Path.of(arguments[1]), given(arguments[2]), given(arguments[3]), platforms);
        try {
            app.writeUsing(jebol);
        } catch (Refused refused) {
            System.err.println(refused.getMessage());
            System.exit(1);
        }
        System.out.print(app.describeNextSteps());
    }

    private static Optional<String> given(String argument) {
        return Optional.of(argument).filter(text -> !text.isBlank());
    }

    private static String titleFrom(List<String> words) {
        return words.isEmpty() ? "My App" : words.stream()
                .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
                .collect(Collectors.joining(" "));
    }

    private static String identityFrom(List<String> words) {
        String name = String.join("", words).toLowerCase(Locale.ROOT);
        boolean startsWithLetter = !name.isEmpty() && Character.isLetter(name.charAt(0));
        return "com.example." + (startsWithLetter ? name : "app" + name);
    }

    public void writeUsing(Path jebol) {
        requireNothingThere();
        try {
            Path draft = Files.createTempDirectory("jebol-new-app");
            try {
                writeAppInto(draft);
                requireRightAppReb(draft);
            } finally {
                AppFiles.deleteRecursively(draft);
            }
            writeAppInto(Files.createDirectories(folder));
            writeBuild(jebol);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
        platforms.forEach(platform -> Projects.generate(folder, platform));
    }

    private void requireNothingThere() {
        if (!Files.exists(folder)) {
            return;
        }
        if (!Files.isDirectory(folder)) {
            throw new Refused(folder + " is a file, so no app was written");
        }
        try (Stream<Path> inside = Files.list(folder)) {
            if (inside.findAny().isPresent()) {
                throw new Refused(folder + " is not empty, so no app was written");
            }
        } catch (IOException unlisted) {
            throw new UncheckedIOException(unlisted);
        }
    }

    private void requireRightAppReb(Path draft) {
        switch (AppReb.read(draft)) {
            case AppReb.Refused wrong -> throw new Refused(wrong.faults().stream()
                    .map(fault -> "  " + fault.describe())
                    .collect(Collectors.joining("\n", "no app was written:\n", "")));
            case AppReb.Declared right -> {
                if (!right.declaration().identity().equals(identity) || !right.declaration().uses().isEmpty()) {
                    throw new Refused("no app was written:\n  id: expected one word, like com.example.notes");
                }
            }
        }
    }

    private void writeAppInto(Path target) throws IOException {
        Files.writeString(target.resolve(AppReb.FILE), describeApp());
        Files.writeString(target.resolve(AppReb.DEFAULT_ENTRY), firstScript());
        ImageIO.write(drawIcon(), "png", target.resolve(ICON).toFile());
    }

    private String describeApp() {
        return """
                title:     %s
                id:        %s
                version:   1.0.0
                build:     1
                icon:      %%%s
                summary:   "What this app does, in a sentence"
                publisher: "Your name"
                contact:   you@example.com
                category:  utility
                colour:    %s
                """.formatted(moldedTitle(), identity, ICON, BLUE.tuple());
    }

    private String firstScript() {
        return """
                Rebol [title: %1$s]

                print "The app has started"

                view/options [
                    title %1$s
                    text "Your name:"
                    entry: field
                    button "Say hello" do [alert ajoin ["Hello, " get-face entry]]
                ] [title: %1$s]
                """.formatted(moldedTitle());
    }

    private String moldedTitle() {
        return Molder.mold(StringValue.of(title));
    }

    private BufferedImage drawIcon() {
        int size = AppReb.SMALLEST_ICON;
        BufferedImage icon = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D painting = icon.createGraphics();
        painting.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        painting.setColor(new Color(BLUE.rgb()));
        painting.fillRect(0, 0, size, size);
        painting.setColor(Color.WHITE);
        String initial = title.isBlank() ? "" : title.strip().substring(0, title.strip().offsetByCodePoints(0, 1));
        GlyphVector letter = new Font(Font.SANS_SERIF, Font.BOLD, size * 5 / 8)
                .createGlyphVector(painting.getFontRenderContext(), initial.toUpperCase(Locale.ROOT));
        Rectangle2D ink = letter.getVisualBounds();
        painting.drawGlyphVector(letter, (float) (size / 2.0 - ink.getCenterX()), (float) (size / 2.0 - ink.getCenterY()));
        painting.dispose();
        return icon;
    }

    private void writeBuild(Path jebol) throws IOException {
        Files.writeString(folder.resolve("settings.gradle.kts"), """
                pluginManagement {
                    repositories {
                        maven(url = uri("%s"))
                        gradlePluginPortal()
                        mavenCentral()
                    }
                }

                rootProject.name = "%s"
                """.formatted(addressInKotlin(jebol.resolve("build/devtools-repo")), projectName()));
        Files.writeString(folder.resolve("build.gradle.kts"), """
                plugins {
                    id("org.jebol.devtools") version "3.22.5"
                }
                """);
        Files.writeString(folder.resolve(".gitignore"), """
                /build/
                /.gradle/
                /.kotlin/
                android-signing.properties
                ios-signing.properties
                *.jks
                *.keystore
                *.p12
                .env
                """);
        writePlatformsToSkip();
        for (String file : WRAPPER) {
            Path landing = folder.resolve(file);
            Files.createDirectories(landing.getParent());
            Files.copy(jebol.resolve(file), landing, StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    private void writePlatformsToSkip() throws IOException {
        String skipped = Arrays.stream(Platform.values())
                .filter(platform -> !platforms.contains(platform))
                .map(Platform::folder)
                .collect(Collectors.joining(","));
        if (!skipped.isEmpty()) {
            Files.writeString(folder.resolve("gradle.properties"), "jebol.skip=" + skipped + "\n");
        }
    }

    private static String addressInKotlin(Path repository) {
        return repository.toUri().toString().replace("$", "%24");
    }

    private String projectName() {
        String name = folder.getFileName().toString().replaceAll("[^A-Za-z0-9_-]+", "-");
        return name.isBlank() ? "app" : name;
    }

    private String describeNextSteps() {
        String gradle = Platform.runningHere() == Platform.WINDOWS ? "gradlew" : "./gradlew";
        StringBuilder steps = new StringBuilder("""
                Wrote %s in %s. From that folder:
                  %s runApp            in a window, started again as you save
                """.formatted(title, folder, gradle));
        if (platforms.contains(Platform.WEB)) {
            steps.append("  ").append(gradle).append(" runApp --web      in the browser\n");
        }
        if (platforms.contains(Platform.ANDROID)) {
            steps.append("  ").append(gradle).append(" runApp --android  on a phone or an emulator\n");
        }
        if (platforms.contains(Platform.IOS)) {
            steps.append("  ").append(gradle).append(" runApp --ios      in the simulator, on a Mac\n");
        }
        steps.append("  ").append(gradle).append(" packageAll        every package this machine can make\n")
                .append("Before you give it to anyone, set its id, publisher and contact in app.reb.\n");
        return steps.toString();
    }
}
