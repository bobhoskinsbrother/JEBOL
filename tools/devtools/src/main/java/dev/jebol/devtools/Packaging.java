package dev.jebol.devtools;

import java.util.Optional;
import java.util.function.Function;

public enum Packaging {
    WEB(PackageWeb::new),
    ANDROID(PackageAndroid::new),
    IOS(PackageIos::new),
    LINUX(PackageDeb::new),
    MACOS(PackageMac::new),
    WINDOWS(PackageWindows::new),
    LINUX_SERVICE(PackageLinuxService::new),
    MACOS_SERVICE(PackageMacService::new),
    WINDOWS_SERVICE(PackageWindowsService::new),
    BREW(PackageBrew::new),
    APT(PackageApt::new),
    WINGET(PackageWinget::new);

    private final Function<Workshop, AppPackage> packages;

    Packaging(Function<Workshop, AppPackage> packages) {
        this.packages = packages;
    }

    public AppPackage in(Workshop workshop) {
        return packages.apply(workshop);
    }

    public boolean canBeMadeHere() {
        return explainWhyNotHere().isEmpty();
    }

    public Optional<String> explainWhyNotHere() {
        return switch (this) {
            case WEB, BREW, APT -> Optional.empty();
            case ANDROID -> PackageAndroid.explainWhyNotHere();
            case IOS -> PackageIos.explainWhyNotHere();
            case LINUX, LINUX_SERVICE -> Workshop.explainWrongMachineFor(Platform.LINUX);
            case MACOS, MACOS_SERVICE -> Workshop.explainWrongMachineFor(Platform.MACOS);
            case WINDOWS, WINDOWS_SERVICE, WINGET -> Workshop.explainWrongMachineFor(Platform.WINDOWS);
        };
    }

    public static Packaging forPlatform(Platform platform) {
        return valueOf(platform.name());
    }

    public static Packaging serviceForThisMachine() {
        return switch (Platform.runningHere()) {
            case WINDOWS -> WINDOWS_SERVICE;
            case MACOS -> MACOS_SERVICE;
            default -> LINUX_SERVICE;
        };
    }
}
