package dev.jebol.devtools;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

public final class AppSite {

    private static final List<Integer> ICON_SIZES = List.of(192, 512);

    private AppSite() {
    }

    public static AppFiles make(AppDeclaration declaration, Path site) {
        AppFiles.deleteRecursively(site);
        Carried.copyFolder("runtime/web", site);
        Carried.copyFolder("runtime/licences", site);
        Carried.copyFolder("runtime/web-" + declaration.product().word(), site);
        for (String extension : declaration.requires()) {
            if (Carried.has("runtime/extensions/" + extension + "/web")) {
                Carried.copyFolder("runtime/extensions/" + extension + "/web", site);
            }
        }
        fillProject(declaration, site);
        BufferedImage icon = IconImage.read(declaration.icon());
        ICON_SIZES.forEach(size -> IconSizes.writePng(icon, size, site.resolve("icons/icon-" + size + ".png")));
        Set<String> sitesOwn = AppFiles.listIn(site);
        sitesOwn.add(AppFiles.LIST);
        AppFiles files = AppFiles.copy(declaration, Platform.WEB, site, sitesOwn);
        files.writeList(declaration);
        return files;
    }

    private static void fillProject(AppDeclaration declaration, Path site) {
        Path project = Projects.folderFor(declaration.directory(), Platform.WEB);
        Placeholders placeholders = Placeholders.of(declaration);
        try (Stream<Path> walked = Files.walk(project)) {
            for (Path each : walked.filter(Files::isRegularFile).toList()) {
                Path relative = project.relativize(each);
                if (!relative.startsWith(Projects.OVERLAY_FOLDER)) {
                    FilledFiles.fill(each, site.resolve(relative.toString()), placeholders);
                }
            }
        } catch (IOException unlisted) {
            throw new UncheckedIOException(unlisted);
        }
    }
}
