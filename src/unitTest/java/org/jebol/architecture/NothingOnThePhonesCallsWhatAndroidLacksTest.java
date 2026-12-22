package org.jebol.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.properties.HasAnnotations;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

class NothingOnThePhonesCallsWhatAndroidLacksTest {

    private static final Set<String> FILES_METHODS_ANDROID_LACKS = Set.of("readString", "writeString", "mismatch");

    private static final Map<String, Set<String>> SINCE_ANDROID_13 = Map.of(
            "java.util.List", Set.of("getFirst", "getLast", "removeFirst", "removeLast", "addFirst", "addLast", "reversed"),
            "java.util.stream.Stream", Set.of("toList", "mapMulti"),
            "java.lang.String", Set.of("formatted"),
            "java.lang.StringBuilder", Set.of("isEmpty"),
            "java.nio.file.Path", Set.of("of"),
            "java.util.ServiceLoader", Set.of("stream"),
            "java.util.regex.Matcher", Set.of("results"));

    private static List<Path> folders;
    private static JavaClasses onThePhones;

    @BeforeAll
    static void importWhatGoesOntoThePhones() {
        folders = Arrays.stream(System.getProperty("jebol.classesOnThePhonesDirs", "").split(File.pathSeparator))
                .filter(folder -> !folder.isBlank())
                .map(Path::of)
                .filter(Files::isDirectory)
                .toList();
        onThePhones = new ClassFileImporter().importPaths(folders);
    }

    @Test
    @DisplayName("the core's and SQLite's main, fixture and functional classes are all handed over, and those of the parts phones carry")
    void handsOverWhatGoesOntoThePhones() {
        assertThat(folders)
                .as("jebol.classesOnThePhonesDirs=%s", System.getProperty("jebol.classesOnThePhonesDirs"))
                .anyMatch(folder -> folder.endsWith(Path.of("build", "classes", "java", "main")))
                .anyMatch(folder -> folder.endsWith(Path.of("build", "classes", "java", "testFixtures")))
                .anyMatch(folder -> folder.endsWith(Path.of("build", "classes", "java", "functionalTest")))
                .anyMatch(folder -> folder.toString().contains("sqlite"));
        assertThat(onThePhones.contain("org.jebol.application.AFiringReachesTheAppOrRunsItsScriptTest")).isTrue();
        assertThat(onThePhones.contain("org.jebol.extension.sqlite.TheReadmeExamplesFromTheSourceTest")).isTrue();
        assertThat(onThePhones.contain("org.jebol.optional.imagecodecs.GifDecoder")).isTrue();
        assertThat(onThePhones.contain("org.jebol.optional.delect.DelectPart")).isTrue();
        assertThat(onThePhones.contain("org.jebol.application.TheLookIsSaidInVidTest")).isTrue();
    }

    @Test
    @DisplayName("the code and shared tests that run on Android 13 use the library methods available there")
    void callsOnlyMethodsAvailableOnAndroid13() {
        noClasses().should().callMethodWhere(DescribedPredicate.describe(
                "a method added after Android 13 on a path that runs there",
                call -> unavailableOnAndroid13(call) && runsOnAndroid(call.getOrigin())))
                .check(onThePhones);
    }

    private static boolean unavailableOnAndroid13(JavaMethodCall call) {
        String owner = call.getTargetOwner().getName();
        return owner.equals("java.util.HexFormat")
                || SINCE_ANDROID_13.getOrDefault(owner, Set.of()).contains(call.getName());
    }

    @Test
    @DisplayName("no code that runs on a phone calls Files.readString, writeString or mismatch, which ART lacks")
    void callsNoFilesMethodAndroidLacks() {
        noClasses()
                .should().callMethodWhere(callToFilesMethodAndroidLacksFromCodeThatRunsOnAndroid())
                .because("Android's java.nio.file.Files stops at Java 8's methods, so the call dies there with NoSuchMethodError;"
                        + " read and write bytes with Files.readAllBytes and Files.write")
                .check(onThePhones);
    }

    private static DescribedPredicate<JavaMethodCall> callToFilesMethodAndroidLacksFromCodeThatRunsOnAndroid() {
        return DescribedPredicate.describe(
                "a call to Files." + FILES_METHODS_ANDROID_LACKS + " from code whose @RunsOn does not leave Android out",
                call -> call.getTargetOwner().isEquivalentTo(Files.class)
                        && FILES_METHODS_ANDROID_LACKS.contains(call.getName())
                        && runsOnAndroid(call.getOrigin()));
    }

    private static boolean runsOnAndroid(JavaCodeUnit origin) {
        return targetsOf(origin)
                .or(() -> targetsOfClass(origin.getOwner()))
                .map(targets -> Arrays.asList(targets).contains(TestTarget.ANDROID))
                .orElse(true);
    }

    private static Optional<TestTarget[]> targetsOfClass(JavaClass type) {
        return targetsOf(type)
                .or(() -> type.getRawSuperclass().flatMap(NothingOnThePhonesCallsWhatAndroidLacksTest::targetsOfClass))
                .or(() -> type.getEnclosingClass().flatMap(NothingOnThePhonesCallsWhatAndroidLacksTest::targetsOfClass));
    }

    private static Optional<TestTarget[]> targetsOf(HasAnnotations<?> annotated) {
        return annotated.tryGetAnnotationOfType(RunsOn.class).map(RunsOn::value);
    }
}
