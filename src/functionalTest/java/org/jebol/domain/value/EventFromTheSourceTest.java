package org.jebol.domain.value;

import org.jebol.application.InterpreterForManyCases;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

class EventFromTheSourceTest {

    @RegisterExtension
    static final InterpreterForManyCases CASES = new InterpreterForManyCases();

    private static String answerTo(String source) {
        return CASES.display(source);
    }

    private static String readTheErrorIdFrom(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    private static final String TRUE = "#(true)";

    private static final String A_PORT = "p: to port! system/standard/port ";

    @Nested
    @DisplayName("the type, which is a position in a catalogue")
    class TheType {

        @Test
        @DisplayName("a type word is found in system/catalog/event-types and kept as its index")
        void keepsATypeWordAsItsIndex() {
            assertThat(answerTo("event? make event! [type: 'connect]")).isEqualTo(TRUE);
            assertThat(answerTo("e: make event! [type: 'connect] e/type"))
                    .isEqualTo("connect");
            assertThat(answerTo("e: make event! [type: 'close] e/type"))
                    .isEqualTo("close");
        }

        @Test
        @DisplayName("and the catalogue is what a script can read to find out which words those are")
        void letsAScriptReadTheCatalogue() {
            assertThat(answerTo("block? system/catalog/event-types")).isEqualTo(TRUE);
            assertThat(answerTo("first system/catalog/event-types")).isEqualTo("ignore");
            assertThat(answerTo("length? system/catalog/event-types")).isEqualTo("53");
        }

        @Test
        @DisplayName("the catalogue a script reads is word for word the one the datatype reads")
        void theScriptsCatalogueIsTheDatatypes() {
            assertThat(answerTo("to tag! form system/catalog/event-types"))
                    .isEqualTo("<" + String.join(" ", EventCatalogue.TYPES) + ">");
        }

        @Test
        @DisplayName("JEBOL's job, alarm, zoom and rotate come after back and forward, in the order the datatype reads")
        void jebolsOwnComeLast() {
            assertThat(answerTo("to tag! form skip system/catalog/event-types 49")).isEqualTo("<job alarm zoom rotate>");
            assertThat(answerTo("e: make event! [type: 'zoom] e/type")).isEqualTo("zoom");
            assertThat(answerTo("e: make event! [type: 'rotate] e/type")).isEqualTo("rotate");
        }

        @Test
        @DisplayName("JEBOL's back and forward come after the C's last, so every C index keeps its number")
        void backAndForwardComeLast() {
            assertThat(answerTo("pick system/catalog/event-types 47")).isEqualTo("char");
            assertThat(answerTo("pick system/catalog/event-types 48")).isEqualTo("back");
            assertThat(answerTo("pick system/catalog/event-types 49")).isEqualTo("forward");
            assertThat(answerTo("e: make event! [type: 'back] e/type")).isEqualTo("back");
            assertThat(answerTo("e: make event! [type: 'forward] e/type")).isEqualTo("forward");
        }

        @Test
        @DisplayName("a word the catalogue has not got is the wrong argument")
        void refusesAnUnknownType() {
            assertThat(readTheErrorIdFrom("make event! [type: 'nonsense]"))
                    .isEqualTo("invalid-arg");
        }

        @Test
        @DisplayName("and something that is not a word at all is a bad field set")
        void refusesANonWordType() {
            assertThat(readTheErrorIdFrom("make event! [type: 1]")).isEqualTo("bad-field-set");
            assertThat(readTheErrorIdFrom("make event! [type: \"connect\"]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("and both a word and a lit-word are accepted, which is why the spec can hold either")
        void acceptsAWordOrALitWord() {
            assertThat(answerTo("e: make event! [type: 'connect] e/type"))
                    .isEqualTo("connect");
            assertThat(answerTo("t: 'connect e: make event! [type: t] e/type"))
                    .isEqualTo("connect");
        }

        @Test
        @DisplayName("and a spec block may name its values rather than spell them out")
        void resolvesWordsAndPathsInTheSpec() {
            assertThat(answerTo("where: 3x4 e: make event! [offset: where] e/offset"))
                    .isEqualTo("3x4");
            assertThat(answerTo(
                    "o: make object! [n: 7] e: make event! [code: o/n] e/code"))
                    .isEqualTo("7");
            assertThat(answerTo(
                    "g: make gob! [size: 2x3] h: make gob! [size: g/size] h/size"))
                    .isEqualTo("2x3");
        }

        @Test
        @DisplayName("the type nothing set reads as none, and so does the first word in the list")
        void readsAsNoneWhenUnset() {
            assertThat(answerTo("e: make event! [] none? e/type")).isEqualTo(TRUE);
            assertThat(answerTo("e: make event! [type: 'ignore] none? e/type"))
                    .isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("offset, key and code: one field, three readings")
    class TheDataField {

        @Test
        @DisplayName("an offset is two signed shorts packed into the one data field")
        void packsAnOffset() {
            assertThat(answerTo("e: make event! [offset: 1x2] e/offset"))
                    .isEqualTo("1x2");
            assertThat(answerTo("e: make event! [offset: -5x-7] e/offset"))
                    .isEqualTo("-5x-7");
        }

        @Test
        @DisplayName("a half that will not fit in a short is refused, not truncated")
        void refusesAnOffsetHalfPastAShort() {
            assertThat(readTheErrorIdFrom("make event! [offset: 32768x0]"))
                    .isEqualTo("out-of-range");
            assertThat(readTheErrorIdFrom("make event! [offset: 65536x1]"))
                    .isEqualTo("out-of-range");
            assertThat(answerTo("e: make event! [offset: 32767x-32767] e/offset"))
                    .isEqualTo("32767x-32767");
            assertThat(readTheErrorIdFrom("make event! [offset: -32769x0]"))
                    .isEqualTo("out-of-range");
        }

        @Test
        @DisplayName("and an offset that is not a pair is a bad field set")
        void requiresAnOffsetToBeAPair() {
            assertThat(readTheErrorIdFrom("make event! [offset: 5]")).isEqualTo("bad-field-set");
            assertThat(readTheErrorIdFrom("make event! [offset: none]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("a key is a character, and setting one takes the offset away")
        void clearsTheOffsetForAKey() {
            assertThat(answerTo("e: make event! [type: 'key key: #\"A\"] e/key"))
                    .isEqualTo("#\"A\"");
            assertThat(answerTo(
                    "e: make event! [type: 'key key: #\"A\"] none? e/offset"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "e: make event! [offset: 1x2 key: #\"A\"] none? e/offset"))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and an offset takes the code away, the same way round")
        void clearsTheCodeForAnOffset() {
            assertThat(answerTo(
                    "e: make event! [type: 'custom code: 5 offset: 1x2] none? e/code"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "e: make event! [type: 'custom code: 5 offset: 1x2] e/offset"))
                    .isEqualTo("1x2");
        }

        @Test
        @DisplayName("a key with no type makes the event a key event")
        void makesAKeyEventFromAKey() {
            assertThat(answerTo("e: make event! [key: #\"B\"] e/type"))
                    .isEqualTo("key");
            assertThat(answerTo("e: make event! [key: #\"B\"] e/key"))
                    .isEqualTo("#\"B\"");
        }

        @Test
        @DisplayName("and only a key or key-up event reads a key back, though any type keeps the code")
        void onlyKeyTypesReadAKey() {
            assertThat(answerTo(
                    "e: make event! [type: 'custom key: #\"C\"] none? e/key"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("e: make event! [type: 'custom key: #\"C\"] e/code"))
                    .isEqualTo("67");
            assertThat(answerTo("e: make event! [type: 'key-up key: #\"C\"] e/key"))
                    .isEqualTo("#\"C\"");
            assertThat(answerTo("e: make event! [type: 'key-up key: #\"C\"] e/code"))
                    .isEqualTo("67");
        }

        @Test
        @DisplayName("a key given as a word is looked up in the key catalogue")
        void looksUpAWordKeyInTheCatalogue() {
            assertThat(answerTo("e: make event! [type: 'key key: 'page-up] to integer! e/key"))
                    .isEqualTo("65536");
            assertThat(answerTo("e: make event! [type: 'key key: 'end] to integer! e/key"))
                    .isEqualTo("196608");
            assertThat(answerTo("block? system/catalog/event-keys")).isEqualTo(TRUE);
            assertThat(answerTo("first system/catalog/event-keys")).isEqualTo("page-up");
        }

        @Test
        @DisplayName("a control event reads its key back out of that catalogue, from a plain number")
        void readsAControlEventsKeyFromTheCatalogue() {
            assertThat(answerTo("e: make event! [type: 'control code: 5] e/key"))
                    .isEqualTo("left");
            assertThat(answerTo("e: make event! [type: 'control-up code: 4] e/key"))
                    .isEqualTo("home");
        }

        @Test
        @DisplayName("but a key set by name gives no code, so a control event cannot read it back")
        void cannotReadBackAControlKeySetByName() {
            assertThat(answerTo("e: make event! [type: 'control key: 'left] none? e/key"))
                    .isEqualTo(TRUE);
            assertThat(answerTo("e: make event! [type: 'control key: 'left] none? e/code"))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a word the key catalogue has not got is refused")
        void refusesAnUnknownKey() {
            assertThat(readTheErrorIdFrom("make event! [key: 'nonsense]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("a key nothing set reads as none, and a key that is neither char nor word is refused")
        void readsAnUnsetKeyAsNone() {
            assertThat(answerTo("e: make event! [] none? e/key")).isEqualTo(TRUE);
            assertThat(readTheErrorIdFrom("make event! [key: 1]")).isEqualTo("bad-field-set");
            assertThat(readTheErrorIdFrom("make event! [key: \"A\"]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("a code is an integer, and nothing else")
        void takesOnlyAnIntegerCode() {
            assertThat(answerTo("e: make event! [type: 'custom code: 1] e/code"))
                    .isEqualTo("1");
            assertThat(answerTo("e: make event! [type: 'custom code: 1] e/type"))
                    .isEqualTo("custom");
            assertThat(readTheErrorIdFrom("make event! [code: \"1\"]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("and a code nothing set reads as none")
        void readsAnUnsetCodeAsNone() {
            assertThat(answerTo("e: make event! [] none? e/code")).isEqualTo(TRUE);
            assertThat(answerTo("e: make event! [type: 'custom code: 0] e/code"))
                    .isEqualTo("0");
            assertThat(answerTo("e: make event! [] none? e/offset")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("the shared slot: port, gob and data")
    class TheAttachedThing {

        @Test
        @DisplayName("a port goes in the slot and the model says it is there")
        void holdsAPort() {
            assertThat(answerTo(A_PORT + "e: make event! [port: p] same? p e/port"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(A_PORT + "e: make event! [port: p] port? e/port"))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("an object goes in the same slot under a different model")
        void holdsAnObject() {
            assertThat(answerTo(
                    "o: make object! [a: 1] e: make event! [port: o] object? e/port"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "o: make object! [a: 1] e: make event! [port: o] e/port/a"))
                    .isEqualTo("1");
        }

        @Test
        @DisplayName("and none means the event belongs to the GUI, whose port is the host's")
        void belongsToTheGuiWhenNone() {
            assertThat(answerTo("port? system/ports/event")).isEqualTo(TRUE);
            assertThat(answerTo(
                    "e: make event! [port: none] same? e/port system/ports/event"))
                    .isEqualTo(TRUE);
            assertThat(readTheErrorIdFrom("make event! [port: 1]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("and a gob puts the event in the same model, so it answers the same port")
        void agobMeansTheGuiToo() {
            assertThat(answerTo(
                    "g: make gob! [] e: make event! [gob: g] "
                            + "same? e/port system/ports/event"))
                    .as("`case SYM_WINDOW: case SYM_GOB:` sets EVM_GUI as well")
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a gob goes in the slot, and window is the same field under another name")
        void holdsAGob() {
            assertThat(answerTo(
                    "g: make gob! [] e: make event! [gob: g] same? g e/gob"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "g: make gob! [] e: make event! [gob: g] same? g e/window"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "g: make gob! [] e: make event! [window: g] same? g e/gob"))
                    .isEqualTo(TRUE);
            assertThat(readTheErrorIdFrom("make event! [gob: 1]")).isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("and a gob and a port cannot both be there, because there is one slot")
        void holdsOneThingAtATime() {
            assertThat(answerTo(A_PORT + "g: make gob! [] "
                    + "e: make event! [gob: g port: p] none? e/gob")).isEqualTo(TRUE);
            assertThat(answerTo(A_PORT + "g: make gob! [] "
                    + "e: make event! [gob: g port: p] same? p e/port")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a gob nothing set reads as none")
        void readsAnUnsetGobAsNone() {
            assertThat(answerTo("e: make event! [] none? e/gob")).isEqualTo(TRUE);
            assertThat(answerTo(A_PORT + "e: make event! [port: p] none? e/gob"))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and data is the dropped file, which only a drop-file event has")
        void holdsADroppedFileAsData() {
            assertThat(answerTo("e: make event! [] none? e/data")).isEqualTo(TRUE);
            assertThat(answerTo(
                    "e: make event! [type: 'drop-file] none? e/data")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("flags, which read as words and are written by the host")
    class TheFlags {

        @Test
        @DisplayName("three of them read back as a block, and the rest are the C's bookkeeping")
        void flagsReadAsWords() {
            assertThat(answerTo("e: make event! [] none? e/flags")).isEqualTo(TRUE);
            assertThat(readTheErrorIdFrom("make event! [flags: [double]]"))
                    .isEqualTo("bad-field-set");
        }
    }

    @Nested
    @DisplayName("making one, and what an event will not do")
    class MakingOne {

        @Test
        @DisplayName("a block of set-words fills the fields, and an empty one makes an empty event")
        void fillsTheFieldsFromABlock() {
            assertThat(answerTo("event? make event! []")).isEqualTo(TRUE);
            assertThat(answerTo("event? make event! [type: 'connect]")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a field name it does not know is a bad field set")
        void refusesAnUnknownField() {
            assertThat(readTheErrorIdFrom("make event! [nonsense: 1]"))
                    .isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("a set-word with nothing after it is read as none, not refused")
        void readsATrailingSetWordAsNone() {
            assertThat(answerTo("event? make event! [port:]")).isEqualTo(TRUE);
            assertThat(answerTo(
                    "e: make event! [port:] same? system/ports/event e/port"))
                    .isEqualTo(TRUE);
            assertThat(readTheErrorIdFrom("make event! [type:]")).isEqualTo("bad-field-set");
        }

        @Test
        @DisplayName("MAKE from an event and a block starts from nothing, not from that event")
        void makeFromAnEventDoesNotCopyIt() {
            assertThat(answerTo(
                    "e: make event! [type: 'connect] "
                    + "e2: make e [offset: 0x0] e2/offset")).isEqualTo("0x0");
            assertThat(answerTo(
                    "e: make event! [type: 'connect] "
                    + "e2: make e [offset: 0x0] none? e2/type")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and MAKE given an event alone answers that very event")
        void makeFromAnEventAlone() {
            assertThat(answerTo(
                    "e: make event! [type: 'connect] f: make event! e f/type"))
                    .isEqualTo("connect");
        }

        @Test
        @DisplayName("and anything else is the wrong argument")
        void refusesAnythingElse() {
            assertThat(readTheErrorIdFrom("make event! 1")).isEqualTo("expect-val");
            assertThat(readTheErrorIdFrom("make event! \"connect\"")).isEqualTo("expect-val");
        }

        @Test
        @DisplayName("an event has two arms and everything else is an operation it cannot do")
        void hasTwoArmsAndNoMore() {
            assertThat(readTheErrorIdFrom("length? make event! []")).isEqualTo("expect-arg");
            assertThat(readTheErrorIdFrom("append make event! [] 1")).isEqualTo("expect-arg");
            assertThat(readTheErrorIdFrom("copy make event! []")).isEqualTo("expect-arg");
        }

        @Test
        @DisplayName("reading a field it has not got is an invalid path")
        void raisesOnReadingAnUnknownField() {
            assertThat(readTheErrorIdFrom("e: make event! [] e/nonsense"))
                    .isEqualTo("invalid-path");
            assertThat(readTheErrorIdFrom("e: make event! [] e/1")).isEqualTo("invalid-path");
        }

        @Test
        @DisplayName("TO does exactly what MAKE does, sharing the one arm")
        void treatsToAsMake() {
            assertThat(answerTo("e: to event! [type: 'connect] e/type"))
                    .isEqualTo("connect");
            assertThat(readTheErrorIdFrom("to event! 1")).isEqualTo("expect-val");
        }

        @Test
        @DisplayName("and a field can be written through a path")
        void writesAFieldThroughAPath() {
            assertThat(answerTo("e: make event! [] e/type: 'connect e/type"))
                    .isEqualTo("connect");
            assertThat(answerTo("e: make event! [] e/offset: 3x4 e/offset"))
                    .isEqualTo("3x4");
            assertThat(readTheErrorIdFrom("e: make event! [] e/nonsense: 1"))
                    .isEqualTo("bad-path-set");
        }
    }

    @Nested
    @DisplayName("molding and comparing")
    class MoldingAndComparing {

        @Test
        @DisplayName("an event molds as the fields that answer something")
        void moldsTheFieldsThatAnswerSomething() {
            assertThat(answerTo("mold/flat make event! []")).isEqualTo("\"make event! []\"");
            assertThat(answerTo("mold/flat make event! [offset: 1x2]"))
                    .isEqualTo("\"make event! [ offset: 1x2]\"");
            assertThat(answerTo("mold/flat make event! [type: 'connect]"))
                    .isEqualTo("\"make event! [type: 'connect]\"");
        }

        @Test
        @DisplayName("two events are equal when their model, type and data agree")
        void equalityIsThreeFields() {
            assertThat(answerTo(
                    "equal? (make event! [type: 'connect]) (make event! [type: 'connect])"))
                    .isEqualTo(TRUE);
            assertThat(answerTo(
                    "equal? (make event! [type: 'connect]) (make event! [type: 'close])"))
                    .isEqualTo("#(false)");
            assertThat(answerTo(
                    "equal? (make event! [offset: 1x2]) (make event! [offset: 3x4])"))
                    .isEqualTo("#(false)");
        }

        @Test
        @DisplayName("and the flags take no part in it")
        void flagsAreNotCompared() {
            assertThat(answerTo(
                    "equal? (make event! [type: 'key key: #\"A\"]) "
                    + "(make event! [type: 'key key: #\"A\"])")).isEqualTo(TRUE);
        }
    }
}
