package dev.jebol.devtools;

import dev.jebol.domain.host.GuiLook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class AppRebIsReadTest {

    @TempDir
    Path directory;

    private AppDeclaration declared(ATestApp app) {
        AppReb.Reading reading = AppReb.read(app.directory());
        assertThat(reading).isInstanceOf(AppReb.Declared.class);
        return ((AppReb.Declared) reading).declaration();
    }

    private List<FieldFault> refused(ATestApp app) {
        AppReb.Reading reading = AppReb.read(app.directory());
        assertThat(reading).isInstanceOf(AppReb.Refused.class);
        return ((AppReb.Refused) reading).faults();
    }

    private ATestApp smallestWith(String moreFields) {
        return ATestApp.smallestIn(directory).withAppReb(ATestApp.SMALLEST_APP_REB + moreFields);
    }

    private ATestApp smallestReplacing(String field, String replacement) {
        String source = ATestApp.SMALLEST_APP_REB.lines()
                .map(line -> line.startsWith(field + ":") ? replacement : line)
                .reduce("", (all, line) -> all + line + "\n");
        return ATestApp.smallestIn(directory).withAppReb(source);
    }

    @Test
    @DisplayName("a complete app.reb is read into every field, each in its own type")
    void aCompleteAppRebIsRead() {
        AppDeclaration declaration = declared(ATestApp.completeIn(directory));

        assertThat(declaration.title()).isEqualTo("Notes");
        assertThat(declaration.identity()).isEqualTo("com.example.notes");
        assertThat(declaration.version()).isEqualTo("1.2.3");
        assertThat(declaration.build()).isEqualTo(7);
        assertThat(declaration.icon()).isEqualTo(directory.resolve("icon.png"));
        assertThat(declaration.summary()).isEqualTo("Quick notes that sync nowhere");
        assertThat(declaration.publisher()).isEqualTo("Example Ltd");
        assertThat(declaration.contact()).isEqualTo("dev@example.com");
        assertThat(declaration.website()).contains("https://example.com/notes");
        assertThat(declaration.category()).isEqualTo(Category.PRODUCTIVITY);
        assertThat(declaration.colour()).isEqualTo(new Colour(0, 120, 215));
        assertThat(declaration.uses()).containsExactly(
                Map.entry(Service.NOTIFICATIONS, "Notes reminds you of a note at the time you set"),
                Map.entry(Service.CAMERA, "Notes attaches a photo to a note"));
        assertThat(declaration.requires()).containsExactly("sqlite", "postgres");
        assertThat(declaration.entry()).isEqualTo("main.reb");
        assertThat(declaration.iconForeground()).isEmpty();
    }

    @Test
    @DisplayName("what is optional takes its default when absent")
    void anAbsentOptionalFieldTakesItsDefault() {
        AppDeclaration declaration = declared(ATestApp.smallestIn(directory));

        assertThat(declaration.entry()).isEqualTo("main.reb");
        assertThat(declaration.category()).isEqualTo(Category.UTILITY);
        assertThat(declaration.colour()).isEqualTo(new Colour(255, 255, 255));
        assertThat(declaration.uses()).isEmpty();
        assertThat(declaration.requires()).isEmpty();
        assertThat(declaration.website()).isEmpty();
    }

    @Test
    @DisplayName("every missing required field is reported at once")
    void everyMissingFieldIsReportedAtOnce() {
        ATestApp app = ATestApp.smallestIn(directory).withAppReb("""
                id:        com.example.notes
                version:   1.2.3
                icon:      %icon.png
                summary:   "Quick notes that sync nowhere"
                publisher: "Example Ltd"
                """);

        assertThat(refused(app)).extracting(FieldFault::field, FieldFault::fault).containsExactly(
                tuple("title", Fault.MISSING),
                tuple("build", Fault.MISSING),
                tuple("contact", Fault.MISSING));
    }

    @Test
    @DisplayName("a fault names its field and what was expected")
    void aFaultNamesItsFieldAndWhatWasExpected() {
        ATestApp app = smallestReplacing("version", """
                version: "1.2.3"
                """.strip());

        assertThat(refused(app)).extracting(FieldFault::describe)
                .containsExactly("version: expected a tuple! of three parts, like 1.2.3, but was a string!");
    }

    @Test
    @DisplayName("faults of every kind are reported together, in the file's order")
    void faultsOfEveryKindAreReportedTogether() {
        ATestApp app = ATestApp.smallestIn(directory).withAppReb("""
                title:     "Notes"
                id:        notes
                version:   1.2.3
                build:     "7"
                icon:      %icon.png
                summary:   "Quick notes that sync nowhere"
                publisher: "Example Ltd"
                contact:   dev@example.com
                categry:   game
                """);

        assertThat(refused(app)).extracting(FieldFault::field, FieldFault::fault).containsExactly(
                tuple("id", Fault.MALFORMED),
                tuple("build", Fault.WRONG_TYPE),
                tuple("categry", Fault.UNKNOWN_FIELD));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"title: {}", "summary: {}", "publisher: {}"})
    @DisplayName("a required text may not be empty")
    void aRequiredTextMayNotBeEmpty(String field) {
        String name = field.substring(0, field.indexOf(':'));
        assertThat(refused(smallestReplacing(name, field)))
                .extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple(name, Fault.MALFORMED));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"notes", "com", "com.1example", "com..notes"})
    @DisplayName("an identity that is not two or more dotted parts, each starting with a letter, is malformed")
    void aMalformedIdentityIsRefused(String identity) {
        List<FieldFault> faults = refused(smallestReplacing("id", "id: " + identity));

        assertThat(faults).extracting(FieldFault::field).containsExactly("id");
        assertThat(faults.getFirst().describe())
                .isEqualTo("id: expected a word of two or more dotted parts, like com.example.notes");
    }

    @Test
    @DisplayName("an identity longer than Windows' 129 characters is refused, since its scheduled toasts break past it")
    void anIdentityTooLongForWindowsIsRefused() {
        String longest = "com." + "a".repeat(125);
        assertThat(refused(smallestReplacing("id", "id: " + longest + "b")))
                .extracting(FieldFault::describe)
                .containsExactly("id: expected at most 129 characters, as Windows' scheduled toasts need");
        assertThat(longest).hasSize(129);
        assertThat(declared(smallestReplacing("id", "id: " + longest)).identity()).isEqualTo(longest);
    }

    @Test
    @DisplayName("an identity in quotes is a string, not a word, and is the wrong type")
    void aQuotedIdentityIsTheWrongType() {
        assertThat(refused(smallestReplacing("id", "id: {com.example.notes}")))
                .extracting(FieldFault::fault).containsExactly(Fault.WRONG_TYPE);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"version: 1.2.3.4", "version: 1.2"})
    @DisplayName("a version is a tuple of exactly three parts")
    void aVersionIsThreeParts(String field) {
        assertThat(refused(smallestReplacing("version", field))).extracting(FieldFault::field).containsExactly("version");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"build: 0", "build: -3", "build: 2100000001"})
    @DisplayName("a build is a whole number from 1 to Android's largest version code")
    void aBuildIsInRange(String field) {
        assertThat(refused(smallestReplacing("build", field)))
                .extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("build", Fault.MALFORMED));
    }

    @Test
    @DisplayName("an icon that is not square is malformed")
    void anIconThatIsNotSquareIsRefused() {
        ATestApp app = ATestApp.smallestIn(directory).withIcon("icon.png", 1024, 1000);

        assertThat(refused(app)).extracting(FieldFault::describe)
                .containsExactly("icon: expected a square PNG of at least 1024 pixels");
    }

    @Test
    @DisplayName("an icon smaller than 1024 pixels is malformed")
    void aSmallIconIsRefused() {
        ATestApp app = ATestApp.smallestIn(directory).withIcon("icon.png", 512, 512);

        assertThat(refused(app)).extracting(FieldFault::field).containsExactly("icon");
    }

    @Test
    @DisplayName("an icon that is not a PNG is malformed, so an SVG is refused")
    void anIconThatIsNotAPngIsRefused() {
        ATestApp app = smallestReplacing("icon", "icon: %icon.svg")
                .withFile("icon.svg", "<svg xmlns='http://www.w3.org/2000/svg' width='1024' height='1024'/>");

        assertThat(refused(app)).extracting(FieldFault::field).containsExactly("icon");
    }

    @Test
    @DisplayName("an icon that is not there is malformed")
    void anAbsentIconIsRefused() {
        assertThat(refused(smallestReplacing("icon", "icon: %missing.png")))
                .extracting(FieldFault::field).containsExactly("icon");
    }

    @Test
    @DisplayName("an icon-foreground is checked as the icon is, and read when good")
    void anIconForegroundIsChecked() {
        AppDeclaration good = declared(smallestWith("icon-foreground: %front.png\n").withIcon("front.png", 1024, 1024));
        assertThat(good.iconForeground()).contains(directory.resolve("front.png"));

        ATestApp bad = smallestWith("icon-foreground: %front.png\n").withIcon("front.png", 100, 100);
        assertThat(refused(bad)).extracting(FieldFault::field).containsExactly("icon-foreground");
    }

    @Test
    @DisplayName("an entry chooses another script to start from")
    void anEntryChoosesAnotherScript() {
        ATestApp app = smallestWith("entry: %start/notes.reb\n").withFile("start/notes.reb", ATestApp.MAIN_SCRIPT);

        assertThat(declared(app).entry()).isEqualTo("start/notes.reb");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"entry: %absent.reb", "entry: %../outside.reb", "entry: %/etc/passwd"})
    @DisplayName("an entry that is not a script inside the app's directory is malformed")
    void anEntryOutsideTheAppIsRefused(String field) {
        assertThat(refused(smallestWith(field + "\n"))).extracting(FieldFault::describe)
                .containsExactly("entry: expected a script inside the app's directory");
    }

    @Test
    @DisplayName("with no entry, main.reb must be there")
    void mainRebMustBeThere() {
        ATestApp app = ATestApp.in(directory).withAppReb(ATestApp.SMALLEST_APP_REB).withIcon("icon.png", 1024, 1024);

        assertThat(refused(app)).extracting(FieldFault::field).containsExactly("entry");
    }

    @Test
    @DisplayName("a service in uses with no sentence is malformed, and one not known is an unknown word")
    void usesAreChecked() {
        ATestApp app = smallestWith("""
                uses: [
                    location ""
                    telepathy "reads your mind"
                ]
                """);

        assertThat(refused(app)).extracting(FieldFault::field, FieldFault::fault).containsExactly(
                tuple("uses", Fault.MALFORMED),
                tuple("uses", Fault.UNKNOWN_WORD));
    }

    @Test
    @DisplayName("a category outside the list is an unknown word, naming the list")
    void anUnknownCategoryIsRefused() {
        assertThat(refused(smallestWith("category: spreadsheets\n"))).extracting(FieldFault::describe)
                .containsExactly("category: expected one of utility, productivity, game, education, graphics, "
                        + "audio, video, developer, network, but was spreadsheets");
    }

    @ParameterizedTest
    @ValueSource(strings = {"oracle", "%../evil.jar", "%/tmp/sqlite", "{sqlite}", "http://203.0.113.1/sqlite.jar",
            "../../sqlite", "[sqlite]", "sqlite:"})
    @DisplayName("an extension that is not JEBOL's own, or is a path or an address, is an unknown word")
    void anUnknownExtensionIsRefused(String entry) {
        assertThat(refused(smallestWith("requires: [sqlite " + entry + "]\n")))
                .extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("requires", Fault.UNKNOWN_WORD));
    }

    @Test
    @DisplayName("a colour is a tuple of three parts")
    void aColourIsThreeParts() {
        assertThat(refused(smallestWith("colour: 1.2.3.4\n"))).extracting(FieldFault::field).containsExactly("colour");
    }

    @Test
    @DisplayName("a colour given is the GUI's seed, and none given leaves the GUI none, though the icons take white")
    void aGivenColourIsTheGuisSeed() {
        assertThat(declared(smallestWith("colour: 0.120.215\n")).declaredColour()).contains(new Colour(0, 120, 215));
        assertThat(declared(ATestApp.smallestIn(directory)).declaredColour()).isEmpty();
    }

    @Test
    @DisplayName("look: is material, material-dark, material-auto or r3-2010, and material when absent")
    void theLookIsOneOfFour() {
        assertThat(declared(smallestWith("look: r3-2010\n")).look()).isEqualTo(GuiLook.R3_2010);
        assertThat(declared(smallestWith("look: material\n")).look()).isEqualTo(GuiLook.MATERIAL);
        assertThat(declared(smallestWith("look: material-dark\n")).look()).isEqualTo(GuiLook.MATERIAL_DARK);
        assertThat(declared(smallestWith("look: material-auto\n")).look()).isEqualTo(GuiLook.MATERIAL_AUTO);
        assertThat(declared(ATestApp.smallestIn(directory)).look()).isEqualTo(GuiLook.MATERIAL);
    }

    @Test
    @DisplayName("any other look is an unknown word, and so is a look given as text")
    void anyOtherLookIsRefused() {
        assertThat(refused(smallestWith("look: gold\n")))
                .extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("look", Fault.UNKNOWN_WORD));
        assertThat(refused(smallestWith("look: {material}\n")))
                .extracting(FieldFault::field)
                .containsExactly("look");
    }

    @Test
    @DisplayName("product: is core or full, and full when absent")
    void theProductIsCoreOrFull() {
        assertThat(declared(smallestWith("product: core\n")).product()).isEqualTo(Product.CORE);
        assertThat(declared(smallestWith("product: full\n")).product()).isEqualTo(Product.FULL);
        assertThat(declared(ATestApp.smallestIn(directory)).product()).isEqualTo(Product.FULL);
    }

    @Test
    @DisplayName("files: is own or machine, and own when absent")
    void theFilesAreItsOwnOrTheMachines() {
        assertThat(declared(smallestWith("files: machine\n")).files()).isEqualTo(ReachOfFiles.MACHINE);
        assertThat(declared(smallestWith("files: own\n")).files()).isEqualTo(ReachOfFiles.OWN);
        assertThat(declared(ATestApp.smallestIn(directory)).files()).isEqualTo(ReachOfFiles.OWN);
    }

    @Test
    @DisplayName("any other files: is an unknown word, saying the two there are")
    void anyOtherFilesAreRefused() {
        List<FieldFault> faults = refused(smallestWith("files: all\n"));

        assertThat(faults).extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("files", Fault.UNKNOWN_WORD));
        assertThat(faults.get(0).describe()).contains("own, machine");
    }

    @Test
    @DisplayName("any other product is an unknown word, saying the two there are")
    void anyOtherProductIsRefused() {
        List<FieldFault> faults = refused(smallestWith("product: bulk\n"));

        assertThat(faults).extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("product", Fault.UNKNOWN_WORD));
        assertThat(faults.get(0).describe()).contains("core, full");
    }

    @Test
    @DisplayName("a field given twice is malformed, rather than one of them quietly winning")
    void aFieldGivenTwiceIsRefused() {
        assertThat(refused(smallestWith("title: {Other}\n")))
                .extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("title", Fault.MALFORMED));
    }

    @Test
    @DisplayName("nothing in app.reb is evaluated: an expression is the wrong type, not its result")
    void nothingIsEvaluated() {
        assertThat(refused(smallestReplacing("title", "title: join {No} {tes}")))
                .extracting(FieldFault::field).contains("title");
    }

    @Test
    @DisplayName("with no app.reb at all, that one fault is reported")
    void noAppRebIsRefused() {
        ATestApp app = ATestApp.in(directory).withFile("main.reb", ATestApp.MAIN_SCRIPT);

        assertThat(refused(app)).extracting(FieldFault::describe)
                .containsExactly("app.reb: expected a file at the top of the app's directory");
    }

    @Test
    @DisplayName("an app.reb that does not load is reported, not read in part")
    void anAppRebThatDoesNotLoadIsRefused() {
        ATestApp app = ATestApp.smallestIn(directory).withAppReb("title: {Notes\nid: com.example.notes\n");

        assertThat(refused(app)).extracting(FieldFault::field, FieldFault::fault)
                .containsExactly(tuple("app.reb", Fault.MALFORMED));
    }

    @Test
    @DisplayName("a command, where its downloads are and a licence are read, and are none when absent")
    void whatAPackageManagerNeedsIsRead() {
        AppDeclaration declaration = declared(smallestWith("""
                command:   notes-cli
                downloads: https://example.com/notes/v:version/
                licence:   "Apache-2.0"
                """));

        assertThat(declaration.command()).contains("notes-cli");
        assertThat(declaration.downloads()).contains("https://example.com/notes/v:version/");
        assertThat(declaration.licence()).contains("Apache-2.0");

        AppDeclaration withNone = declared(ATestApp.smallestIn(directory));
        assertThat(withNone.command()).isEmpty();
        assertThat(withNone.downloads()).isEmpty();
        assertThat(withNone.licence()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"no", "notes", "n2", "notes-2-go"})
    @DisplayName("a command is two or more small letters, digits and single hyphens")
    void aCommandEveryPackageManagerTakes(String name) {
        assertThat(declared(smallestWith("command: " + name + "\n")).command()).contains(name);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"n", "Notes", "-notes", "notes-", "notes--cli", "my_notes", "notes.cli", "notés"})
    @DisplayName("a command that a package manager would refuse is malformed")
    void aCommandAPackageManagerRefuses(String name) {
        assertThat(refused(smallestWith("command: " + name + "\n"))).extracting(FieldFault::describe).containsExactly(
                "command: expected two or more small letters, digits and single hyphens, starting with a letter");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"http://example.com/notes/", "ftp://example.com/", "https://", "file:///home/notes/"})
    @DisplayName("downloads that are not at an https address are malformed")
    void downloadsAreAtAnHttpsAddress(String address) {
        assertThat(refused(smallestWith("downloads: " + address + "\n"))).extracting(FieldFault::describe).containsExactly(
                "downloads: expected an https address, like https://example.com/notes/:version/");
    }

    @Test
    @DisplayName("an APT repository is at an https address of its own")
    void aRepositoryIsRead() {
        assertThat(declared(smallestWith("repository: https://example.com/apt/\n")).repository())
                .contains("https://example.com/apt/");
        assertThat(declared(ATestApp.smallestIn(directory)).repository()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"http://example.com/apt/", "https://example.com/apt/:version/"})
    @DisplayName("a repository without https, or at an address that changes with the version, is malformed")
    void aRepositoryStaysWhereItIs(String address) {
        assertThat(refused(smallestWith("repository: " + address + "\n"))).extracting(FieldFault::describe).containsExactly(
                "repository: expected an https address without :version, like https://example.com/apt/");
    }

    @Test
    @DisplayName("a command or downloads in quotes is the wrong type, and a licence may not be empty")
    void whatAPackageManagerNeedsIsChecked() {
        assertThat(refused(smallestWith("""
                command:   "notes"
                downloads: "https://example.com/notes/"
                licence:   ""
                """))).extracting(FieldFault::field, FieldFault::fault).containsExactly(
                tuple("command", Fault.WRONG_TYPE),
                tuple("downloads", Fault.WRONG_TYPE),
                tuple("licence", Fault.MALFORMED));
    }

    @Test
    @DisplayName("a website is a url")
    void aWebsiteIsAUrl() {
        assertThat(refused(smallestWith("website: {example.com}\n")))
                .extracting(FieldFault::fault).containsExactly(Fault.WRONG_TYPE);
        assertThat(declared(smallestWith("website: http://example.com\n")).website())
                .isEqualTo(Optional.of("http://example.com"));
    }
}
