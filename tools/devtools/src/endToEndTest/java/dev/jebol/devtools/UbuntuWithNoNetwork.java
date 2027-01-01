package dev.jebol.devtools;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class UbuntuWithNoNetwork implements AutoCloseable {

    private static final String IMAGE = "jebol-ubuntu-under-test";
    private static final String NEEDED_PACKAGES_DOWNLOADED_AND_NOT_INSTALLED = """
            FROM ubuntu:24.04@sha256:541f4bc68ba6724c7bbf055e3f8e9fd1be134f690a5521a22e7904249ed82f09
            RUN rm /etc/apt/apt.conf.d/docker-clean && apt-get update && apt-get install --yes --download-only --no-install-recommends openjdk-%d-jdk fakeroot
            """.formatted(JavaRequired.VERSION);
    private static final String STAY_UNTIL_INPUT_ENDS = "echo ready; cat > /dev/null";
    private static final int SECONDS_TO_STOP = 60;

    private final Path directory;
    private final String name = "jebol-apt-" + UUID.randomUUID();
    private final Process staying;

    UbuntuWithNoNetwork(Path directory) throws IOException, InterruptedException {
        this.directory = directory;
        Path image = Files.createDirectories(directory.resolve("image"));
        Files.writeString(image.resolve("Dockerfile"), NEEDED_PACKAGES_DOWNLOADED_AND_NOT_INSTALLED);
        EndedProgram.run(directory, Map.of(), "docker", "build", "--quiet", "--tag", IMAGE, image.toString())
                .requireSuccess();
        staying = new ProcessBuilder("docker", "run", "--rm", "--interactive", "--network", "none", "--name", name,
                IMAGE, "sh", "-c", STAY_UNTIL_INPUT_ENDS).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        BufferedReader said = staying.inputReader(StandardCharsets.UTF_8);
        if (!"ready".equals(said.readLine())) {
            throw new IllegalStateException("the Ubuntu container did not start");
        }
    }

    EndedProgram run(String script) throws IOException, InterruptedException {
        return EndedProgram.run(directory, Map.of(), "docker", "exec", "--env", "DEBIAN_FRONTEND=noninteractive", name,
                "sh", "-c", script);
    }

    void replaceFolder(Path from, String folder) throws IOException, InterruptedException {
        run("rm -rf " + folder).requireSuccess();
        EndedProgram.run(directory, Map.of(), "docker", "cp", "--quiet", from.toString(), name + ":" + folder)
                .requireSuccess();
        run("chown -R root: " + folder + " && chmod -R a+rX " + folder).requireSuccess();
    }

    List<String> listPackages() throws IOException, InterruptedException {
        return run("dpkg-query --show --showformat '${Package}\\n'").said().lines().toList();
    }

    List<String> listSources() throws IOException, InterruptedException {
        return run("ls /etc/apt/sources.list.d /etc/apt/keyrings /usr/share/keyrings").said().lines().toList();
    }

    @Override
    public void close() throws IOException {
        staying.getOutputStream().close();
        staying.onExit().orTimeout(SECONDS_TO_STOP, TimeUnit.SECONDS).join();
    }
}
