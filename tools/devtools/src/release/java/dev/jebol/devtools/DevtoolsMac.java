package dev.jebol.devtools;

import java.util.List;

final class DevtoolsMac extends PackageMac {

    private final DevtoolsRelease release;

    DevtoolsMac(Workshop workshop, DevtoolsRelease release) {
        super(workshop);
        this.release = release;
    }

    @Override
    protected List<String> linkOptions(AppDeclaration declaration) {
        return release.linkOptions();
    }
}
