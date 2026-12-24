package org.jebol.domain.eval;

import org.jebol.domain.eval.compression.Octets;
import org.jebol.domain.eval.compression.deflate.DeflateCompressor;
import org.jebol.domain.host.DigestPort;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.Raised;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.IntPredicate;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.Checksum;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

public final class Encodings {

    private static final String URI_UNESCAPED =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
                    + "!#$&'()*+,-./:;=?@_~";

    private static final String URI_COMPONENT_UNESCAPED =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
                    + "!'()*-._~";

    public boolean isKeptByUri(int octet) {
        return octet < 128 && URI_UNESCAPED.indexOf(octet) >= 0;
    }

    public boolean isKeptByUriComponent(int octet) {
        return octet < 128 && URI_COMPONENT_UNESCAPED.indexOf(octet) >= 0;
    }

    private static char escapedSpaceFor(byte[] escape) {
        return escape.length == 1 && escape[0] == '=' ? '_' : '+';
    }

    public byte[] percentEncode(
            byte[] octets, IntPredicate keep,
            byte[] escape, boolean spaceIsSpecial) {

        Octets encoded = new Octets();
        for (byte each : octets) {
            int octet = each & 0xFF;
            if (spaceIsSpecial && octet == ' ') {
                encoded.write(escapedSpaceFor(escape));
                continue;
            }
            if (spaceIsSpecial && octet == escapedSpaceFor(escape)) {
                escapeInto(encoded, escape, octet);
                continue;
            }
            if (keep.test(octet)) {
                encoded.write(octet);
                continue;
            }
            escapeInto(encoded, escape, octet);
        }
        return encoded.toArray();
    }

    private void escapeInto(Octets encoded, byte[] escape, int octet) {
        String digits = String.format("%02X", octet);
        for (byte each : escape) {
            encoded.write(each & 0xFF);
        }
        encoded.write(digits.charAt(0));
        encoded.write(digits.charAt(1));
    }

    public byte[] percentDecode(byte[] octets, byte[] escape, boolean spaceIsSpecial) {
        Octets decoded = new Octets();
        char special = escapedSpaceFor(escape);
        int at = 0;
        while (at < octets.length) {
            OptionalInt escaped = readEscapedOctet(octets, at, escape);
            if (escaped.isPresent()) {
                decoded.write(escaped.getAsInt());
                at += escape.length + 2;
                continue;
            }
            decoded.write(spaceIsSpecial && octets[at] == special ? ' ' : octets[at] & 0xFF);
            at++;
        }
        return decoded.toArray();
    }

    private static OptionalInt readEscapedOctet(byte[] octets, int at, byte[] escape) {
        int digitsFrom = at + escape.length;
        if (digitsFrom + 2 > octets.length
                || !Arrays.equals(octets, at, digitsFrom, escape, 0, escape.length)) {
            return OptionalInt.empty();
        }
        int high = readHexDigit(octets[digitsFrom]);
        int low = readHexDigit(octets[digitsFrom + 1]);
        return high < 0 || low < 0 ? OptionalInt.empty() : OptionalInt.of(high * 16 + low);
    }

    private static int readHexDigit(byte octet) {
        return Character.digit(octet & 0xFF, 16);
    }

    public boolean setHolds(BitsetValue set, int octet) {
        return set.holds(octet);
    }

    public static final List<Integer> BASES = List.of(2, 16, 36, 64, 85);

    private static final String BASE64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private static final String BASE64_URL =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    public String enbase(byte[] octets, int base, boolean urlSafe) {
        return switch (base) {
            case 16 -> hexText(octets);
            case 2 -> bitsAsText(octets);
            case 64 -> writeBase64Of(octets, urlSafe ? BASE64_URL : BASE64);
            default -> findOptionalBase(base).enbase(octets);
        };
    }

    public byte[] debase(String text, int base, boolean urlSafe) {
        return switch (base) {
            case 16 -> octetsFromHex(text);
            case 2 -> octetsFromBits(text);
            case 64 -> octetsFromBase64(text, urlSafe ? BASE64_URL : BASE64);
            default -> findOptionalBase(base).debase(text);
        };
    }

    private OptionalBase findOptionalBase(int base) {
        return OptionalBasesFound.named(base).orElseThrow(() -> Raised.of(EvaluationFailure.FEATURE_NA));
    }

