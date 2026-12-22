package org.jebol.optional.checksums;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RsaHashesWithRipemd160FromTheSourceTest {

    private static final String KEY = """
            n: #{B8092F6F04726A921CFAB2D313AE9D2F01C7CE465FAB7DA62C7A5C73FACE5FFB
                 A2F1DD80A29ADC43399CFCA22279B89A264810E5B926BB5E0D3F727A763E1601
                 3F89F8FEAC59D0FBDD5E8B0C52827E5490F13B84C3634E89C6D1731AE5F1A60F
                 88ED118D080E1AB2CAA532D06C2F7D2A0874DEE4E6B6E57283F6478DAF4253DB}
            e: #{010001}
            d: #{1FB8D198C8C2F214B273121CE911199DEF282229A636F8A70A96A2D608FEC6B3
                 A8C01906A1C0A0C3E3ABE82E085443DA2A4C14C18C3B1D63D653BFE754F759B2
                 5D19D1F35419C559B315F651675C8D05913B35CB631F550CD6E7A35F4F1DA7CC
                 A914467C6145F2760C2755387299AEA7C2A7835B68409CFED2ECB722B07B3DFD}
            p: #{F24D7B797432A7AAF05C29E032FAA297277A14F8A8C7B477EFF89D2215A1D41C
                 88E244EF9D8A617B35199D3FF844D6368067F0BED914EF608DC77FC6D9520045}
            q: #{C2707CA219CB8D445C7ABD31A8F12BB8EB4FCF17C56200B394019C0F8853BE17
                 1A71DA4C962A4E43B4A6C239781E10F13681C0854F5CED6FF9EEB0F26F3C959F}
            pub: rsa-init n e
            priv: rsa-init/private n e d p q
            msg: #{48656C6C6F}
            """;

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        String whole = KEY + source;
        interpreter.defineNewWordsIn(whole);
        return interpreter.display(interpreter.run(whole));
    }

    @Test
    @DisplayName("the signature is the one a real 3.22.5 makes, and it verifies")
    void signsAndVerifies() {
        assertThat(answerTo("""
                #{4F8872E83EC7FD0C9CF3FE76999AA002501956D2E3A4CD37584F084E4F044E05
                  F12C4B34898AF19E40DE0546AF82401AEB9388B7FEE6B7FDF0900F8F34270CC0
                  1AD6A6712BCE5F58CDB0676C9A066B6B5D162179E96D6BBD702008756B261E4E
                  C4491762C970ABD3CE8E284A8271E2531CC3C40DEABFB886A2AED2357D54C21A}
                = rsa/sign/hash priv msg 'ripemd160""")).isEqualTo("#(true)");
        assertThat(answerTo("rsa/verify/hash pub msg (rsa/sign/hash priv msg 'ripemd160) 'ripemd160"))
                .isEqualTo("#(true)");
        assertThat(answerTo("rsa/verify/hash pub msg (rsa/sign/hash priv msg 'ripemd160) 'sha1"))
                .isEqualTo("#(false)");
    }

    @Test
    @DisplayName("PSS and OAEP take it as well")
    void padsWithIt() {
        assertThat(answerTo("""
                rsa/verify/hash/pss pub msg (rsa/sign/hash/pss priv msg 'ripemd160) 'ripemd160"""))
                .isEqualTo("#(true)");
        assertThat(answerTo("""
                rsa/decrypt/hash/oaep priv (rsa/encrypt/hash/oaep pub msg 'ripemd160) 'ripemd160"""))
                .isEqualTo("#{48656C6C6F}");
    }

    @Test
    @DisplayName("R3 signs with neither MD4 nor SHA3, though it can take both digests")
    void signsWithNeitherMd4NorSha3() {
        assertThat(answerTo("none? rsa/sign/hash priv msg 'md4")).isEqualTo("#(true)");
        assertThat(answerTo("none? rsa/sign/hash priv msg 'sha3-256")).isEqualTo("#(true)");
    }
}
