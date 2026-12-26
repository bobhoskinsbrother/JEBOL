package dev.jebol.devtools;

import java.nio.file.Path;

final class PackageWeb implements AppPackage {

    private final Workshop workshop;

    PackageWeb(Workshop workshop) {
        this.workshop = workshop;
    }

    @Override
    public void make() {
        AppDeclaration declaration = workshop.readDeclarationFor(Platform.WEB);
        workshop.generate(Platform.WEB);
        Path site = workshop.work().resolve("web/site");
        workshop.warnOfLeftOut(AppSite.make(declaration, site));
        workshop.tell("made the site in " + site);
    }
}
