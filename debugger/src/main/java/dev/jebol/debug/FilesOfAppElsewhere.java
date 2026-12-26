package dev.jebol.debug;

import dev.jebol.application.Interpreter;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

public final class FilesOfAppElsewhere implements SourceFiles {

    private static final String TOP_OF_FILES = "/";
    private static final Pattern ON_WINDOWS = Pattern.compile("(?:[A-Za-z]:|\\\\)\\\\.*");

    private final List<String> foldersThere;
    private final boolean isThereWindows;
    private final Function<String, Optional<String>> readApp;

    public FilesOfAppElsewhere(List<String> namesOfFolderThere, Function<String, Optional<String>> readApp) {
        this.isThereWindows = ON_WINDOWS.matcher(namesOfFolderThere.get(0)).matches();
        this.foldersThere = List.copyOf(namesOfFolderThere);
        this.readApp = readApp;
    }

    @Override
    public Optional<String> findPath(Interpreter running, String address) {
        return findPath(address);
    }

    Optional<String> findPath(String address) {
        return Optional.of(address)
                .filter(held -> held.startsWith(TOP_OF_FILES))
                .map(held -> held.substring(TOP_OF_FILES.length()))
                .filter(name -> readApp.apply(name).isPresent())
                .map(this::pathThere);
    }

    @Override
    public String identify(String path) {
        return findName(path).map(this::pathThere).orElse(path);
    }

    @Override
    public Optional<String> read(String path) {
        return findName(path).flatMap(readApp);
    }

    private String pathThere(String name) {
        return startOfNamesIn(foldersThere.get(0)) + (isThereWindows ? name.replace('/', '\\') : name);
    }

    private Optional<String> findName(String path) {
        String written = isThereWindows ? path.replace('/', '\\') : path;
        for (String folder : foldersThere) {
            String start = startOfNamesIn(folder);
            if (written.regionMatches(isThereWindows, 0, start, 0, start.length())) {
                String name = written.substring(start.length());
                return Optional.of(isThereWindows ? name.replace('\\', '/') : name);
            }
        }
        return Optional.empty();
    }

    private String startOfNamesIn(String folder) {
        String separator = isThereWindows ? "\\" : "/";
        return folder.endsWith(separator) ? folder : folder + separator;
    }
}
