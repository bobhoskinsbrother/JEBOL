package dev.jebol.ios;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.application.MountedFiles;
import dev.jebol.domain.host.BackgroundPort;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.WholeConnectionTls;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

final class RunResources implements AutoCloseable {

    private final FileSystemPort files;
    private final MountedFiles filesWithPicks;
    private final WholeConnectionTls secure = new WholeConnectionTls();
    private final NativeSockets sockets;
    private final NativePause pause;
    private final NotificationHub notifications;
    private final LocationHub location;
    private final CameraHub camera;
    private final MidiHub midi;
    private final Runnable hearFirings;
    private final List<byte[]> authorities;

    RunResources(HostPorts host, Path root, Optional<CarriedFolder> carried, BridgeFirings firings) {
        midi = firings.midi();
        hearFirings = firings::hear;
        notifications = firings.notifications();
        location = firings.location();
        camera = firings.camera();
        authorities = authoritiesBeside(root);
        files = FileSystemPort.rootFileSystem(root);
        FilePort filesOfTheApp = carried.map(folder -> folder.under(files)).orElse(files);
        filesWithPicks = new MountedFiles(filesOfTheApp, IosPickedFiles.MOUNT_FOLDER,
                new IosPickedFiles(IosPickedFiles.tableBeside(root)));
        sockets = new NativeSockets(secure, host.digests());
        pause = new NativePause(sockets, () -> {
            firings.hear();
            camera.hearFrames();
        });
    }

    NativePause pause() {
        return pause;
    }

    HostPorts attachTo(HostPorts host, BackgroundPort background) {
        NativeQuestions questions = new NativeQuestions(pause);
        HostPorts ports = host.withFiles(filesWithPicks).withNetwork(sockets).withPause(pause)
                .withBackground(background)
                .withClipboard(new IosClipboard(questions))
                .withWindows(new IosWindows(questions, filesWithPicks))
                .withNotifications(new IosNotifications(questions, notifications))
                .withLocation(new IosLocation(questions, location))
                .withCamera(new IosCamera(questions, camera))
                .withMidiDevices(new IosMidiDevices(questions, midi, hearFirings));
        return SecureHost.addTls(ports, secure, authorities);
    }

    private static List<byte[]> authoritiesBeside(Path root) {
        Path trust = root.resolveSibling(root.getFileName() + "-trust.pem");
        if (!Files.isRegularFile(trust)) {
            return List.of();
        }
        try {
            return SecureHost.readAuthorities(trust);
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    @Override
    public void close() {
        notifications.stopHearing();
        location.stopEveryWatch();
        camera.stopEveryStream();
        midi.endEveryConnection();
        files.letGoOfEveryHeldFile();
        sockets.closeEverything();
    }
}
