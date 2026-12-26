package dev.jebol.ios;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.host.FileInformation;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Value;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

final class IosPickedFiles implements FilePort {

    static final String MOUNT_FOLDER = "/picked/";

    private static final String FIELD_SEPARATOR = "\t";
    private static final String FOLDER = "folder";
    private static final int FIELDS = 4;

    private final Path table;

    IosPickedFiles(Path table) {
        this.table = table;
    }

    static Path tableBeside(Path root) {
        return root.resolveSibling(root.getFileName() + "-picks");
    }

    private record Pick(long number, String name, Path real, boolean isFolder) {
    }

    private record Place(String written, Optional<Pick> pick, Optional<String> within) {

        boolean isMount() {
            return pick.isEmpty();
        }

        boolean isPickFolder() {
            return pick.isPresent() && within.isEmpty();
        }

        FilePort port() {
            Pick picked = pick.orElseThrow();
            return FileSystemPort.rootFileSystem(picked.isFolder() ? picked.real() : picked.real().getParent());
        }

        String inner() {
            return within.orElseThrow();
        }
    }

    @Override
    public byte[] readBytes(String path) {
        Place place = locateInside(path, "cannot read ");
        return place.port().readBytes(place.inner());
    }

    @Override
    public void write(String path, byte[] contents) {
        Place place = locateInside(path, "cannot write ");
        place.port().write(place.inner(), contents);
    }

    @Override
    public void writeAt(String path, long position, byte[] contents) {
        Place place = locateInside(path, "cannot write ");
        place.port().writeAt(place.inner(), position, contents);
    }

    @Override
    public void appendTo(String path, byte[] contents) {
        Place place = locateInside(path, "cannot append to ");
        place.port().appendTo(place.inner(), contents);
    }

    @Override
    public boolean exists(String path) {
        return locate(path).map(place -> place.within.isEmpty() || place.port().exists(place.inner())).orElse(false);
    }

    @Override
    public String workingDirectory() {
        return MOUNT_FOLDER;
    }

    @Override
    public String hostPath(String path) {
        return locate(path).filter(place -> place.within.isPresent())
                .map(place -> place.port().hostPath(place.inner()))
                .orElse(path);
    }

    @Override
    public Optional<String> findScriptPath(String hostPath) {
        return Optional.empty();
    }

    @Override
    public void changeDirectory(String path) {
        if (!isDirectory(path)) {
            throw new Denied("cannot-open", path + " is not a directory", path);
        }
    }

    @Override
    public void makeDirectory(String path, boolean andItsParents) {
        Place place = locate(path).orElseThrow(() -> refuseCreating(path));
        if (place.within.isEmpty()) {
            return;
        }
        place.port().makeDirectory(place.inner(), andItsParents);
    }

    @Override
    public boolean delete(String path) {
        Optional<Place> found = locate(path);
        if (found.isEmpty()) {
            return false;
        }
        Place place = found.get();
        if (place.within.isEmpty()) {
            throw new Denied("no-delete", "cannot delete " + path, path);
        }
        return place.port().delete(place.inner());
    }

    @Override
    public void rename(String from, String to) {
        Place source = locateInside(from, "cannot rename ");
        Place target = locateInside(to, "cannot rename to ");
        if (source.pick.orElseThrow().number() != target.pick.orElseThrow().number()) {
            throw new Denied("cannot-open", "cannot move " + from + " out of the folder it was picked in", from);
        }
        source.port().rename(source.inner(), target.inner());
    }

    @Override
    public List<String> listFileNames(String path) {
        Place place = locate(path).orElseThrow(() -> new Denied("cannot-open", "there is no " + path, path));
        if (place.isMount()) {
            return readTable().keySet().stream().map(number -> number + "/").toList();
        }
        if (place.isPickFolder()) {
            Pick picked = place.pick.orElseThrow();
            return List.of(picked.name() + (picked.isFolder() ? "/" : ""));
        }
        return place.port().listFileNames(place.inner());
    }

    @Override
    public boolean isDirectory(String path) {
        return locate(path).map(place -> place.within.isEmpty() || place.port().isDirectory(place.inner()))
                .orElse(false);
    }

    @Override
    public Value resolvedFile(String path) {
        return exists(path) ? FileValue.of(absolute(path)) : NoneValue.none();
    }

    @Override
    public String locationFor(String path) {
        return absolute(path);
    }

    @Override
    public Optional<FileInformation> describe(String path) {
        Optional<Place> found = locate(path);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Place place = found.get();
        if (place.within.isEmpty()) {
            return Optional.of(new FileInformation(place.written(), true,
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
        }
        return place.port().describe(place.inner()).map(information -> new FileInformation(place.written(),
                information.isDirectory(), information.size(), information.modified(),
                information.accessed(), information.created()));
    }

    private Place locateInside(String path, String refusal) {
        return locate(path).filter(place -> place.within.isPresent())
                .orElseThrow(() -> new Denied("cannot-open", refusal + path, path));
    }

    private Optional<Place> locate(String path) {
        String written = absolute(path);
        if (!written.startsWith(MOUNT_FOLDER)) {
            return written.equals(MOUNT_FOLDER.substring(0, MOUNT_FOLDER.length() - 1))
                    ? Optional.of(new Place(written, Optional.empty(), Optional.empty()))
                    : Optional.empty();
        }
        String under = written.substring(MOUNT_FOLDER.length());
        if (under.isEmpty()) {
            return Optional.of(new Place(written, Optional.empty(), Optional.empty()));
        }
        int slash = under.indexOf('/');
        String number = slash < 0 ? under : under.substring(0, slash);
        Optional<Pick> pick = findPick(number);
        if (pick.isEmpty()) {
            return Optional.empty();
        }
        String rest = slash < 0 ? "" : under.substring(slash + 1);
        if (rest.isEmpty()) {
            return Optional.of(new Place(written, pick, Optional.empty()));
        }
        return within(pick.get(), rest).map(inner -> new Place(written, pick, Optional.of(inner)));
    }

    private static Optional<String> within(Pick picked, String rest) {
        String name = picked.name();
        if (picked.isFolder()) {
            if (rest.equals(name) || rest.equals(name + "/")) {
                return Optional.of("/");
            }
            return rest.startsWith(name + "/") ? Optional.of("/" + rest.substring(name.length() + 1)) : Optional.empty();
        }
        return rest.equals(name) ? Optional.of("/" + name) : Optional.empty();
    }

    private Optional<Pick> findPick(String written) {
        try {
            return Optional.ofNullable(readTable().get(Long.parseLong(written)));
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
    }

    private Map<Long, Pick> readTable() {
        Map<Long, Pick> read = new TreeMap<>();
        if (!Files.exists(table)) {
            return read;
        }
        try {
            for (String line : Files.readAllLines(table, StandardCharsets.UTF_8)) {
                String[] fields = line.split(FIELD_SEPARATOR, -1);
                if (fields.length == FIELDS) {
                    long number = Long.parseLong(fields[0]);
                    read.put(number, new Pick(number, fields[1], Path.of(fields[2]), fields[3].equals(FOLDER)));
                }
            }
        } catch (IOException | NumberFormatException unreadable) {
            throw new Denied("cannot-open", "the picked files cannot be read: " + unreadable.getMessage());
        }
        return read;
    }

    private static String absolute(String path) {
        return path.startsWith("/") ? path : MOUNT_FOLDER + path;
    }

    private static Denied refuseCreating(String path) {
        return new Denied("no-create", "cannot make a directory at " + path, path, Optional.empty());
    }
}
