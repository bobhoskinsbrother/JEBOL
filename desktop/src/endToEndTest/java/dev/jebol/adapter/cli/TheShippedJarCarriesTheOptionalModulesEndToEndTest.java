package dev.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheShippedJarCarriesTheOptionalModulesEndToEndTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            mysql         | to-sql [1 {a}]                        | (1,'a')
            csv           | to-csv [1 2]                          | 1,2
            xml           | first third decode 'xml {<a>b</a>}    | a none b
            html-entities | decode 'html-entities {&#65;}         | A
            wav           | length? encode 'wav #(i16! [0 1])     | 48
            ico           | codecs/ico/identify #{00000100}       | true
            plist         | codecs/plist/title                    | Property List File Format
            bbcode        | decode 'bbcode {[b]a[/b]}             | <p><b>a</b></p>
            swf           | codecs/swf/name                       | swf
            pdf           | codecs/pdf/name                       | pdf
            daytime       | system/schemes/daytime/spec/port      | 13
            prebol        | process-source [] 7                   | 7
            """)
    @DisplayName("the shipped jar imports the module from its optional part, and what it brings works")
    void importsTheModule(String name, String use, String answer) throws Exception {
        assertThat(linesPrintedBy("import '" + name + " print " + use)).containsExactly(answer);
    }

    @Test
    @DisplayName("the shipped jar carries the window functions and the three files of the GUI")
    void carriesView() throws Exception {
        assertThat(linesPrintedBy("""
                print native? :gui-metric
                print mold size-class? make gob! [size: 700x500]
                print native? :request-color
                print block? load bundled://r3-gui.reb
                print block? load bundled://jebol-controls.reb
                print block? load bundled://jebol-material.reb"""))
                .containsExactly("true", "medium", "true", "true", "true", "true");
    }

    @Test
    @DisplayName("the shipped jar has the parts that need no import: the colours and the whois and MIDI schemes")
    void carriesWhatNeedsNoImport() throws Exception {
        assertThat(linesPrintedBy("""
                print red
                print system/schemes/whois/spec/port
                print mold query midi:// none
                print second find words-of system/schemes 'serial"""))
                .containsExactly("255.0.0", "43", "[devices-in devices-out]", "midi");
    }

    @Test
    @DisplayName("and the natives that optional parts bring")
    void carriesOptionalNatives() throws Exception {
        assertThat(linesPrintedBy(
                "print form-oid #{2A} print mold filter #{0A141E28} 4 'sub print tint 0.0.0 255.255.255 0.5"))
                .containsExactly("1.2", "#{0A0A0A0A}", "128.128.128");
    }

    @Test
    @DisplayName("and the image codecs: the host's own and QOI, with their size? functions")
    void carriesImageCodecs() throws Exception {
        assertThat(linesPrintedBy("""
                foreach name [png jpeg gif bmp qoi] [
                    picture: decode name encode name make image! 3x2
                    print [name picture/size]
                ]
                print codecs/png/size? encode 'png make image! 3x2""")).containsExactly(
                "png 3x2", "jpeg 3x2", "gif 3x2", "bmp 3x2", "qoi 3x2", "3x2");
    }

    @Test
    @DisplayName("and the checksums and the two bases of R3's Bulk product")
    void carriesChecksumsAndBases() throws Exception {
        assertThat(linesPrintedBy("""
                print mold checksum {abc} 'md4
                print mold checksum {abc} 'ripemd160
                print length? checksum {abc} 'sha3-512
                print [enbase {abc} 36 enbase {abc} 85]""")).containsExactly(
                "#{A448017AAF21D8525FC10AE87AA6729D}",
                "#{8EB208F7E05D987A9B044A8E98C6B087F15A0BFC}",
                "64", "3SSIR @:E^");
    }

    @Test
    @DisplayName("and every cipher and curve of R3's Bulk product, RC4 among them")
    void carriesCiphersAndCurves() throws Exception {
        assertThat(linesPrintedBy("""
                print [length? system/catalog/ciphers length? system/catalog/elliptic-curves]
                print mold system/catalog/handles
                p: open crypt://chacha20 print p/spec/algorithm
                print ecdh/curve ecdh/init none 'bp512r1
                print mold rc4/stream rc4/key #{01} #{0102}""")).containsExactly(
                "42 13", "[rc4 dhm rsa ecdh crypt port-state!]", "chacha20", "bp512r1", "#{070A}");
    }

    @Test
    @DisplayName("and delect, which the GUI reads its layouts with")
    void carriesDelect() throws Exception {
        assertThat(linesPrintedBy("""
                dialect: context [default: [] cmd: [any-string! integer!]]
                commands: make block! 4
                delect dialect [cmd 3 a@b] commands
                print mold commands""")).containsExactly("[cmd a@b 3]");
    }

    private static List<String> linesPrintedBy(String source) throws Exception {
        Process running = new ProcessBuilder(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", System.getProperty("jebol.fullJar"),
                "--do", source))
                .redirectErrorStream(true)
                .start();
        running.getOutputStream().close();
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(running.waitFor()).isZero();
        return printed.lines().toList();
    }
}
