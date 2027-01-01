package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

record DevtoolsDownloads(Path packages, Path downloads, Platform platform, String processor) {

    private static final String NAME = "jebol-devtools-";

    public static void main(String[] arguments) {
        try {
            new DevtoolsDownloads(Path.of(arguments[0]), Path.of(arguments[1]), Platform.runningHere(),
                    nameProcessor(System.getProperty("os.arch"))).gather().forEach(System.out::println);
        } catch (PackagingRefused refused) {
            System.err.println(refused.getMessage());
            System.exit(1);
        }
    }

    static String nameProcessor(String javasName) {
        return javasName.equals("aarch64") ? "arm64" : "x64";
    }

    List<Path> gather() {
        try {
            Files.createDirectories(downloads);
            return switch (platform) {
                case WINDOWS -> List.of(take(".zip", "windows", ".zip"), take(".exe", "windows", "-setup.exe"));
                case MACOS -> List.of(zipApp());
                default -> List.of(take(".deb", "ubuntu", ".deb"));
            };
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private Path take(String madeEnding, String system, String ending) throws IOException {
        Path download = nameDownload(system, ending);
        Files.copy(findOnly(madeEnding), download, StandardCopyOption.REPLACE_EXISTING);
        return withChecksum(download);
    }

    private Path zipApp() throws IOException {
        Path download = nameDownload("mac", ".zip");
        Files.deleteIfExists(download);
        Programs.Outcome zipped = new OwnPrograms().run(List.of("ditto", "-c", "-k", "--keepParent",
                findOnly(".app").toString(), download.toString()), downloads, Map.of());
        if (zipped.failed()) {
            throw new PackagingRefused("ditto did not zip the app: " + zipped.output());
        }
        return withChecksum(download);
    }

    private Path nameDownload(String system, String ending) {
        return downloads.resolve(NAME + system + "-" + processor + ending);
    }

    private Path findOnly(String ending) throws IOException {
        try (Stream<Path> made = Files.list(packages)) {
            List<Path> found = made.filter(each -> each.getFileName().toString().endsWith(ending)).toList();
            if (found.size() != 1) {
                throw new PackagingRefused("one package that ends with " + ending + " is given out, and " + packages
                        + " has " + found.size());
            }
            return found.getFirst();
        }
    }

    private static Path withChecksum(Path download) throws IOException {
        Files.writeString(download.resolveSibling(download.getFileName() + ".sha256"),
                Checksum.sha256(download) + "  " + download.getFileName() + "\n");
        return download;
    }
}
