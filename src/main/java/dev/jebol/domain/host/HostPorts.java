package dev.jebol.domain.host;

import java.util.Optional;

public record HostPorts(
        FilePort files,
        FilePort carriedFiles,
        DigestPort digests,
        EnvironmentPort environment,
        ImagePort images,
        ConsolePort console,
        WindowPort windows,
        ScreenPort screen,
        PausePort pause,
        ProcessPort processes,
        MachinePort machine,
        NetworkPort network,
        CertificateAuthority certificateAuthority,
        SecureTransport secureTransport,
        Optional<HttpPort> http,
        ClipboardPort clipboard,
        MidiDevices midiDevices,
        TaskPort tasks,
        BackgroundPort background,
        NotificationPort notifications,
        LocationPort location,
        CameraPort camera,
        CharacterSetPort characterSets) {

    public HostPorts {
        checkNotNull(files, "files");
        checkNotNull(carriedFiles, "carried files");
        checkNotNull(digests, "digests");
        checkNotNull(environment, "environment");
        checkNotNull(images, "images");
        checkNotNull(console, "console");
        checkNotNull(windows, "windows");
        checkNotNull(screen, "screen");
        checkNotNull(pause, "pause");
        checkNotNull(processes, "processes");
        checkNotNull(machine, "machine");
        checkNotNull(network, "network");
        checkNotNull(certificateAuthority, "certificate authority");
        checkNotNull(secureTransport, "secure transport");
        checkNotNull(http, "http");
        checkNotNull(clipboard, "clipboard");
        checkNotNull(midiDevices, "midi devices");
        checkNotNull(tasks, "tasks");
        checkNotNull(background, "background");
        checkNotNull(notifications, "notifications");
        checkNotNull(location, "location");
        checkNotNull(camera, "camera");
        checkNotNull(characterSets, "character sets");
    }

    public static HostPorts none() {
        return new HostPorts(
                FilePort.none(),
                FilePort.none(),
                DigestPort.none(),
                EnvironmentPort.none(),
                ImagePort.none(),
                ConsolePort.none(),
                WindowPort.none(),
                ScreenPort.none(),
                PausePort.none(),
                ProcessPort.none(),
                MachinePort.none(),
                NetworkPort.none(),
                new ZeroTrustAuthority(),
                SecureTransport.none(),
                Optional.empty(),
                ClipboardPort.none(),
                new NoMidiDevices(),
                TaskPort.none(),
                BackgroundPort.none(),
                NotificationPort.none(),
                LocationPort.none(),
                CameraPort.none(),
                new JvmCharacterSets());
    }

    public HostPorts withFiles(FilePort port) {
        return new HostPorts(port, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withCarriedFiles(FilePort port) {
        return new HostPorts(files, port, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withDigests(DigestPort port) {
        return new HostPorts(files, carriedFiles, port, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withEnvironment(EnvironmentPort port) {
        return new HostPorts(files, carriedFiles, digests, port, images, console, windows, screen,
                pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withImages(ImagePort port) {
        return new HostPorts(files, carriedFiles, digests, environment, port, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withConsole(ConsolePort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, port, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withWindows(WindowPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, port,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withScreen(ScreenPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                port, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withPause(PausePort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, port, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withProcesses(ProcessPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, port, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withMachine(MachinePort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, port, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withNetwork(NetworkPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, port, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withCertificateAuthority(CertificateAuthority authority) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, authority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withSecureTransport(SecureTransport transport) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, transport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withHttp(HttpPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport,
                Optional.of(port), clipboard, midiDevices, tasks, background, notifications, location, camera,
                characterSets);
    }

    public HostPorts withClipboard(ClipboardPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                port, midiDevices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withMidiDevices(MidiDevices devices) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, devices, tasks, background, notifications, location, camera, characterSets);
    }

    public HostPorts withTasks(TaskPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, port, background, notifications, location, camera, characterSets);
    }

    public HostPorts withBackground(BackgroundPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, port, notifications, location, camera, characterSets);
    }

    public HostPorts withNotifications(NotificationPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, port, location, camera, characterSets);
    }

    public HostPorts withLocation(LocationPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, port, camera, characterSets);
    }

    public HostPorts withCamera(CameraPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, port, characterSets);
    }

    public HostPorts withCharacterSets(CharacterSetPort port) {
        return new HostPorts(files, carriedFiles, digests, environment, images, console, windows,
                screen, pause, processes, machine, network, certificateAuthority, secureTransport, http,
                clipboard, midiDevices, tasks, background, notifications, location, camera, port);
    }

    private <T> void checkNotNull(T port, String which) {
        if (port == null) {
            throw new IllegalArgumentException("the " + which + " port cannot be null");
        }
    }
}
