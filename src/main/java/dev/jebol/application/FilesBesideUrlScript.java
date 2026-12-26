package dev.jebol.application;

import dev.jebol.domain.host.FileInformation;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class FilesBesideUrlScript implements FilePort {

    public record Place(String scriptUrl, String folder) {
    }

    public interface LocalUse {

        LocalUse UNWATCHED = new LocalUse() {

            @Override
            public void wasRead(String hostPath, byte[] contents) {
            }

            @Override
            public void willChange(String hostPath) {
            }
        };

        void wasRead(String hostPath, byte[] contents);

        void willChange(String hostPath);
    }

    private final FilePort local;
    private final String folder;
    private final UrlRoot root;
    private final Map<String, Optional<byte[]>> fetched = new ConcurrentHashMap<>();
    private Function<String, Optional<byte[]>> fetching = url -> Optional.empty();
    private Optional<String> workingFolderAtUrl = Optional.empty();
    private final LocalUse localUse;

    public FilesBesideUrlScript(FilePort local, Place place) {
        this(local, place, LocalUse.UNWATCHED);
    }

    public FilesBesideUrlScript(FilePort local, Place place, LocalUse localUse) {
        this(local, ScriptPaths.directory(place.folder()), UrlRoot.holding(place.scriptUrl()), localUse);
    }

    private FilesBesideUrlScript(FilePort local, String folder, UrlRoot root, LocalUse localUse) {
        this.local = local;
        this.folder = folder;
        this.root = root;
        this.localUse = localUse;
    }

    public FilesBesideUrlScript copyOver(FilePort anotherLocal) {
        FilesBesideUrlScript copy = new FilesBesideUrlScript(anotherLocal, folder, root, localUse);
        copy.fetched.putAll(fetched);
        copy.workingFolderAtUrl = workingFolderAtUrl;
        return copy;
    }

    @Override
    public void fetchThrough(Function<String, Optional<byte[]>> fetch) {
        this.fetching = fetch;
    }

    @Override
    public boolean comesFromUrl(String path) {
        return findFromUrl(path).isPresent();
    }

    @Override
    public byte[] readBytes(String path) {
        return findFromUrl(path).orElseGet(() -> readLocal(path));
    }

    private byte[] readLocal(String path) {
        byte[] contents = local.readBytes(localPath(path));
        localUse.wasRead(hostPath(path), contents);
        return contents;
    }

    @Override
    public void write(String path, byte[] contents) {
        refuseIfAboveRoot(path);
        prepareChange(path);
        local.write(localPath(path), contents);
    }

    @Override
    public void writeAt(String path, long position, byte[] contents) {
        copyFromUrlBeforeChange(path);
        local.writeAt(localPath(path), position, contents);
    }

    @Override
    public void appendTo(String path, byte[] contents) {
        copyFromUrlBeforeChange(path);
        local.appendTo(localPath(path), contents);
    }

    @Override
    public void finishWriting(String path) {
        local.finishWriting(localPath(path));
    }

    @Override
    public Held holdOpen(String path) {
        return local.holdOpen(localPath(path));
    }

    @Override
    public boolean exists(String path) {
        return findFromUrl(path).isPresent() || isKnownFolder(absolute(path)) || local.exists(localPath(path));
    }

    @Override
    public String workingDirectory() {
        return workingFolderAtUrl.orElseGet(local::workingDirectory);
    }

    @Override
    public String hostPath(String path) {
        return local.hostPath(localPath(path));
    }

    @Override
    public Optional<String> findScriptPath(String hostPath) {
        return local.findScriptPath(hostPath);
    }

    @Override
    public void acceptFileFromOutsideRoot(String hostFile) {
        local.acceptFileFromOutsideRoot(hostFile);
    }

    @Override
    public void changeDirectory(String path) {
        String target = ScriptPaths.directory(absolute(path));
        if (isKnownFolder(target) && !local.isDirectory(target)) {
            workingFolderAtUrl = Optional.of(target);
            return;
        }
        local.changeDirectory(localPath(path));
        workingFolderAtUrl = Optional.empty();
    }

    @Override
    public void makeDirectory(String path, boolean andItsParents) {
        makeLocalFolderFor(path);
        local.makeDirectory(localPath(path), andItsParents);
    }

    @Override
    public boolean delete(String path) {
        refuseIfFromUrl(path);
        return local.delete(localPath(path));
    }

    @Override
    public void rename(String from, String to) {
        refuseIfAboveRoot(to);
        refuseIfFromUrl(from);
        prepareChange(to);
        local.rename(localPath(from), localPath(to));
    }

    @Override
    public List<String> listFileNames(String path) {
        return local.listFileNames(localPath(path));
    }

    @Override
    public boolean ignoresCaseInNames() {
        return local.ignoresCaseInNames();
    }

    @Override
    public boolean isDirectory(String path) {
        return isKnownFolder(absolute(path)) || local.isDirectory(localPath(path));
    }

    @Override
    public Value resolvedFile(String path) {
        return findFromUrl(path).isPresent()
                ? FileValue.of(absolute(path))
                : local.resolvedFile(localPath(path));
    }

    @Override
    public String locationFor(String path) {
        return findFromUrl(path).isPresent() ? absolute(path) : local.locationFor(localPath(path));
    }

    @Override
    public String sourceAddressFor(String path) {
        return findFromUrl(path).isPresent()
                ? root.address(relative(absolute(path)))
                : local.sourceAddressFor(localPath(path));
    }

    @Override
    public Optional<FileInformation> describe(String path) {
        return findFromUrl(path)
                .map(contents -> FileInformation.describeFile(
                        ScriptPaths.relativeTo(workingDirectory(), absolute(path)), contents.length,
                        Optional.empty(), Optional.empty(), Optional.empty()))
                .or(() -> local.describe(localPath(path)));
    }

    private Optional<byte[]> findFromUrl(String path) {
        refuseIfAboveRoot(path);
        if (path.isEmpty() || path.endsWith("/")) {
            return Optional.empty();
        }
        String target = absolute(path);
        if (path.startsWith("/")) {
            return usesLocalCopy(target) ? Optional.empty() : fetched.getOrDefault(target, Optional.empty());
        }
        if (!target.startsWith(folder) || usesLocalCopy(target) || local.isDirectory(target)
                || isKnownFolder(target)) {
            return Optional.empty();
        }
        if (!fetched.containsKey(target)) {
            fetched.put(target, fetching.apply(root.address(relative(target))));
        }
        return fetched.get(target);
    }

    private boolean usesLocalCopy(String target) {
        return !ScriptPaths.isScript(target) && local.exists(target);
    }

    private void refuseIfAboveRoot(String path) {
        if (path.startsWith("/") || !workingDirectory().startsWith(folder)
                || ScriptPaths.directory(absolute(path)).startsWith(folder)) {
            return;
        }
        String address = root.address(ScriptPaths.relativeTo(folder, workingDirectory()) + path);
        throw new Raised(ErrorValue.of(ErrorCategory.ACCESS, Denied.SECURITY,
                "a script cannot reach above the folder its url is in", UrlValue.of(address)));
    }

    private void prepareChange(String path) {
        if (ScriptPaths.isScript(path)) {
            refuseIfFromUrl(path);
        }
        makeLocalFolderFor(path);
        localUse.willChange(hostPath(path));
    }

    private void copyFromUrlBeforeChange(String path) {
        prepareChange(path);
        findFromUrl(path).ifPresent(contents -> local.write(localPath(path), contents));
    }

    private void refuseIfFromUrl(String path) {
        if (findFromUrl(path).isPresent()) {
            throw new Denied(Denied.READ_ONLY, "a file at the script's url cannot be changed: " + path, path);
        }
    }

    private void makeLocalFolderFor(String path) {
        String parent = ScriptPaths.parent(absolute(path));
        if (isKnownFolder(parent) && !local.isDirectory(parent)) {
            local.makeDirectory(parent, true);
        }
    }

    private boolean isKnownFolder(String target) {
        return listKnownFolders().contains(ScriptPaths.directory(target));
    }

    private Set<String> listKnownFolders() {
        Set<String> folders = new HashSet<>();
        fetched.forEach((file, contents) -> {
            String parent = ScriptPaths.parent(file);
            while (contents.isPresent() && !parent.equals(folder) && folders.add(parent)) {
                parent = ScriptPaths.parent(parent);
            }
        });
        return folders;
    }

    private String relative(String target) {
        return target.substring(folder.length());
    }

    private String absolute(String path) {
        return ScriptPaths.absolute(workingDirectory(), path);
    }

    private String localPath(String path) {
        refuseIfAboveRoot(path);
        return workingFolderAtUrl.isPresent() ? absolute(path) : path;
    }
}
