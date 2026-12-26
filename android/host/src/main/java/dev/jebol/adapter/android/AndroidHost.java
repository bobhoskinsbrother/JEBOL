package dev.jebol.adapter.android;

import android.content.Context;
import android.security.NetworkSecurityPolicy;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.adapter.host.JavaSecureTransport;
import dev.jebol.adapter.host.JavaSocket;
import dev.jebol.adapter.host.ThreadTasks;
import dev.jebol.adapter.host.WakeablePause;
import dev.jebol.application.Bounds;
import dev.jebol.application.LayeredFiles;
import dev.jebol.application.MountedFiles;
import dev.jebol.application.ThreadPause;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.JvmDigests;
import dev.jebol.domain.host.WindowPort;
import dev.jebol.domain.value.Lists;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;

public final class AndroidHost {

    private static final String STORE_FOLDER = "jebol";

    private static final String TEMPORARY_FOLDER = "tmp";

    private static final String PICK_TABLE = "picked-documents.txt";

    private static final long CEILING_PARTS_OF_HEAP = 3;

    private static final long HEAP_PARTS = 4;

    public HostPorts ports() {
        return HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withDigests(new JvmDigests())
                .withMachine(new AndroidMachine())
                .withPause(new ThreadPause());
    }

    public static HostPorts appPorts(Context context, FilePort carriedApp, BooleanSupplier inFront, Bounds bounds) {
        return appPorts(context, carriedApp, inFront, bounds, Optional.empty());
    }

    public static HostPorts appPorts(Context context, FilePort carriedApp, BooleanSupplier inFront, Bounds bounds,
            Optional<ActivityRequests> requests) {

        FileSystemPort store = FileSystemPort.rootFileSystem(storeFolder(context));
        PickedDocuments picks = PickedDocuments.keptIn(pickTable(context));
        DocumentFiles documents = new DocumentFiles(context.getContentResolver(), picks);
        MountedFiles files = new MountedFiles(new LayeredFiles(store, carriedApp), PickedDocuments.MOUNT_FOLDER,
                documents);
        AndroidEnvironment environment = new AndroidEnvironment(context.getPackageName(), Locale.getDefault());
        Function<MountedFiles, WindowPort> windows = filesOfThisInterpreter -> requests
                .<WindowPort>map(asked -> new AndroidWindows(asked, filesOfThisInterpreter, documents, picks))
                .orElseGet(WindowPort::none);
        return appPortsOn(store, files, windows, carriedApp, environment, context, inFront, bounds);
    }

    public static Path pickTable(Context context) {
        return new File(context.getFilesDir(), PICK_TABLE).toPath();
    }

    private static HostPorts appPortsOn(FileSystemPort store, MountedFiles files,
            Function<MountedFiles, WindowPort> windows, FilePort carriedApp, AndroidEnvironment environment,
            Context context, BooleanSupplier inFront, Bounds bounds) {

        return new AndroidHost().ports()
                .withFiles(files)
                .withWindows(windows.apply(files))
                .withEnvironment(environment)
                .withImages(new AndroidImage())
                .withClipboard(new AndroidClipboard(context, inFront))
                .withNetwork(new JavaSocket(new AndroidHostNames(),
                        host -> NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host)))
                .withSecureTransport(new JavaSecureTransport())
                .withCertificateAuthority(new JavaCertificateAuthority())
                .withPause(new WakeablePause())
                .withTasks(new ThreadTasks(bounds, () -> {
                    FileSystemPort storeOfTask = store.copyInWorkingDirectory();
                    return appPortsOn(storeOfTask, files.copyOver(new LayeredFiles(storeOfTask, carriedApp)), windows,
                            carriedApp, environment.copy(), context, inFront, bounds);
                }));
    }

    public static long memoryCeiling() {
        return Runtime.getRuntime().maxMemory() / HEAP_PARTS * CEILING_PARTS_OF_HEAP;
    }

    public static Path storeFolder(Context context) {
        Path folder = new File(context.getFilesDir(), STORE_FOLDER).toPath();
        try {
            return Files.createDirectories(folder);
        } catch (IOException unmade) {
            throw new UncheckedIOException(unmade);
        }
    }

    public static void emptyTemporaryFolder(Context context) {
        Path temporary = storeFolder(context).resolve(TEMPORARY_FOLDER);
        try {
            if (Files.exists(temporary)) {
                try (Stream<Path> held = Files.walk(temporary)) {
                    for (Path each : held.sorted(Comparator.reverseOrder()).collect(Lists.snapshot())) {
                        Files.delete(each);
                    }
                }
            }
            Files.createDirectories(temporary);
        } catch (IOException unemptied) {
            throw new UncheckedIOException(unemptied);
        }
    }
}
