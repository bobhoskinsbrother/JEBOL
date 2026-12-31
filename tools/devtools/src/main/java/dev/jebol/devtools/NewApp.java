package dev.jebol.devtools;

import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.StringValue;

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
import java.util.Arrays;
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

    public static NewApp in(Path folder, Optional<String> title, Optional<String> identity, Set<Platform> platforms) {
        Path placed = folder.toAbsolutePath().normalize();
        String name = Optional.ofNullable(placed.getFileName()).map(Path::toString).orElse("");
        List<String> words = Arrays.stream(name.split(NOT_LETTERS_OR_DIGITS)).filter(word -> !word.isEmpty()).toList();
        return new NewApp(placed, title.orElseGet(() -> titleFrom(words)),
                identity.orElseGet(() -> identityFrom(words)), platforms);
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

    public void write() {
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
            Files.writeString(folder.resolve(".gitignore"), whatGitIgnores());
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
            throw new PackagingRefused(folder + " is a file, so no app was written");
        }
        try (Stream<Path> inside = Files.list(folder)) {
            if (inside.findAny().isPresent()) {
                throw new PackagingRefused(folder + " is not empty, so no app was written");
            }
        } catch (IOException unlisted) {
            throw new UncheckedIOException(unlisted);
        }
    }

    private void requireRightAppReb(Path draft) {
        switch (AppReb.read(draft)) {
            case AppReb.Refused wrong -> throw new PackagingRefused(wrong.faults().stream()
                    .map(fault -> "  " + fault.describe())
                    .collect(Collectors.joining("\n", "no app was written:\n", "")));
            case AppReb.Declared right -> {
                if (!right.declaration().identity().equals(identity) || !right.declaration().uses().isEmpty()) {
                    throw new PackagingRefused("no app was written:\n  id: expected one word, like com.example.notes");
                }
            }
        }
    }

    private void writeAppInto(Path target) throws IOException {
        Files.writeString(target.resolve(AppReb.FILE), describeApp());
        Files.writeString(target.resolve(AppReb.DEFAULT_ENTRY), firstScript());
        Files.writeString(Files.createDirectories(target.resolve("tests")).resolve("first.reb"), firstTest());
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

    private static String firstTest() {
        return """
                Rebol [title: "The app's first test"]

                test "it says hello by name" [
                    fill entry "Ada"
                    click "Say hello"
                    expect [sees "Hello, Ada"]
                    click "Ok"
                    expect [not sees "Hello, Ada"]
                ]
                """;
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

    private static String whatGitIgnores() {
        return """
                /build/
                /android/build/
                /android/.gradle/
                /android/.kotlin/
                android-signing.properties
                ios-signing.properties
                apt-signing.properties
                *.jks
                *.keystore
                *.p12
                .env
                /.jebol/
                /.mcp.json
                """;
    }

    String describeNextSteps(String command) {
        StringBuilder steps = new StringBuilder("""
                Wrote %s in %s. From that folder:
                  %s run            in a window, started again as you save
                """.formatted(title, folder, command));
        if (platforms.contains(Platform.WEB)) {
            steps.append("  ").append(command).append(" run --web      in the browser\n");
        }
        if (platforms.contains(Platform.ANDROID)) {
            steps.append("  ").append(command).append(" run --android  on a phone or an emulator\n");
        }
        if (platforms.contains(Platform.IOS)) {
            steps.append("  ").append(command).append(" run --ios      in the simulator, on a Mac\n");
        }
        steps.append("  ").append(command).append(" test           its tests, which are in tests/\n");
        steps.append("  ").append(command).append(" package       every package this machine can make\n");
        steps.append("  ").append(command).append(" ai --on       lets an LLM such as Claude Code work on it\n")
                .append("Before you give it to anyone, set its id, publisher and contact in app.reb.\n");
        return steps.toString();
    }
}
