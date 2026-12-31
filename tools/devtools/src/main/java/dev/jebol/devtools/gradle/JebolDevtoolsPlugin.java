package dev.jebol.devtools.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;
import dev.jebol.devtools.Packaging;
import dev.jebol.devtools.Platform;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

public final class JebolDevtoolsPlugin implements Plugin<Project> {

    private static final int DESKTOP_JAVA = 25;

    @Override
    public void apply(Project project) {
        project.getPluginManager().apply("jvm-toolchains");
        JebolExtension extension = project.getExtensions().create("jebol", JebolExtension.class);
        extension.getAppDirectory().convention(project.getLayout().getProjectDirectory());
        extension.getRelease().convention(project.getProviders().gradleProperty("jebol.release")
                .map(Boolean::parseBoolean).orElse(false));
        prepareEveryTask(project, extension);

        project.getTasks().register("generateProjects", GenerateProjects.class, task -> describe(task,
                "Write a project for each platform into the app's directory, only where it is absent"));
        Map<Platform, TaskProvider<MakePackage>> packages = new EnumMap<>(Platform.class);
        packages.put(Platform.WEB, registerPackage(project, "packageWeb", Packaging.WEB,
                "Make the app's site: its scripts, JEBOL's page and runtime, the manifest and its icons"));
        packages.put(Platform.LINUX, registerPackage(project, "packageDeb", Packaging.LINUX,
                "Make the app's .deb with jpackage, carrying its own Java runtime"));
        packages.put(Platform.MACOS, registerPackage(project, "packageMac", Packaging.MACOS,
                "Make the app's .app with jpackage, its usage strings in Info.plist, signed ad hoc"));
        packages.put(Platform.WINDOWS, registerPackage(project, "packageWindows", Packaging.WINDOWS,
                "Make the app's installer and portable app image with jpackage"));
        packages.put(Platform.ANDROID, registerPackage(project, "packageAndroid", Packaging.ANDROID,
                "Make the app's APK and bundle from its android/ project, with the Android Gradle plugin"));
        packages.put(Platform.IOS, registerPackage(project, "packageIos", Packaging.IOS,
                "Make the app's simulator .app, or with jebol.release its signed .ipa, from its ios/ project with Xcode"));
        registerPackage(project, "packageService", Packaging.serviceForThisMachine(),
                "Make the app's server package with jpackage: an installer that starts the app with the machine");
        registerPackage(project, "packageBrew", Packaging.BREW,
                "Make the app's archive and formula for Homebrew, which runs it on its own Java");
        registerPackage(project, "packageApt", Packaging.APT,
                "Make the app's signed APT repository, whose package runs on Ubuntu's own Java");
        registerPackage(project, "packageWinget", Packaging.WINGET,
                "Make the app's zip and manifests for WinGet with jpackage, carrying its own Java runtime");
        project.getTasks().register("runApp", RunApp.class, task -> {
            describe(task, "Run the app and start it again as its files are saved: in windows, with --web on its own page, "
                    + "with --android on a phone, or with --ios in the simulator");
            task.dependsOn((Callable<List<?>>) () -> switch (task.choosePlace()) {
                case ANDROID -> List.of(packages.get(Platform.ANDROID));
                case IOS -> List.of(packages.get(Platform.IOS));
                default -> List.of();
            });
        });

        Set<String> skipped = Arrays.stream(project.getProviders().gradleProperty("jebol.skip").getOrElse("").split(","))
                .map(String::trim).map(name -> name.toLowerCase(Locale.ROOT)).filter(name -> !name.isEmpty())
                .collect(Collectors.toSet());
        project.getTasks().register("packageAll", task -> {
            task.setGroup("jebol");
            task.setDescription("Make every package this machine can build");
            packages.forEach((platform, packaging) -> {
                if (!skipped.contains(platform.folder()) && Packaging.forPlatform(platform).canBeMadeHere()) {
                    task.dependsOn(packaging);
                }
            });
        });
    }

    private static void prepareEveryTask(Project project, JebolExtension extension) {
        Provider<Directory> work = project.getLayout().getBuildDirectory().dir("jebol");
        Provider<JavaLauncher> jdk = project.getExtensions().getByType(JavaToolchainService.class)
                .launcherFor(spec -> spec.getLanguageVersion().set(JavaLanguageVersion.of(DESKTOP_JAVA)));
        project.getTasks().withType(AppTask.class).configureEach(task -> {
            task.getAppDirectory().set(extension.getAppDirectory());
            task.getWorkDirectory().set(work);
            task.getRelease().set(extension.getRelease());
            task.getJdk().set(jdk);
            task.getGradleHome().set(project.getGradle().getGradleHomeDir());
        });
    }

    private static TaskProvider<MakePackage> registerPackage(Project project, String name, Packaging packaging,
                                                             String description) {
        return project.getTasks().register(name, MakePackage.class, task -> {
            describe(task, description);
            task.getPackaging().set(packaging);
        });
    }

    private static void describe(AppTask task, String description) {
        task.setGroup("jebol");
        task.setDescription(description);
        task.doNotTrackState("reads the app's whole directory, and app.reb decides what it makes");
    }
}
