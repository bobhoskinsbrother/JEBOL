package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class JebolForWinget extends PackageWinget {

    private static final String JAVA = "EclipseAdoptium.Temurin." + JavaRequired.VERSION + ".JDK";
    private static final String STARTED_JAR = "jebol-devtools.jar";

    JebolForWinget(Workshop workshop) {
        super(workshop);
    }

    @Override
    protected List<String> neededPackages() {
        return List.of(JAVA);
    }

    void make(JebolContents jebol) {
        Workshop.requireMachineFor(platform());
        AppDeclaration declaration = jebol.declaration();
        Path work = workshop.work().resolve(workFolderName());
        AppFiles.deleteRecursively(work);
        Path resources = work.resolve("resources");
        Path packages = work.resolve("package");
        writeIcons(declaration, resources);
        fillCommandCondition(placeholdersFor(declaration), resources);
        try {
            Path image = makeImageWithoutJava(jebol, work, resources);
            run(workshop.findJavaTool("jpackage"), joined(describe(declaration), joined(List.of(
                    "--type", "msi",
                    "--app-image", image.toString(),
                    "--resource-dir", resources.toString(),
                    "--dest", packages.toString()), installerArguments(declaration))));
        } catch (IOException unmade) {
            throw new UncheckedIOException(unmade);
        }
        finishPackages(declaration, packages);
        workshop.tell("made " + packages);
    }

    private Path makeImageWithoutJava(JebolContents jebol, Path work, Path resources) throws IOException {
        AppDeclaration declaration = jebol.declaration();
        Path input = work.resolve("input");
        jebol.copyInto(input, platform());
        Path noJava = Files.createDirectories(work.resolve("no-java"));
        Files.writeString(noJava.resolve("none"), "");
        run(workshop.findJavaTool("jpackage"), joined(describe(declaration), List.of(
                "--type", "app-image",
                "--input", input.toString(),
                "--main-jar", STARTED_JAR,
                "--main-class", jebol.launched().mainClass(),
                "--runtime-image", noJava.toString(),
                "--dest", work.resolve("image").toString())));
        String command = launcherName(declaration);
        Path image = work.resolve("image").resolve(command);
        Path program = image.resolve(command + ".exe");
        AppFiles.deleteRecursively(image.resolve("runtime"));
        Files.delete(image.resolve("app").resolve(command + ".cfg"));
        AppFiles.deleteRecursively(program);
        new StartProgram(declaration, jebol.launched(), JavaRequired.VERSION, JAVA)
                .compile(resources.resolve(declaration.title() + ".ico"), program, workshop);
        return image;
    }

    private List<String> describe(AppDeclaration declaration) {
        return List.of("--name", launcherName(declaration), "--app-version", declaration.version(),
                "--vendor", declaration.publisher(), "--description", declaration.summary());
    }
}
