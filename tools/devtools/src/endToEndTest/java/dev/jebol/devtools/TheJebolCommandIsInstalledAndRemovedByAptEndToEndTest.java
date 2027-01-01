package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@RunsOn(value = DESKTOP_LINUX, because = "the Ubuntu that APT installs it in is a Linux container")
class TheJebolCommandIsInstalledAndRemovedByAptEndToEndTest {

    private static final String FIRST = "3.22.5.8";
    private static final String SECOND = "3.22.5.9";
    private static final String READ_JEBOLS_REPOSITORY_ALONE = """
            apt-get update -o Dir::Etc::sourcelist=sources.list.d/jebol.sources -o Dir::Etc::sourceparts=- \
            -o APT::Get::List-Cleanup=0 -o APT::Update::Error-Mode=any""";

    @TempDir
    static Path directory;

    private static JebolPackaged packaged;
    private static UbuntuWithNoNetwork ubuntu;
    private static List<String> packagesBefore;
    private static List<String> sourcesBefore;

    @BeforeAll
    static void startUbuntu() throws Exception {
        packaged = new JebolPackaged(directory);
        packaged.makeSigningKey();
        ubuntu = new UbuntuWithNoNetwork(directory);
        packagesBefore = ubuntu.listPackages();
        sourcesBefore = ubuntu.listSources();
    }

    @AfterAll
    static void removeUbuntu() throws Exception {
        try {
            if (ubuntu != null) {
                ubuntu.close();
            }
        } finally {
            packaged.stopKeyAgent();
        }
    }

    private static void serve(String release) throws Exception {
        ubuntu.replaceFolder(packaged.forApt(release), "/served");
        ubuntu.run("""
                sed -i 's#^URIs: .*#URIs: file:/served#' /served/jebol.sources
                cp /served/jebol.sources /etc/apt/sources.list.d/
                """).requireSuccess();
    }

    private static String versionInstalled() throws Exception {
        return ubuntu.run("dpkg-query --show --showformat '${Version}' jebol").said();
    }

    @Test
    @Order(1)
    @DisplayName("installed from its signed repository, it brings the Java it needs")
    void isInstalledWithItsJava() throws Exception {
        assertThat(ubuntu.run("command -v java").status()).as("there is no Java yet").isNotZero();
        serve(FIRST);

        ubuntu.run(READ_JEBOLS_REPOSITORY_ALONE).requireSuccess();
        ubuntu.run("apt-get install --yes --no-install-recommends jebol").requireSuccess();

        assertThat(versionInstalled()).isEqualTo(FIRST);
        assertThat(ubuntu.run("dpkg --verify jebol").said()).isEmpty();
        assertThat(ubuntu.run("command -v objcopy").status()).as("Java's linker may not rely on binutils").isNotZero();
    }

    @Test
    @Order(2)
    @DisplayName("it runs a script, which has its arguments and the folder it is typed in, and ends with the script's status")
    void runsAScript() throws Exception {
        EndedProgram ended = ubuntu.run("""
                mkdir /mine && cd /mine && echo "to do" > todo.txt
                echo 'REBOL [] print [mold system/options/args read/string %todo.txt] quit/return 3' > list.reb
                jebol list.reb "two words"
                """);

        assertThat(ended.said()).contains("""
                ["two words"] to do""");
        assertThat(ended.status()).isEqualTo(3);
    }

    @Test
    @Order(3)
    @DisplayName("it writes an app and packages it, which needs a whole JDK")
    void packagesAnApp() throws Exception {
        ubuntu.run("cd /mine && jebol new my-app --linux && jebol package --linux my-app").requireSuccess();

        assertThat(ubuntu.run("find /mine/my-app/build/jebol/linux/package -type f | head -1").said()).isNotBlank();
    }

    @Test
    @Order(4)
    @DisplayName("upgraded to a release whose fourth number alone is higher, it is the new one and still runs")
    void isUpgraded() throws Exception {
        serve(SECOND);

        ubuntu.run(READ_JEBOLS_REPOSITORY_ALONE).requireSuccess();
        ubuntu.run("apt-get install --yes --only-upgrade jebol").requireSuccess();

        assertThat(versionInstalled()).isEqualTo(SECOND);
        assertThat(ubuntu.run("cd /mine && jebol list.reb").status()).isEqualTo(3);
    }

    @Test
    @Order(5)
    @DisplayName("a repository changed since it was signed is refused")
    void refusesAChangedRepository() throws Exception {
        ubuntu.run("sed -i 's/^Label: .*/Label: Changed/' /served/InRelease").requireSuccess();

        EndedProgram ended = ubuntu.run(READ_JEBOLS_REPOSITORY_ALONE);

        assertThat(ended.status()).isNotZero();
        assertThat(ended.said()).contains("signatures were invalid");
    }

    @Test
    @Order(6)
    @DisplayName("removed, it leaves neither a file, a source nor the Java it brought")
    void leavesUbuntuAsItWas() throws Exception {
        ubuntu.run("apt-get purge --yes jebol && apt-get autoremove --purge --yes").requireSuccess();
        ubuntu.run("rm /etc/apt/sources.list.d/jebol.sources").requireSuccess();

        assertThat(ubuntu.listSources()).isEqualTo(sourcesBefore);
        assertThat(ubuntu.listPackages()).containsAll(packagesBefore)
                .noneMatch(name -> name.contains("jebol") || name.contains("jdk") || name.contains("jre"));
        assertThat(ubuntu.run("find /usr /etc /opt /var/lib/dpkg -iname '*jebol*'").said()).isEmpty();
    }
}
