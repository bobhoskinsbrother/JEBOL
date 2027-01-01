package dev.jebol.devtools;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class PackageWindowsService extends PackageWindows {

    private static final String SERVICE_SUFFIX = "-service";
    private static final String SERVICE_CONDITION = "templates/windows-service/" + CONDITION;
    private static final String PER_USER = "--win-per-user-install";

    PackageWindowsService(Workshop workshop) {
        super(workshop);
    }

    @Override
    public void make() {
        Workshop.requireMachineFor(platform());
        WixToolset.require();
        super.make();
    }

    @Override
    protected String workFolderName() {
        return platform().folder() + SERVICE_SUFFIX;
    }

    @Override
    protected void fillProject(Placeholders placeholders, Path resources, Path input) {
        super.fillProject(placeholders, resources, input);
        replaceCondition(SERVICE_CONDITION, resources, placeholders);
    }

    @Override
    protected List<String> launchProperties(AppDeclaration declaration) {
        List<String> properties = new ArrayList<>(super.launchProperties(declaration));
        properties.add("-Djebol.service=true");
        return properties;
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        List<String> installer = new ArrayList<>(installerArguments(declaration, resources));
        installer.remove(PER_USER);
        installer.remove("--win-shortcut");
        return List.of(installer);
    }
}
