package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TheWebPackageTest {

    private static final String SITE = "build/jebol/web/site/";

    @TempDir
    Path directory;

    private static String quoted(String text) {
        return '"' + text + '"';
    }

    @Test
    @DisplayName("packageWeb makes a site of the app, the runtime, the page, the manifest and its icons")
    void packageWebMakesASite() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.completeRequiring(directory, "sqlite")
                .withFile("notes/list.reb", "REBOL []"));

        build.run("packageWeb");

        Path site = directory.resolve(SITE);
        assertThat(site.resolve("main.reb")).isRegularFile();
        assertThat(site.resolve("notes/list.reb")).isRegularFile();
        assertThat(site.resolve("jebol-web.wasm")).isRegularFile();
        assertThat(site.resolve("jebol-runner.js")).isRegularFile();
        assertThat(site.resolve("NotoSans-Regular.ttf")).isRegularFile();
        assertThat(site.resolve("app.reb")).doesNotExist();
        assertThat(site.resolve("build.gradle.kts")).doesNotExist();
        assertThat(build.read(SITE + "index.html")).contains("<title>Notes</title>")
                .contains("""
                        <link rel="manifest" href="manifest.webmanifest">""");
        assertThat(build.read(SITE + "manifest.webmanifest"))
                .contains("""
                        "name": "Notes",""")
                .contains("""
                        "id": "com.example.notes",""")
                .contains("""
                        "theme_color": "#0078d7",""");
        BufferedImage large = ImageIO.read(site.resolve("icons/icon-512.png").toFile());
        assertThat(large.getWidth()).isEqualTo(512);
        assertThat(ImageIO.read(site.resolve("icons/icon-192.png").toFile()).getWidth()).isEqualTo(192);
    }

    @Test
    @DisplayName("app.json carries the colour and look app.reb declares, for the page's GUI")
    void appJsonCarriesTheColourAndLook() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory)
                .withAppReb(ATestApp.SMALLEST_APP_REB + "colour: 0.120.215\nlook: r3-2010\n"));

        build.run("packageWeb");

        assertThat(build.read(SITE + "app.json"))
                .contains(quoted("colour") + ":" + quoted("0.120.215"))
                .contains(quoted("look") + ":" + quoted("r3-2010"));
    }

    @Test
    @DisplayName("app.json names the app's files and the entry app.reb declares")
    void appJsonNamesTheEntry() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory)
                .withAppReb(ATestApp.SMALLEST_APP_REB + "entry: %start/notes.reb\n")
                .withFile("start/notes.reb", ATestApp.MAIN_SCRIPT));

        build.run("packageWeb");

        assertThat(build.read(SITE + "app.json"))
                .contains(quoted("start/notes.reb"))
                .contains(quoted("main.reb"))
                .contains(quoted("look") + ":" + quoted("material"))
                .doesNotContain(quoted("colour"))
                .endsWith("""
                        "entry":"start/notes.reb"}""")
                .doesNotContain(quoted("app.reb"));
    }

    @Test
    @DisplayName("a file in web/files wins over the shared file of the same name")
    void aPlatformsFileWins() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));
        build.run("generateProjects");
        Files.writeString(directory.resolve("web/files/main.reb"), "REBOL [] print {the page's own}");

        build.run("packageWeb");

        assertThat(build.read(SITE + "main.reb")).contains("the page's own");
    }

    @Test
    @DisplayName("a signing key, a password file and a secret kept beside the app are not put into the package")
    void leavesOutWhatIsSecret() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory)
                .withFile("upload.jks", "a key")
                .withFile("keys/release.bin", "the key that is named")
                .withFile("keys/app.p12", "a key")
                .withFile("keys/App.KEYSTORE", "a key")
                .withFile("lib/.env", "PASSWORD=secret")
                .withFile(".env.local", "PASSWORD=secret")
                .withFile("lib/environment.txt", "not a secret")
                .withFile(SigningKey.FILE, "storeFile=keys/release.bin\nstorePassword=s\nkeyAlias=a\nkeyPassword=k\n"));

        build.run("packageWeb");

        Path site = directory.resolve(SITE);
        assertThat(site.resolve("lib/environment.txt")).isRegularFile();
        for (String secret : List.of("upload.jks", "keys/release.bin", "keys/app.p12", "keys/App.KEYSTORE", "lib/.env",
                ".env.local", SigningKey.FILE)) {
            assertThat(site.resolve(secret)).doesNotExist();
            assertThat(build.read(SITE + "app.json")).doesNotContain(secret);
        }
    }

    @Test
    @DisplayName("an app's file with the name of one the site has itself is left out, and the build says so")
    void leavesOutWhatTheSiteHasItself() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory)
                .withFile("index.html", "the app's own")
                .withFile("app.json", "the app's own")
                .withFile("pages/index.html", "the app's own"));

        String said = build.run("packageWeb").getOutput();

        assertThat(said).contains("left out app.json and index.html: the package has files of its own by those names");
        assertThat(build.read(SITE + "index.html")).contains("<title>Notes</title>");
        assertThat(build.read(SITE + "pages/index.html")).isEqualTo("the app's own");
        assertThat(build.read(SITE + "app.json")).startsWith("""
                {"files":["icon.png","main.reb","pages/index.html"]""");
    }

    @Test
    @DisplayName("an edit to app.reb reaches the next package with nothing regenerated")
    void anEditToAppRebReachesThePackage() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));
        build.run("packageWeb");
        Files.writeString(directory.resolve("app.reb"),
                ATestApp.SMALLEST_APP_REB.replace("Notes", "Jottings"));

        build.run("packageWeb");

        assertThat(build.read(SITE + "index.html")).contains("<title>Jottings</title>");
        assertThat(build.read(SITE + "manifest.webmanifest")).contains("""
                "name": "Jottings",""");
        assertThat(build.read("web/manifest.webmanifest")).contains("${jebol.title}");
    }

    @Test
    @DisplayName("an extension a page cannot have stops the build, naming it and where it can be had, and makes no site")
    void anExtensionThePageCannotHaveStopsTheBuild() {
        AnAppBuild build = AnAppBuild.of(ATestApp.completeRequiring(directory, "sqlite postgres"));

        assertThat(build.fail("packageWeb").getOutput())
                .contains("requires: postgres is not available on the web, only on Linux, macOS and Windows");
        assertThat(directory.resolve(SITE)).doesNotExist();
        assertThat(directory.resolve("web")).doesNotExist();
    }

    @Test
    @DisplayName("an app that says product: core gets the smaller runtime, and the full one otherwise")
    void aCoreAppGetsTheSmallerRuntime() throws Exception {
        AnAppBuild full = AnAppBuild.of(ATestApp.smallestIn(directory.resolve("full")));
        full.run("packageWeb");
        AnAppBuild core = AnAppBuild.of(ATestApp.smallestIn(directory.resolve("core"))
                .withAppReb(ATestApp.SMALLEST_APP_REB + "product: core\n"));
        core.run("packageWeb");

        assertThat(Files.size(directory.resolve("core/" + SITE + "jebol-web.wasm")))
                .isPositive()
                .isLessThan(Files.size(directory.resolve("full/" + SITE + "jebol-web.wasm")));
        assertThat(directory.resolve("core/" + SITE + "jebol-web-runtime.js")).isRegularFile();
    }

    @Test
    @DisplayName("the site holds the licences of JEBOL, of the work in it and of its fonts")
    void holdsItsLicences() {
        AnAppBuild.of(ATestApp.smallestIn(directory)).run("packageWeb");

        for (String licence : List.of("JEBOL-LICENSE.txt", "JEBOL-NOTICE.txt", "NotoSans-OFL.txt")) {
            assertThat(directory.resolve(SITE + licence)).isNotEmptyFile();
        }
    }

    @Test
    @DisplayName("SQLite's page files are in the site only when app.reb requires SQLite")
    void sqliteIsCarriedOnlyWhenRequired() {
        AnAppBuild plain = AnAppBuild.of(ATestApp.smallestIn(directory.resolve("plain")));
        plain.run("packageWeb");
        AnAppBuild requiring = AnAppBuild.of(ATestApp.completeRequiring(directory.resolve("requiring"), "sqlite brotli"));
        requiring.run("packageWeb");

        assertThat(plain.read(SITE + "app.json")).contains("""
                "requires":[]""");
        assertThat(requiring.read(SITE + "app.json")).contains("""
                "requires":["sqlite","brotli"]""");
        assertThat(directory.resolve("plain/" + SITE + "sqlite3.wasm")).doesNotExist();
        assertThat(directory.resolve("requiring/" + SITE + "sqlite3.wasm")).isRegularFile();
        assertThat(directory.resolve("requiring/" + SITE + "jebol-sqlite.js")).isRegularFile();
    }
}