    private String hexText(byte[] octets) {
        StringBuilder text = new StringBuilder(octets.length * 2);
        for (byte each : octets) {
            text.append(String.format("%02X", each & 0xFF));
        }
        return text.toString();
    }

    private boolean isSkippedBetweenDigits(char letter) {
        return letter == ' ' || letter == '\n' || letter == '\r';
    }

    private byte[] octetsFromHex(String text) {
        Octets decoded = new Octets();
        int nibblesSoFar = text.length() % 2;
        int accumulated = 0;
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            int digit = Character.digit(letter, 16);
            if (digit < 0) {
                if (isSkippedBetweenDigits(letter)) {
                    continue;
                }
                throw new IllegalArgumentException("not a hex digit");
            }
            accumulated = (accumulated << 4) + digit;
            if ((nibblesSoFar++ & 1) == 1) {
                decoded.write(accumulated & 0xFF);
            }
        }
        if ((nibblesSoFar & 1) == 1) {
            throw new IllegalArgumentException("odd number of hex digits");
        }
        return decoded.toArray();
    }

    private String bitsAsText(byte[] octets) {
        StringBuilder text = new StringBuilder(octets.length * 8);
        for (byte each : octets) {
            for (int bit = 7; bit >= 0; bit--) {
                text.append((each >> bit) & 1);
            }
        }
        return text.toString();
    }

    private byte[] octetsFromBits(String text) {
        Octets decoded = new Octets();
        int bitsSoFar = text.length() % 8;
        if (bitsSoFar != 0) {
            bitsSoFar = 8 - bitsSoFar;
        }
        int accumulated = 0;
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            if (letter != '0' && letter != '1') {
                if (isSkippedBetweenDigits(letter)) {
                    continue;
                }
                throw new IllegalArgumentException("not a bit");
            }
            accumulated = (accumulated << 1) + (letter - '0');
            if (bitsSoFar++ >= 7) {
                decoded.write(accumulated & 0xFF);
                bitsSoFar = 0;
                accumulated = 0;
            }
        }
        if (bitsSoFar != 0) {
            throw new IllegalArgumentException("bits do not fill whole octets");
        }
        return decoded.toArray();
    }

    private String writeBase64Of(byte[] octets, String alphabet) {
        StringBuilder text = new StringBuilder();
        for (int at = 0; at < octets.length; at += 3) {
            int remaining = Math.min(3, octets.length - at);
            int group = 0;
            for (int each = 0; each < 3; each++) {
                group <<= 8;
                if (each < remaining) {
                    group |= octets[at + each] & 0xFF;
                }
            }
            boolean padded = !BASE64_URL.equals(alphabet);
            for (int each = 0; each < 4; each++) {
                if (each <= remaining) {
                    text.append(alphabet.charAt((group >> (18 - each * 6)) & 0x3F));
                } else if (padded) {
                    text.append('=');
                }
            }
        }
        return text.toString();
    }

    private byte[] octetsFromBase64(String text, String alphabet) {
        Octets decoded = new Octets();
        boolean urlSafe = BASE64_URL.equals(alphabet);
        int group = 0;
        int inGroup = 0;
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            if (letter == '=') {
                if (inGroup == 3) {
                    decoded.write((group >> 10) & 0xFF);
                    decoded.write((group >> 2) & 0xFF);
                } else if (inGroup == 2 && text.indexOf('=', at + 1) >= 0) {
                    decoded.write((group >> 4) & 0xFF);
                } else {
                    throw new IllegalArgumentException(
                            "a base 64 padding that pads nothing");
                }
                return decoded.toArray();
            }
            int value = alphabet.indexOf(letter);
            if (value < 0) {
                if (!urlSafe && (letter == '-' || letter == '_')) {
                    return octetsFromBase64(text, BASE64_URL);
                }
                if (isSkippedBetweenDigits(letter) || letter == '\t') {
                    continue;
                }
                throw new IllegalArgumentException("not a base 64 digit");
            }
            group = (group << 6) + value;
            if (++inGroup == 4) {
                decoded.write((group >> 16) & 0xFF);
                decoded.write((group >> 8) & 0xFF);
                decoded.write(group & 0xFF);
                group = 0;
                inGroup = 0;
            }
        }
        if (inGroup == 0) {
            return decoded.toArray();
        }
        if (!urlSafe) {
            throw new IllegalArgumentException("a base 64 group that ends early");
        }
        if (inGroup == 3) {
            decoded.write((group >> 10) & 0xFF);
            decoded.write((group >> 2) & 0xFF);
        } else if (inGroup == 2) {
            decoded.write((group >> 4) & 0xFF);
        } else {
            throw new IllegalArgumentException("a base 64 group that ends early");
        }
        return decoded.toArray();
    }

    static final int LINE_WIDTH = 64;

    public String breakIntoLines(String text, int base, int byteCount) {
        return switch (base) {
            case 2 -> withBreaks(text, byteCount > 8, byteCount > 8 ? byteCount / 8 : 0);
            case 16 -> withBreaks(text, byteCount >= 32, byteCount / 32);
            case 64 -> withBreaks(text,
                    4 * (byteCount / 3 - 1) > LINE_WIDTH, byteCount / 3 / 16);
            default -> text;
        };
    }

    private String withBreaks(String text, boolean leading, int closedLines) {
        if (!leading && closedLines == 0) {
            return text;
        }
        StringBuilder broken = new StringBuilder(text.length() + closedLines + 1);
        if (leading) {
            broken.append('\n');
        }
        int at = 0;
        for (int line = 0; line < closedLines; line++) {
            int ends = Math.min(text.length(), at + LINE_WIDTH);
            broken.append(text, at, ends).append('\n');
            at = ends;
        }
        return broken.append(text, at, text.length()).toString();
    }

    public static final List<String> CYCLIC = List.of("crc32", "adler32", "crc24", "tcp");

    private static final List<String> CATALOGUE_ORDER = List.of(
            "adler32", "crc24", "crc32",
            "md4", "md5", "ripemd160",
            "sha1", "sha224", "sha256", "sha384", "sha512",
            "sha3-224", "sha3-256", "sha3-384", "sha3-512",
            "xxh3", "xxh32", "xxh64", "xxh128",
            "tcp");

    List<String> listChecksumMethods() {
        return CATALOGUE_ORDER.stream()
                .filter(method -> CYCLIC.contains(method) || canDigest(method))
                .collect(Lists.snapshot());
    }

    public boolean isDigest(String method) {
        return CATALOGUE_ORDER.contains(method) && !CYCLIC.contains(method);
    }

    private static final int MURMUR_MIXING_MULTIPLIER = 0xcc9e2d51;

    private static final int MURMUR_COMBINING_MULTIPLIER = 0x1b873593;

    private int mixBlockInto(int running, int block) {
        int mixed = Integer.rotateLeft(block * MURMUR_MIXING_MULTIPLIER, 15)
                * MURMUR_COMBINING_MULTIPLIER;
        return Integer.rotateLeft(running ^ mixed, 13) * 5 + 0xe6546b64;
    }

    private int avalanche(int hash) {
        int mixed = (hash ^ (hash >>> 16)) * 0x85ebca6b;
        mixed = (mixed ^ (mixed >>> 13)) * 0xc2b2ae35;
        return mixed ^ (mixed >>> 16);
    }

    private int readLittleEndianWordAt(byte[] octets, int from) {
        return (octets[from] & 0xFF)
                | ((octets[from + 1] & 0xFF) << 8)
                | ((octets[from + 2] & 0xFF) << 16)
                | ((octets[from + 3] & 0xFF) << 24);
    }

    public int hashWithMurmur(byte[] octets) {
        int hash = 0;
        int wholeWords = octets.length / 4;
        for (int word = 0; word < wholeWords; word++) {
            hash = mixBlockInto(hash, readLittleEndianWordAt(octets, word * 4));
        }
        int over = octets.length & 3;
        if (over > 0) {
            int trailing = 0;
            for (int step = 0; step < over; step++) {
                trailing ^= (octets[wholeWords * 4 + step] & 0xFF) << (step * 8);
            }
            hash ^= Integer.rotateLeft(trailing * MURMUR_MIXING_MULTIPLIER, 16)
                    * MURMUR_COMBINING_MULTIPLIER;
        }
        return avalanche(hash ^ octets.length);
    }

    public int hashCaseFolded(byte[] utf8) {
        int hash = 0;
        for (byte each : utf8) {
            hash = mixBlockInto(hash, Character.toLowerCase(each & 0xFF));
        }
        return avalanche(hash ^ utf8.length);
    }

    private final DigestPort port;

    public Encodings(DigestPort port) {
        this.port = port;
    }

    public byte[] digestOf(byte[] octets, String method) {
        Optional<CarriedDigest> carried = CarriedDigests.named(method);
        if (carried.isPresent()) {
            return carried.get().digest(octets);
        }
        try {
            return port.digestOf(method, octets);
        } catch (DigestPort.Refused refused) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
    }

    public byte[] digestWithKey(byte[] octets, String method, byte[] key) {
        Optional<CarriedDigest> carried = CarriedDigests.named(method);
        if (carried.isPresent()) {
            return carried.get().digestWithKey(octets, key);
        }
        try {
            return port.digestWithKey(method, octets, key);
        } catch (DigestPort.Refused refused) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
    }

    public DigestPort.RunningDigest startRunningDigest(String method) {
        Optional<CarriedDigest> carried = CarriedDigests.named(method);
        if (carried.isPresent()) {
            return carried.get().starting().get();
        }
        try {
            return port.start(method);
        } catch (DigestPort.Refused refused) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
    }

    public boolean canDigest(String method) {
        return CarriedDigests.named(method).isPresent() || port.methods().contains(method);
    }

    public long computeCyclicCheck(byte[] octets, String method) {
        return switch (method) {
            case "crc32" -> computeChecksum(new CRC32(), octets);
            case "adler32" -> computeChecksum(new Adler32(), octets);
            case "crc24" -> computeCrc24(octets);
            case "tcp" -> computeTcpSum(octets);
            default -> throw new IllegalArgumentException(method);
        };
    }

    private long computeChecksum(Checksum running, byte[] octets) {
        running.update(octets, 0, octets.length);
        return running.getValue();
    }

    public long computeChecksumSeed(byte[] octets) {
        return computeCrc24(octets);
    }

    private long computeCrc24(byte[] octets) {
        int running = 0xB704CE;
        for (byte each : octets) {
            running ^= (each & 0xFF) << 16;
            for (int bit = 0; bit < 8; bit++) {
                running <<= 1;
                if ((running & 0x1000000) != 0) {
                    running ^= 0x1864CFB;
                }
            }
        }
        return running & 0xFFFFFF;
    }

    private long computeTcpSum(byte[] octets) {
        int running = 0;
        for (int at = 0; at + 1 < octets.length; at += 2) {
            running += ((octets[at] & 0xFF) << 8) | (octets[at + 1] & 0xFF);
        }
        if (octets.length % 2 != 0) {
            running += octets[octets.length - 1] & 0xFF;
        }
        running = (running >>> 16) + (running & 0xFFFF);
        running += running >>> 16;
        return (~running) & 0xFFFF;
    }

    public byte[] compress(byte[] octets, String method, int level) {
        return switch (method) {
            case "gzip" -> new DeflateCompressor(level).wrapInGzip(octets);
            case "zlib" -> new DeflateCompressor(level).wrapInZlib(octets);
            case "deflate" -> new DeflateCompressor(level).deflate(octets);
            default -> throw new IllegalArgumentException(method);
        };
    }

    public byte[] decompress(byte[] octets, String method, int most) {
        if (octets.length == 0) {
            return octets;
        }
        return inflateUpTo(octets, method, most);
    }

    private static final int GZIP_MAGIC_FIRST = 0x1F;
    private static final int GZIP_MAGIC_SECOND = 0x8B;
    private static final int GZIP_HEADER_LENGTH = 10;
    private static final int GZIP_TRAILER_LENGTH = 8;

    /**
     * Decompresses deflate, zlib or gzip as COMPRESS's built-in method does, whatever an extension registered.
     * Data longer than {@code most} is read one byte past it and no further.
     */
    public static byte[] inflateUpTo(byte[] octets, String method, int most) {
        return switch (method) {
            case "gzip" -> ungzip(octets, most);
            case "zlib" -> inflate(octets, false, most).octets();
            default -> inflate(octets, true, most).octets();
        };
    }

    private record Inflated(byte[] octets, int taken, boolean whole) {
    }

    private static byte[] ungzip(byte[] octets, int most) {
        if (octets.length < GZIP_HEADER_LENGTH + GZIP_TRAILER_LENGTH
                || (octets[0] & 0xFF) != GZIP_MAGIC_FIRST
                || (octets[1] & 0xFF) != GZIP_MAGIC_SECOND) {
            throw new IllegalArgumentException("not gzip data");
        }
        int from = GZIP_HEADER_LENGTH;
        int flags = octets[3] & 0xFF;
        if ((flags & 0x04) != 0) {
            int extra = (octets[from] & 0xFF) | ((octets[from + 1] & 0xFF) << 8);
            from += 2 + extra;
        }
        if ((flags & 0x08) != 0) {
            from = skipPastNextZero(octets, from);
        }
        if ((flags & 0x10) != 0) {
            from = skipPastNextZero(octets, from);
        }
        if ((flags & 0x02) != 0) {
            from += 2;
        }
        if (octets.length - from < GZIP_TRAILER_LENGTH) {
            throw new IllegalArgumentException("gzip data ends early");
        }
        Inflated inflated = inflate(Arrays.copyOfRange(octets, from, octets.length), true, most);
        if (inflated.whole()) {
            requireSoundTrailer(octets, from + inflated.taken(), inflated.octets());
        }
        return inflated.octets();
    }

    private static void requireSoundTrailer(byte[] octets, int from, byte[] unpacked) {
        CRC32 checksum = new CRC32();
        checksum.update(unpacked, 0, unpacked.length);
        if (octets.length - from < GZIP_TRAILER_LENGTH
                || readLittleEndian32(octets, from) != (int) checksum.getValue()
                || readLittleEndian32(octets, from + 4) != unpacked.length) {
            throw new IllegalArgumentException("gzip data is damaged");
        }
    }

    private static int readLittleEndian32(byte[] octets, int from) {
        return (octets[from] & 0xFF) | (octets[from + 1] & 0xFF) << 8
                | (octets[from + 2] & 0xFF) << 16 | (octets[from + 3] & 0xFF) << 24;
    }

    private static int skipPastNextZero(byte[] octets, int from) {
        int at = from;
        while (at < octets.length && octets[at] != 0) {
            at++;
        }
        return at + 1;
    }

    private static Inflated inflate(byte[] octets, boolean raw, int most) {
        Inflater inflater = new Inflater(raw);
        try {
            byte[] given = raw ? withDummyByteRawInflateAsksFor(octets) : octets;
            inflater.setInput(given);
            Octets into = new Octets();
            byte[] page = new byte[8192];
            long untilPastMost = most + 1L;
            while (!inflater.finished() && untilPastMost > 0) {
                int written = inflater.inflate(page, 0, (int) Math.min(page.length, untilPastMost));
                into.write(page, 0, written);
                untilPastMost -= written;
                if (written == 0 && !inflater.finished()
                        && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IllegalArgumentException("compressed data ends early");
                }
            }
            return new Inflated(into.toArray(), given.length - inflater.getRemaining(), inflater.finished());
        } catch (DataFormatException notDeflate) {
            throw new IllegalArgumentException("not deflate data");
        } finally {
            inflater.end();
        }
    }

    private static byte[] withDummyByteRawInflateAsksFor(byte[] octets) {
        return Arrays.copyOf(octets, octets.length + 1);
    }

    public boolean cloak(boolean decode, byte[] octets, byte[] key) {
        if (octets.length == 0) {
            return true;
        }
        if (key.length == 0) {
            return false;
        }
        int keyLength = key.length;
        for (int at = octets.length - 1; decode && at > 0; at--) {
            octets[at] ^= (byte) (octets[at - 1] ^ key[at % keyLength]);
        }
        int running = 0xA5;
        for (int at = 1; at < octets.length; at++) {
            running += octets[at] & 0xFF;
        }
        octets[0] ^= (byte) running;
        if (!decode) {
            for (int at = 1; at < octets.length; at++) {
                octets[at] ^= (byte) (octets[at - 1] ^ key[at % keyLength]);
            }
        }
        return true;
    }

    public byte[] hashKey(byte[] key) {
        if (key.length == 0) {
            return key;
        }
        byte[] cycled = new byte[20];
        for (int at = 0; at < cycled.length; at++) {
            cycled[at] = key[at % key.length];
        }
        return digestOf(cycled, "sha1");
    }

    public String canonicalCharacterSetName(String asked) {
        return codepages.getOrDefault(asked.toLowerCase(Locale.ROOT), asked);
    }

    private static final String REBOL_CODEPAGES =
            "UTF-8:65001,UTF8,CP65001;"
            + "UTF-16LE:1200,UTF16LE,UCS-2LE,UCS2LE,UCS-2-INTERNAL,CP1200;"
            + "UTF-16BE:1201,UTF16BE,UCS-2BE,UCS2BE,unicodeFFFE,CP1201;"
            + "UTF-32LE:12000,UTF32LE,UCS-4LE,UCS4LE,CP12000;"
            + "UTF-32BE:12001,UTF32BE,UCS-4BE,UCS4BE,CP12001;UTF-16:2,UCS-2,UCS2;"
            + "UTF-32:4,UCS-4,UCS4;ANSI_X3.4-1968:20127;ISO-8859-1:28591;"
            + "CP1250:1250,MS-EE;"
            + "CP1251:1251,MS-CYRL;CP1252:1252,MS-ANSI;CP1253:1253,MS-GREEK;"
            + "CP1254:1254,MS-TURK;CP1255:1255,MS-HEBR;CP1256:1256,MS-ARAB;"
            + "CP1257:1257,WINBALTRIM;CP1258:1258;850:850;862:862,DOS-862;866:866;"
            + "CP874:874;CP932:932,SHIFFT_JIS,SHIFFT_JIS-MS,SJIS-MS,SJIS-OPEN,SJIS-WIN;"
            + "CP50221:50221,ISO-2022-JP-MS,ISO2022-JP,ISO2022-JP-MS,WINDOWS-50221;"
            + "CP936:936;CP950:950,BIG-5;CP949:949,UHC;437:437;CP737:737;"
            + "CP775:775,CSPC775BALTIC;852:852;855:855,CSIBM855;857:857;CP858:858;"
            + "860:860;861:861;863:863;CP864:864;865:865;869:869;IBM037:37;IBM500:500;"
            + "ASMO-708:708;IBM870:870;CP875:875;IBM1026:1026;IBM01140:1140;"
            + "IBM01141:1141;IBM01142:1142;IBM01143:1143;IBM01144:1144;IBM01145:1145;"
            + "IBM01146:1146;IBM01147:1147;IBM01148:1148;IBM01149:1149;IBM273:20273;"
            + "IBM277:20277;IBM278:20278;IBM280:20280;IBM284:20284;IBM285:20285;"
            + "IBM290:20290;IBM297:20297;IBM420:20420;IBM424:20424;IBM-Thai:20838;"
            + "KOI8-R:20866;IBM871:20871;EUC-JP:20932;CP1025:21025;KOI8-U:21866;"
            + "ISO-8859-2:28592,ISO_8859_2;ISO-8859-3:28593,ISO_8859_3;"
            + "ISO-8859-4:28594,ISO_8859_4;ISO-8859-5:28595,ISO_8859_5;"
            + "ISO-8859-6:28596,ISO_8859_6;ISO-8859-7:28597,ISO_8859_7;"
            + "ISO-8859-8:28598,ISO_8859_8;ISO-8859-9:28599,ISO_8859_9;"
            + "ISO-8859-13:28603,ISO_8859_13;ISO-8859-15:28605,ISO_8859_15;"
            + "ISO-2022-JP:50220,50222;ISO-2022-KR:50225,ISO2022-KR;EUC-CN:51936;"
            + "EUC-KR:51949;GB18030:54936";

    private final Map<String, String> codepages = listSpellingsByName();

    private Map<String, String> listSpellingsByName() {
        Map<String, String> found = new HashMap<>();
        for (String group : REBOL_CODEPAGES.split(";")) {
            String[] halves = group.split(":", 2);
            found.put(halves[0].toLowerCase(Locale.ROOT), halves[0]);
            for (String spelling : halves[1].split(",")) {
                found.put(spelling.toLowerCase(Locale.ROOT), halves[0]);
            }
        }
        return Collections.unmodifiableMap(found);
    }

    public void swapEndian(byte[] octets, int howFar, int width) {
        for (int at = 0; at + width <= Math.min(howFar, octets.length); at += width) {
            for (int each = 0; each < width / 2; each++) {
                byte held = octets[at + each];
                octets[at + each] = octets[at + width - 1 - each];
                octets[at + width - 1 - each] = held;
            }
        }
    }
}
