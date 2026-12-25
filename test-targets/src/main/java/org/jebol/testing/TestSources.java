package org.jebol.testing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class TestSources {

    private static final Set<String> NEVER_SEARCHED = Set.of("build", ".gradle", ".git", ".claude", ".kotlin",
            "rebol3-source", "test-history", "node_modules", "spikes");
    private static final Pattern TEST_SOURCE_FOLDER = Pattern.compile(
            ".*/src/(unitTest|functionalTest|endToEndTest|networkTest|testFixtures|androidTest)/.*"
                    + "|.*/android/endtoend/src/.*");
    private static final Pattern ANOTHER_WAY_TO_CHOOSE_A_TARGET = Pattern.compile(
            "@(EnabledOnOs|DisabledOnOs|EnabledIf|DisabledIf|EnabledOnJre|DisabledOnJre)\\b");
    private static final Pattern AN_ASSUMPTION = Pattern.compile(
            "\\bassum(eTrue|eFalse|ingThat)\\(|\\bAssumptions\\.|TestAbortedException");
    private static final Pattern A_BRANCH_ON_THE_SYSTEM = Pattern.compile(
            "File\\.separatorChar\\s*==|getProperty\\(\"os\\.name\"[^)]*\\)\\s*\\.(startsWith|equals|contains|toLowerCase)"
                    + "|Build\\.(HARDWARE|VERSION)");
    private static final Pattern A_REASON_LEFT_EMPTY = Pattern.compile("because\\s*=\\s*\"\\s*\"");
    private static final String A_LIST_OF_WHAT_A_DEVICE_SKIPS = "not-on-a-device";

    private final Path root;
    private final List<Path> files;

    private TestSources(Path root, List<Path> files) {
        this.root = root;
        this.files = files;
    }

    public static TestSources in(Path root, String... foldersOfOtherBuilds) {
        Set<String> skipped = new HashSet<>(NEVER_SEARCHED);
        skipped.addAll(Set.of(foldersOfOtherBuilds));
        try (Stream<Path> walked = Files.walk(root)) {
            return new TestSources(root, walked
                    .filter(path -> !isIn(skipped, root.relativize(path)))
                    .filter(Files::isRegularFile)
                    .filter(path -> TEST_SOURCE_FOLDER.matcher("/" + slashed(root.relativize(path))).matches())
                    .toList());
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    public List<String> paths() {
        return files.stream().map(file -> slashed(root.relativize(file))).toList();
    }

    public List<String> targetsChosenByJunitConditions() {
        return linesMatching(ANOTHER_WAY_TO_CHOOSE_A_TARGET, file -> true);
    }

    public List<String> assumptions() {
        return linesMatching(AN_ASSUMPTION, file -> true);
    }

    public List<String> branchesOnSystem() {
        return linesMatching(A_BRANCH_ON_THE_SYSTEM, file -> !("/" + slashed(root.relativize(file))).contains("/src/testFixtures/"));
    }

    public List<String> emptyReasons() {
        return linesMatching(A_REASON_LEFT_EMPTY, file -> true);
    }

    public List<String> listsOfSkippedTests() {
        List<String> found = new ArrayList<>(paths().stream()
                .filter(path -> path.substring(path.lastIndexOf('/') + 1).contains(A_LIST_OF_WHAT_A_DEVICE_SKIPS))
                .toList());
        found.addAll(linesMatching(Pattern.compile(Pattern.quote(A_LIST_OF_WHAT_A_DEVICE_SKIPS)), file -> true));
        return found;
    }

    private List<String> linesMatching(Pattern pattern, Predicate<Path> searched) {
        List<String> found = new ArrayList<>();
        for (Path file : files) {
            if (!isCode(file) || !searched.test(file)) {
                continue;
            }
            List<String> lines = readLines(file);
            for (int index = 0; index < lines.size(); index++) {
                if (pattern.matcher(lines.get(index)).find()) {
                    found.add(file + ":" + (index + 1) + ": " + lines.get(index).strip());
                }
            }
        }
        return found;
    }

    private static boolean isIn(Set<String> folders, Path path) {
        for (Path part : path) {
            if (folders.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCode(Path file) {
        return file.toString().endsWith(".java") || file.toString().endsWith(".kt");
    }

    private static String slashed(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static List<String> readLines(Path file) {
        try {
            return Files.readAllLines(file);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
