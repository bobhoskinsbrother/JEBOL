package org.jebol.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

class DependencyRuleTest {

    private static JavaClasses production;
    private static List<Path> importedPaths;

    @BeforeAll
    static void importProductionCode() {
        String classesDirs = System.getProperty("jebol.mainClassesDirs");
        if (classesDirs == null || classesDirs.isBlank()) {
            throw new IllegalStateException(
                    "jebol.mainClassesDirs is not set; the build must pass the "
                            + "production classes directory to the architecture tests");
        }
        importedPaths = Arrays.stream(classesDirs.split(File.pathSeparator))
                .map(Path::of)
                .filter(Files::isDirectory)
                .toList();
        production = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPaths(importedPaths);
    }


    @Test
    @DisplayName("the importer actually found the production classes")
    void importerFoundProductionClasses() {
        assertThat(production)
                .as("classesDirs=%s resolved=%s imported=%s",
                        System.getProperty("jebol.mainClassesDirs"),
                        importedPaths,
                        production.stream().map(JavaClass::getName).toList())
                .isNotEmpty();
    }

    @Test
    @DisplayName("nothing copies a map with Map.copyOf, whose copy of an empty map divides by zero at its first get in the web build")
    void nothingCopiesAMapTheWayTheWebCannotRead() {
        noClasses()
                .should().callMethod(Map.class, "copyOf", Map.class)
                .check(production);
    }

    @Test
    @DisplayName("the domain does not depend on the application layer")
    void domainDoesNotDependOnApplication() {
        noClasses()
                .that().resideInAPackage("org.jebol.domain..")
                .should().dependOnClassesThat().resideInAPackage("org.jebol.application..")
                .check(production);
    }

    @Test
    @DisplayName("the domain does not depend on any adapter")
    void domainDoesNotDependOnAdapters() {
        noClasses()
                .that().resideInAPackage("org.jebol.domain..")
                .should().dependOnClassesThat().resideInAPackage("org.jebol.adapter..")
                .check(production);
    }

    @Test
    @DisplayName("the application does not depend on any adapter")
    void applicationDoesNotDependOnAdapters() {
        noClasses()
                .that().resideInAPackage("org.jebol.application..")
                .should().dependOnClassesThat().resideInAPackage("org.jebol.adapter..")
                .check(production);
    }

    @Test
    @DisplayName("the domain does not reach the outside world")
    void domainPerformsNoInputOrOutput() {
        noClasses()
                .that().resideInAPackage("org.jebol.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "java.io..", "java.nio.file..", "java.net..")
                .because("the domain is pure; reading and writing belong to adapters")
                .check(production);
    }

    @Test
    @DisplayName("the domain's ciphers and keys are its own, not the JDK's, so every platform has them")
    void domainCarriesItsOwnCrypto() {
        noClasses()
                .that().resideInAPackage("org.jebol.domain..")
                .and().haveNameNotMatching("org\\.jebol\\.domain\\.host\\.JvmDigests(\\$.*)?")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "javax.crypto..", "java.security.spec..", "java.security.interfaces..")
                .orShould().dependOnClassesThat().haveNameMatching(
                        "java\\.security\\.(Key|PublicKey|PrivateKey|KeyPair|KeyPairGenerator|KeyFactory"
                                + "|Signature|AlgorithmParameters|MessageDigest)")
                .because("TeaVM's class library has none of them, so the web and iOS would refuse")
                .check(production);
    }
}
