package dev.jebol.devtools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;

record JebolPackaged(Path directory, Path declaration) {

    private static final String SIGNER = "dev@example.com";

    JebolPackaged(Path directory) {
        this(directory, Path.of(System.getProperty("jebol.commandDeclaration")));
    }

    static JebolPackaged as(String command, Path directory) throws IOException {
        Path jebols = new JebolPackaged(directory).declaration;
        Path renamed = Files.createDirectory(directory.resolve("declared-as-" + command));
        Files.copy(jebols.resolve("icon.png"), renamed.resolve("icon.png"));
        Files.writeString(renamed.resolve("app.reb"), Files.readString(jebols.resolve("app.reb"))
                .replaceFirst("(?m)^command:.*$", "command: " + command));
        return new JebolPackaged(directory, renamed);
    }

    Path forHomebrew(String release) throws IOException, InterruptedException {
        return make("brew", release, Map.of()).resolve("brew");
    }

    Path forApt(String release) throws IOException, InterruptedException {
        return make("apt", release, Map.of("GNUPGHOME", keys().toString(), "JEBOL_APT_KEY", SIGNER))
                .resolve("apt/repository");
    }

    void makeSigningKey() throws IOException, InterruptedException {
        Files.createDirectory(keys(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        EndedProgram.run(directory, Map.of("GNUPGHOME", keys().toString()), "gpg", "--batch", "--passphrase", "",
                "--quick-generate-key", "Example Ltd <" + SIGNER + ">", "ed25519", "sign", "never").requireSuccess();
    }

    void stopKeyAgent() throws IOException, InterruptedException {
        EndedProgram.run(directory, Map.of("GNUPGHOME", keys().toString()), "gpgconf", "--kill", "all");
    }

    private Path keys() {
        return directory.resolve("keys");
    }

    private Path make(String manager, String release, Map<String, String> environment)
            throws IOException, InterruptedException {
        Path packages = directory.resolve("packages-" + release);
        EndedProgram.run(directory, environment, Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), JebolPackages.class.getName(), manager,
                declaration.toString(), System.getProperty("jebol.commandFolder"), release,
                packages.toString()).requireSuccess();
        return packages;
    }
}
