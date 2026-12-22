package org.jebol.optional.checksums;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class KeyedDigestsFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource(delimiter = '|', textBlock = """
            md4       | {key}                     | #{32C43D6D6EDA7F1E464711473B956B68}
            md4       | #{}                       | #{98444DF21715FE461AF8E4F8D5EAA5CF}
            md4       | append/dup copy #{} 7 64  | #{A832858E56A41154FAE15BD279A523F2}
            md4       | append/dup copy #{} 7 65  | #{5F338C3A5972C7ACB6422C985BDD1B47}
            md4       | append/dup copy #{} 7 200 | #{940049FB28F178772C0E3E15F3D93DBC}
            ripemd160 | {key}                     | #{67FDCE738EBFC7372BCD38F03C023B5746724D18}
            ripemd160 | #{}                       | #{CF402F47AE89744C54EE3D8333677B26AAF3D8E2}
            ripemd160 | append/dup copy #{} 7 64  | #{1AB49041AE54EA524BBF11E46A4EB43BE9A4B404}
            ripemd160 | append/dup copy #{} 7 65  | #{86388FBBAE1627CAF198C379586E8F52071E27BC}
            ripemd160 | append/dup copy #{} 7 200 | #{2805084C21F223BB97D2167BCD418EB7D08DAC0A}
            sha3-224  | {key}                     | #{BB72E877EE89785B69FF53AE60AA8E5695F5B977E58598D1176F2361}
            sha3-224  | #{}                       | #{C3B41F143E4D0254E627B985100B0AA63D3C7D47FD1D9D3985C1D7EE}
            sha3-224  | append/dup copy #{} 7 64  | #{6A2A2B966363351CE2155144D294C91A49503180EE85D70AD3DAF74C}
            sha3-224  | append/dup copy #{} 7 65  | #{87E5675C688DFDB080FE4B86DCDBF85B7C8DF8C13F5C7CFEC41A8A0F}
            sha3-224  | append/dup copy #{} 7 200 | #{F6E9BE3F8864F02EBD7EE194E0C96A49FB7DC8B244345BB259280EC9}
            sha3-256  | {key}                     | #{B28892EB5B9CE1D7B75E77C49877D8D8ADFA4695E856D4C8C45A88D7FE6EBA6E}
            sha3-256  | #{}                       | #{B3FFFBF21509C476EC373E11AD2F80F071DB655EB41E194B65DA6DFDBD527B86}
            sha3-256  | append/dup copy #{} 7 64  | #{417A059DF7250956223E813CB4CC48B281538FEA39B49BE9C1402A0DA813C8E1}
            sha3-256  | append/dup copy #{} 7 65  | #{EE03FA7C6B96FACF1460FFB8FCA42EA39891A38DDB04A3522CEB269B8E0B2163}
            sha3-256  | append/dup copy #{} 7 200 | #{04F21F60E7053A984ED9520F027B72EDFC228F6740E23A2D1DAB0E3F5A6D5099}
            sha3-384  | {key}                     | #{7B18E7D70D55C3952C43A9E5A1F8E3ACE4041D0724E6F421D59EC494572C8429CED257155651DCBD0A506B9136405B31}
            sha3-384  | #{}                       | #{7C38CE58F091A981A6E8C121E809433DB2F394FC5B0DDDFD945E68463169688408E831C30836DC777D9CD35B382950BF}
            sha3-384  | append/dup copy #{} 7 64  | #{0EBE346E3656145172C92AB090A0B238216EE6978C620D629D1E40E497736F0E1DBA6551494E640923D24849CFDC13C0}
            sha3-384  | append/dup copy #{} 7 65  | #{4B8EE151F94D6AB1935ACB608D4C025647354A2267DE169CAC47EBDDF68002C9C07A7E5E9FA7D8078036E23256B7DCBA}
            sha3-384  | append/dup copy #{} 7 200 | #{CE1D7D82F750F5F7577065E08544154D30782960EAF8E68135A4371A5A9A3340EB10BF09CD887998904F6C213E934DCA}
            sha3-512  | {key}                     | #{A30EE55866EB795A7BC2F5A693C2402D8F3C8A5F9FE00E9724841266DE9414276191B482B883C36AA9841460D00F9C89194E71D0A08F12EB689B1AEEEF619ACE}
            sha3-512  | #{}                       | #{F9DDA63BEACDC9B455693F4D668D86FD140BE63854305BC47010709DEFEF7027C5BDF9BD3237FFF31E5238D6CE611916AF5DDFE783CEB809B35815D42E740C52}
            sha3-512  | append/dup copy #{} 7 64  | #{C184482D7BC57C0ECFA9751AD0ABFCB0162F744D383E452B697EDFA9D08EE6ABF7600F98CBD039D27035EFF0219326B1909F0D9B89CDBC3D88FFB02D9746E140}
            sha3-512  | append/dup copy #{} 7 65  | #{70BCD37A5C2F15CDD61AB310A3F051161907827F63F98EBB31A3016611FDB3E321CB41AD8360B6352EC10C51603A61258B0A4F482ACBE4C633E525B9EC9515AB}
            sha3-512  | append/dup copy #{} 7 200 | #{3B9AC5978C5928BB27CBFA670488B15A5BA68FD80A9F8072F4DB7B39CA21AE9838F89A7BDA07A276CDEB94512660BE1F74D99761E5CD95966643AC2EBBF714F7}
            """)
    @DisplayName("a keyed digest is the one a real 3.22.5 gives, either side of the key's block")
    void keysAsRebolDoes(String method, String key, String expected) {
        assertThat(answerTo(expected + " = checksum/with {abc} '" + method + " " + key)).isEqualTo("#(true)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"md4", "ripemd160", "sha3-224", "sha3-256", "sha3-384", "sha3-512"})
    @DisplayName("a whole number is no key")
    void refusesAWholeNumber(String method) {
        assertThat(answerTo("e: try [checksum/with {abc} '" + method + " 5] e/id")).isEqualTo("bad-refine");
    }
}
