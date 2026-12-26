package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class PackageLinuxService extends PackageDeb {

    private static final String SERVICE_SUFFIX = "-service";
    private static final List<String> DESKTOP_MENU_SCRIPTS = List.of("postinst", "prerm");

    PackageLinuxService(Workshop workshop) {
        super(workshop);
    }

    @Override
    protected String workFolderName() {
        return platform().folder() + SERVICE_SUFFIX;
    }

    @Override
    protected void fillProject(Placeholders placeholders, Path resources, Path input) {
        super.fillProject(placeholders, resources, input);
        for (String desktopMenuScript : DESKTOP_MENU_SCRIPTS) {
            try {
                Files.deleteIfExists(resources.resolve(desktopMenuScript));
            } catch (IOException undeleted) {
                throw new UncheckedIOException(undeleted);
            }
        }
    }

    @Override
    protected List<String> launchProperties(AppDeclaration declaration) {
        List<String> properties = new ArrayList<>(super.launchProperties(declaration));
        properties.add("-Djebol.service=true");
        return properties;
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        List<String> arguments = new ArrayList<>(super.platformArgumentSets(declaration, resources).getFirst());
        int named = arguments.indexOf("--linux-package-name") + 1;
        arguments.set(named, arguments.get(named) + SERVICE_SUFFIX);
        arguments.add("--launcher-as-service");
        return List.of(arguments);
    }
}
