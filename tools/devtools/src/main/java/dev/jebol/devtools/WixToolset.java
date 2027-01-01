package dev.jebol.devtools;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

final class WixToolset {

    static final String HOW_TO_GET_IT = """
            a Windows installer needs the WiX toolset, and this computer has none. To get it, install Microsoft's .NET SDK, then:
              dotnet tool install --global wix --version 5.0.2
              wix extension add -g WixToolset.Util.wixext/5.0.2 WixToolset.UI.wixext/5.0.2""";

    private WixToolset() {
    }

    static boolean isInstalled(UnaryOperator<String> environment) {
        return listPlaces(environment).stream().anyMatch(WixToolset::isToolset);
    }

    static void require() {
        if (!isInstalled(System::getenv)) {
            throw new PackagingRefused(HOW_TO_GET_IT);
        }
    }

    private static boolean isToolset(Path folder) {
        return hasProgram(folder, "wix.exe") || hasProgram(folder, "candle.exe") && hasProgram(folder, "light.exe");
    }

    private static boolean hasProgram(Path folder, String name) {
        return Files.isRegularFile(folder.resolve(name));
    }

    private static List<Path> listPlaces(UnaryOperator<String> environment) {
        List<Path> places = new ArrayList<>();
        Optional.ofNullable(environment.apply("PATH")).stream().flatMap(path -> Stream.of(path.split(File.pathSeparator)))
                .flatMap(WixToolset::readPath).forEach(places::add);
        findFolder(environment, "USERPROFILE").map(home -> home.resolve(".dotnet/tools")).forEach(places::add);
        Stream.of("ProgramFiles", "ProgramFiles(x86)").flatMap(name -> findFolder(environment, name))
                .forEach(programs -> places.addAll(listInstalled(programs)));
        return places;
    }

    private static Stream<Path> findFolder(UnaryOperator<String> environment, String name) {
        return Optional.ofNullable(environment.apply(name)).stream().flatMap(WixToolset::readPath);
    }

    private static Stream<Path> readPath(String written) {
        try {
            return written.isBlank() ? Stream.empty() : Stream.of(Path.of(written));
        } catch (InvalidPathException unreadable) {
            return Stream.empty();
        }
    }

    private static List<Path> listInstalled(Path programs) {
        List<Path> found = new ArrayList<>();
        try (DirectoryStream<Path> versions = Files.newDirectoryStream(programs, "WiX Toolset v*")) {
            versions.forEach(version -> found.add(version.resolve("bin")));
        } catch (IOException unlisted) {
            return List.of();
        }
        return found;
    }
}
