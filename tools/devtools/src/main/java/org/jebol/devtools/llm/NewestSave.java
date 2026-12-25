package org.jebol.devtools.llm;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

final class NewestSave extends SimpleFileVisitor<Path> {

    private static final String MADE = "build";
    private static final String HIDDEN = ".";
    private static final Duration WORTH_TELLING = Duration.ofMinutes(2);

    private final Path folder;
    private FileTime newest = FileTime.fromMillis(0);
    private Path file;

    private NewestSave(Path folder) {
        this.folder = folder;
        this.file = folder;
    }

    static Optional<String> describe(Path folder) {
        NewestSave newest = new NewestSave(folder);
        try {
            Files.walkFileTree(folder, newest);
        } catch (IOException unread) {
            return Optional.empty();
        }
        Duration since = Duration.between(newest.newest.toInstant(), Instant.now());
        return since.isNegative() || since.compareTo(WORTH_TELLING) > 0 ? Optional.empty()
                : Optional.of(TestOutcome.describeTime(since.toMillis()) + " after "
                        + folder.relativize(newest.file).toString().replace('\\', '/') + " was saved");
    }

    @Override
    public FileVisitResult preVisitDirectory(Path visited, BasicFileAttributes attributes) {
        String name = visited.getFileName().toString();
        return !visited.equals(folder) && (name.equals(MADE) || name.startsWith(HIDDEN))
                ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path visited, BasicFileAttributes attributes) {
        if (attributes.lastModifiedTime().compareTo(newest) > 0) {
            newest = attributes.lastModifiedTime();
            file = visited;
        }
        return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFileFailed(Path gone, IOException why) {
        return FileVisitResult.CONTINUE;
    }
}
