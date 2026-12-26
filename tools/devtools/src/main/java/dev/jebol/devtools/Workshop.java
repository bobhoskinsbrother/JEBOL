package dev.jebol.devtools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public record Workshop(Path app, Path work, boolean release, Supplier<Path> jdk, Supplier<List<String>> gradle,
                       Programs programs, Consumer<String> tells, Consumer<String> warns) {

    public void tell(String said) {
        tells.accept(said);
    }

    public void warn(String said) {
        warns.accept(said);
    }

    public AppDeclaration readDeclaration() {
        return switch (AppReb.read(app)) {
            case AppReb.Declared declared -> declared.declaration();
            case AppReb.Refused refused -> throw new PackagingRefused(refused.faults().stream()
                    .map(fault -> "  " + fault.describe())
                    .collect(Collectors.joining("\n", "app.reb is not right, so nothing was made:\n", "")));
        };
    }

    public AppDeclaration readDeclarationFor(Platform platform) {
        AppDeclaration declaration = readDeclaration();
        List<String> missing = KnownExtensions.explainMissing(declaration.requires(), platform);
        if (!missing.isEmpty()) {
            throw new PackagingRefused(missing.stream().map(each -> "  " + each).collect(Collectors.joining("\n",
                    "app.reb requires what " + platform.named() + " cannot have, so nothing was made:\n", "")));
        }
        return declaration;
    }

    static Optional<String> explainWrongMachineFor(Platform platform) {
        Platform.Machine here = Platform.Machine.runningHere(System.getProperty("os.name", ""));
        return platform.canBuildOn(here) ? Optional.empty() : Optional.of("a package for " + platform.named()
                + " is made only on " + platform.buildsOn().named() + ", and this is " + here.named());
    }

    static void requireMachineFor(Platform platform) {
        explainWrongMachineFor(platform).ifPresent(why -> {
            throw new PackagingRefused(why);
        });
    }

    public void generate(Platform platform) {
        if (Projects.generate(app, platform)) {
            tell("generated " + platform.folder() + "/, which is yours from now on");
        }
    }

    public void warnOfLeftOut(AppFiles files) {
        files.describeLeftOut().ifPresent(warns);
    }

    public String findJavaTool(String name) {
        Path bin = jdk.get().resolve("bin");
        Path onWindows = bin.resolve(name + ".exe");
        Path tool = Files.isRegularFile(onWindows) ? onWindows : bin.resolve(name);
        if (!Files.isRegularFile(tool)) {
            throw new PackagingRefused("this needs a JDK, which has " + name + ", and the Java in " + jdk.get()
                    + " has none");
        }
        return tool.toString();
    }

    public void run(List<String> command, Path in, Map<String, String> added, String failure) {
        Programs.Outcome outcome = programs.run(command, in, added);
        if (outcome.failed()) {
            throw new PackagingRefused(failure + ":\n" + outcome.output());
        }
    }
}
