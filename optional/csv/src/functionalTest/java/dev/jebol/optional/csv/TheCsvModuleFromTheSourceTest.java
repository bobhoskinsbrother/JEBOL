package dev.jebol.optional.csv;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheCsvModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the module is stored at boot and not evaluated, so its words and codec are absent")
    void waitsForImport() {
        assertThat(answerTo("""
                reduce [block? system/modules/csv value? 'to-csv none? in lib 'to-csv none? find codecs 'csv]"""))
                .isEqualTo("[#(true) #(false) #(true) #(true)]");
    }

    @Test
    @DisplayName("the stored header keeps only what R3's boot writes, so its type is none")
    void storedHeaderIsRebuilt() {
        assertThat(answerTo("spec: first system/modules/csv reduce [spec/name spec/type spec/exports]"))
                .isEqualTo("[csv _ [to-csv load-csv]]");
    }

    @Test
    @DisplayName("importing it brings the words it exports and the codec")
    void importBringsWordsAndCodec() {
        assertThat(answerTo("""
                import 'csv
                reduce [module? system/modules/csv value? 'to-csv value? 'load-csv object? codecs/csv]"""))
                .isEqualTo("[#(true) #(true) #(true) #(true)]");
    }

    @Test
    @DisplayName("TO-CSV quotes text and doubles a quote inside it, and a block of blocks is one line each")
    void writesRows() {
        assertThat(answerTo("""
                import 'csv
                {1,"a b",^/2,"q""q",3.5^/} == to-csv [[1 "a b" #(none)] [2 {q"q} 3.5]]""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                import 'csv
                reduce ["1,2" == to-csv [1 2] "1;2" == to-csv/with [1 2] #";" empty? to-csv []]"""))
                .isEqualTo("[#(true) #(true) #(true)]");
    }

    @Test
    @DisplayName("LOAD-CSV reads quoted fields, a line break inside one, and an empty last field")
    void readsRows() {
        assertThat(answerTo("""
                import 'csv
                reduce [
                    [["a" {b "c" d} "3"] ["d" "e" "f"]] == load-csv {a,"b ""c"" d",3^/d,e,f}
                    [["a" "b^/c" ""]] == load-csv {a,"b^/c",}
                    [["a" "b"]] == load-csv/with "a;b" #";"
                    [["a" "b"] ["1" "2"]] == decode 'csv to binary! "a,b^/1,2^/"
                ]""")).isEqualTo("[#(true) #(true) #(true) #(true)]");
    }
}
