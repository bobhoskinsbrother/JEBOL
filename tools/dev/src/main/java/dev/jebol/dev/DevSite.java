package dev.jebol.dev;

import dev.jebol.application.PackagedApp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class DevSite implements ServedApp {

    private static final String PAGE = "index.html";
    private static final String DECLARATION = "app.json";
    private static final String RELOADER = "jebol-dev/reload.js";
    private static final String DEBUGGER = "jebol-dev/editor.js";
    private static final Set<String> MADE_FOR_THE_PAGE = Set.of(PAGE, DECLARATION);
    private static final Pattern HEAD = Pattern.compile("<head\\b[^>]*>", Pattern.CASE_INSENSITIVE);

    private final Path folder;
    private final WatchedFiles app;
    private final SiteDeclaration declaration;
    private final Set<String> ownFiles;
    private final Optional<EditorsPages> editorsPages;
    private final OpenPages pages = new OpenPages();

    private DevSite(Path folder, WatchedFiles app, SiteDeclaration declaration, Set<String> ownFiles,
                    Optional<EditorsPages> editorsPages) {
        this.folder = folder;
        this.app = app;
        this.declaration = declaration;
        this.ownFiles = ownFiles;
        this.editorsPages = editorsPages;
    }

    static boolean isSite(Path folder) {
        return Files.isRegularFile(folder.resolve(PAGE)) && Files.isRegularFile(folder.resolve(DECLARATION));
    }

    static DevSite at(Path folder, WatchedFiles app, Optional<EditorsPages> editorsPages) throws IOException {
        SiteDeclaration declaration = readDeclaration(folder);
        try (Stream<Path> walked = Files.walk(folder)) {
            Set<String> ownFiles = walked.filter(Files::isRegularFile)
                    .map(file -> folder.relativize(file).toString().replace('\\', '/'))
                    .filter(Predicate.not(declaration.packagedFiles()::contains))
                    .collect(Collectors.toUnmodifiableSet());
            return new DevSite(folder, app, declaration, ownFiles, editorsPages);
        }
    }

    @Override
    public Optional<byte[]> read(String name) throws IOException {
        return switch (name) {
            case "", PAGE -> Optional.of(readPage());
            case DECLARATION -> Optional.of(writeDeclaration());
            case RELOADER -> Optional.of(readScript("reload.js"));
            case DEBUGGER -> Optional.of(readScript("editor.js"));
            default -> ownFiles.contains(name) ? readOwn(name) : app.readGiven(name);
        };
    }

    @Override
    public Optional<OpenPages> pages() {
        return Optional.of(pages);
    }

    @Override
    public Optional<EditorsPages> editorsPages() {
        return editorsPages;
    }

    private static SiteDeclaration readDeclaration(Path folder) throws IOException {
        try {
            return new SiteDeclaration(Files.readAllBytes(folder.resolve(DECLARATION)));
        } catch (IllegalArgumentException unread) {
            throw new IllegalArgumentException(
                    folder.resolve(DECLARATION) + " cannot be read: " + unread.getMessage(), unread);
        }
    }

    private byte[] writeDeclaration() throws IOException {
        Map<Boolean, List<String>> byWhetherTheyAreTests = app.listGiven().stream()
                .filter(name -> !MADE_FOR_THE_PAGE.contains(name) && !ownFiles.contains(name))
                .collect(Collectors.partitioningBy(PackagedApp::isOfTests));
        return declaration.writeNaming(byWhetherTheyAreTests.get(false), byWhetherTheyAreTests.get(true));
    }

    private byte[] readPage() throws IOException {
        String page = Files.readString(folder.resolve(PAGE));
        String reloader = """
                <script src="%s" data-start="%s"></script>
                """.formatted(RELOADER, pages.currentStart()) + editorsPages.map(DevSite::writeDebuggerScript).orElse("");
        Matcher head = HEAD.matcher(page);
        int beforeEveryOtherScript = head.find() ? head.end() : page.length();
        return new StringBuilder(page).insert(beforeEveryOtherScript, reloader).toString()
                .getBytes(StandardCharsets.UTF_8);
    }

    private static String writeDebuggerScript(EditorsPages debugged) {
        return """
                <script src="%s" data-page="%s" data-folder="%s"></script>
                """.formatted(DEBUGGER, debugged.identifyNextPage(), debugged.folder());
    }

    private Optional<byte[]> readOwn(String name) throws IOException {
        try {
            return Optional.of(Files.readAllBytes(folder.resolve(name)));
        } catch (NoSuchFileException beingMadeAgain) {
            return Optional.empty();
        }
    }

    private static byte[] readScript(String name) throws IOException {
        try (InputStream script = Objects.requireNonNull(DevSite.class.getResourceAsStream(name))) {
            return script.readAllBytes();
        }
    }
}
