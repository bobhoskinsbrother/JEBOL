package dev.jebol.devtools;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class PackageMacService extends PackageMac {

    private static final String SERVICE_SUFFIX = "-service";

    PackageMacService(Workshop workshop) {
        super(workshop);
    }

    @Override
    protected String workFolderName() {
        return platform().folder() + SERVICE_SUFFIX;
    }

    @Override
    protected List<String> launchProperties(AppDeclaration declaration) {
        List<String> properties = new ArrayList<>(super.launchProperties(declaration));
        properties.add("-Djebol.service=true");
        return properties;
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        List<String> installer = new ArrayList<>(super.platformArgumentSets(declaration, resources).getFirst());
        installer.set(installer.indexOf("app-image"), "pkg");
        installer.add("--launcher-as-service");
        return List.of(installer);
    }
}
