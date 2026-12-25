package org.jebol.devtools.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.process.ExecOperations;
import org.jebol.devtools.Platform;
import org.jebol.devtools.Workshop;

import javax.inject.Inject;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

public abstract class AppTask extends DefaultTask {

    @Inject
    protected abstract ExecOperations getExec();

    @Internal
    public abstract DirectoryProperty getAppDirectory();

    @Internal
    public abstract DirectoryProperty getWorkDirectory();

    @Internal
    public abstract Property<Boolean> getRelease();

    @Internal
    public abstract Property<JavaLauncher> getJdk();

    @Internal
    public abstract Property<File> getGradleHome();

    protected Workshop workshop() {
        return new Workshop(getAppDirectory().get().getAsFile().toPath(), getWorkDirectory().get().getAsFile().toPath(),
                getRelease().get(), this::findJdk, this::findGradle, new GradlesPrograms(getExec()),
                getLogger()::lifecycle, getLogger()::warn);
    }

    private Path findJdk() {
        return getJdk().get().getMetadata().getInstallationPath().getAsFile().toPath();
    }

    private List<String> findGradle() {
        String program = Platform.runningHere() == Platform.WINDOWS ? "bin/gradle.bat" : "bin/gradle";
        return List.of(getGradleHome().get().toPath().resolve(program).toString());
    }
}
