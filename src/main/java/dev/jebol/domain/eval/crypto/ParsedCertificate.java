package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.host.VouchedNames;
import dev.jebol.domain.value.Lists;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

record ParsedCertificate(
        byte[] encoded,
        byte[] signedPart,
        String signatureAlgorithm,
        DerElement signatureParameters,
        byte[] signature,
        byte[] issuer,
        byte[] subject,
        Instant notBefore,
        Instant notAfter,
        boolean isAuthority,
        int mostAuthoritiesBelow,
        PublicKeyInfo key,
        VouchedNames names,
        Usage usage) {

    static final int NO_LIMIT = -1;

    private static final String SERVER_AUTHENTICATION = "1.3.6.1.5.5.7.3.1";
    private static final String ANY_PURPOSE = "2.5.29.37.0";

    private static final String BASIC_CONSTRAINTS = "2.5.29.19";
    private static final String ALTERNATIVE_NAMES = "2.5.29.17";
    private static final String KEY_USAGE = "2.5.29.15";
    private static final String NAME_CONSTRAINTS = "2.5.29.30";
    private static final String CERTIFICATE_POLICIES = "2.5.29.32";
    private static final String EXTENDED_KEY_USAGE = "2.5.29.37";
    private static final Set<String> UNDERSTOOD = Set.of(
            BASIC_CONSTRAINTS, ALTERNATIVE_NAMES, KEY_USAGE, CERTIFICATE_POLICIES, EXTENDED_KEY_USAGE);
    private static final Set<String> PURPOSES_OF_A_SERVER = Set.of(SERVER_AUTHENTICATION, ANY_PURPOSE);
    private static final int KEY_CERT_SIGN = 0x04;
    private static final int EXPLICIT_VERSION = 0;
    private static final int EXTENSIONS = 3;
    private static final int DNS_NAME = 2;
    private static final int IP_ADDRESS = 7;
    private static final int IPV4_OCTETS = 4;
    private static final int IPV6_OCTETS = 16;
    private static final int UTC_TIME_CENTURY_SPLIT = 50;

    record PublicKeyInfo(String algorithm, Optional<String> curve, byte[] keyOctets) {
    }

    record Usage(boolean maySignCertificates, boolean mayServe, boolean isUnderstood) {
        static final Usage UNRESTRICTED = new Usage(true, true, true);
    }

    static Optional<ParsedCertificate> read(byte[] encoded) {
        try {
            return Optional.of(readOrThrow(encoded));
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static ParsedCertificate readOrThrow(byte[] encoded) {
        DerElement certificate = DerElement.readWhole(encoded).expect(DerElement.SEQUENCE);
        List<DerElement> parts = certificate.children();
        if (parts.size() != 3) {
            throw new DerElement.NotDer("a certificate is three parts");
        }
        DerElement signed = parts.get(0).expect(DerElement.SEQUENCE);
        DerElement algorithm = parts.get(1).expect(DerElement.SEQUENCE);
        byte[] signature = parts.get(2).bitStringOctets();

        List<DerElement> fields = signed.children();
        int at = Lists.first(fields).isContextTag(EXPLICIT_VERSION) ? 1 : 0;
        fields.get(at).expect(DerElement.INTEGER);
        fields.get(at + 1).expect(DerElement.SEQUENCE);
        byte[] issuer = fields.get(at + 2).expect(DerElement.SEQUENCE).whole();
        DerElement validity = fields.get(at + 3).expect(DerElement.SEQUENCE);
        byte[] subject = fields.get(at + 4).expect(DerElement.SEQUENCE).whole();
        PublicKeyInfo key = readPublicKey(fields.get(at + 5).expect(DerElement.SEQUENCE));
        Optional<DerElement> extensions = fields.subList(at + 6, fields.size()).stream()
                .filter(field -> field.isContextTag(EXTENSIONS))
                .findFirst();

        List<DerElement> algorithmParts = algorithm.children();
        DerElement parameters = algorithmParts.size() > 1 ? algorithmParts.get(1) : null;
        Constraints constraints = extensions.map(ParsedCertificate::readConstraints).orElse(Constraints.NONE);
        VouchedNames names = extensions.map(ParsedCertificate::readNames)
                .orElse(new VouchedNames(Set.of(), Set.of()));

        return new ParsedCertificate(encoded, signed.whole(), Lists.first(algorithmParts).objectIdentifier(),
                parameters, signature, issuer, subject,
                readTime(validity.child(0)), readTime(validity.child(1)),
                constraints.isAuthority, constraints.mostBelow, key, names,
                extensions.map(ParsedCertificate::readUsage).orElse(Usage.UNRESTRICTED));
    }

    private static Usage readUsage(DerElement wrapper) {
        boolean maySignCertificates = findExtension(wrapper, KEY_USAGE)
                .map(octets -> DerElement.readWhole(octets).expect(DerElement.BIT_STRING).contents())
                .map(bits -> bits.length > 1 && (bits[1] & KEY_CERT_SIGN) != 0)
                .orElse(true);
        boolean mayServe = findExtension(wrapper, EXTENDED_KEY_USAGE)
                .map(octets -> DerElement.readWhole(octets).expect(DerElement.SEQUENCE).children().stream()
                        .anyMatch(purpose -> PURPOSES_OF_A_SERVER.contains(purpose.objectIdentifier())))
                .orElse(true);
        boolean isUnderstood = readExtensionList(wrapper).stream().noneMatch(ParsedCertificate::isDemandNotUnderstood);
        return new Usage(maySignCertificates, mayServe, isUnderstood);
    }

    private static boolean isDemandNotUnderstood(DerElement extension) {
        List<DerElement> parts = extension.expect(DerElement.SEQUENCE).children();
        String identifier = Lists.first(parts).objectIdentifier();
        boolean isCritical = parts.size() > 2 && parts.get(1).expect(DerElement.BOOLEAN).contents()[0] != 0;
        return identifier.equals(NAME_CONSTRAINTS) || isCritical && !UNDERSTOOD.contains(identifier);
    }

    private record Constraints(boolean isAuthority, int mostBelow) {
        static final Constraints NONE = new Constraints(false, NO_LIMIT);
    }

    private static PublicKeyInfo readPublicKey(DerElement info) {
        DerElement algorithm = info.child(0).expect(DerElement.SEQUENCE);
        String algorithmName = algorithm.child(0).objectIdentifier();
        List<DerElement> algorithmParts = algorithm.children();
        Optional<String> curve = algorithmParts.size() > 1 && algorithmParts.get(1).tag() == DerElement.OBJECT_IDENTIFIER
                ? Optional.of(algorithmParts.get(1).objectIdentifier())
                : Optional.empty();
        return new PublicKeyInfo(algorithmName, curve, info.child(1).bitStringOctets());
    }

    private static List<DerElement> readExtensionList(DerElement wrapper) {
        return wrapper.child(0).expect(DerElement.SEQUENCE).children();
    }

    private static Optional<byte[]> findExtension(DerElement wrapper, String identifier) {
        for (DerElement extension : readExtensionList(wrapper)) {
            List<DerElement> parts = extension.expect(DerElement.SEQUENCE).children();
            if (Lists.first(parts).objectIdentifier().equals(identifier)) {
                return Optional.of(Lists.last(parts).expect(DerElement.OCTET_STRING).contents());
            }
        }
        return Optional.empty();
    }

    private static Constraints readConstraints(DerElement wrapper) {
        return findExtension(wrapper, BASIC_CONSTRAINTS).map(octets -> {
            List<DerElement> parts = DerElement.readWhole(octets).expect(DerElement.SEQUENCE).children();
            boolean isAuthority = !parts.isEmpty() && Lists.first(parts).tag() == DerElement.BOOLEAN
                    && Lists.first(parts).contents().length == 1 && Lists.first(parts).contents()[0] != 0;
            int mostBelow = parts.stream()
                    .filter(part -> part.tag() == DerElement.INTEGER)
                    .findFirst()
                    .map(part -> readSmallInteger(part.contents()))
                    .orElse(NO_LIMIT);
            return new Constraints(isAuthority, mostBelow);
        }).orElse(Constraints.NONE);
    }

    private static int readSmallInteger(byte[] octets) {
        if (octets.length == 0 || octets.length > 3 || octets[0] < 0) {
            throw new DerElement.NotDer("a path length that is no small number");
        }
        int value = 0;
        for (byte octet : octets) {
            value = (value << 8) | (octet & 0xFF);
        }
        return value;
    }

    private static VouchedNames readNames(DerElement wrapper) {
        return findExtension(wrapper, ALTERNATIVE_NAMES).map(octets -> {
            Set<String> dnsNames = new LinkedHashSet<>();
            Set<String> addresses = new LinkedHashSet<>();
            for (DerElement name : DerElement.readWhole(octets).expect(DerElement.SEQUENCE).children()) {
                if (name.isContextTag(DNS_NAME)) {
                    dnsNames.add(new String(name.contents(), StandardCharsets.US_ASCII));
                } else if (name.isContextTag(IP_ADDRESS)) {
                    writeAddress(name.contents()).ifPresent(addresses::add);
                }
            }
            return new VouchedNames(Set.copyOf(dnsNames), Set.copyOf(addresses));
        }).orElse(new VouchedNames(Set.of(), Set.of()));
    }

    private static Optional<String> writeAddress(byte[] octets) {
        if (octets.length == IPV4_OCTETS) {
            return Optional.of((octets[0] & 0xFF) + "." + (octets[1] & 0xFF) + "." + (octets[2] & 0xFF) + "." + (octets[3] & 0xFF));
        }
        if (octets.length == IPV6_OCTETS) {
            StringBuilder written = new StringBuilder();
            for (int group = 0; group < 8; group++) {
                if (group > 0) {
                    written.append(':');
                }
                written.append(Integer.toHexString(((octets[2 * group] & 0xFF) << 8) | (octets[2 * group + 1] & 0xFF)));
            }
            return Optional.of(written.toString());
        }
        return Optional.empty();
    }

    private static Instant readTime(DerElement time) {
        String text = new String(time.contents(), StandardCharsets.US_ASCII);
        if (!text.endsWith("Z")) {
            throw new DerElement.NotDer("a time not in UTC");
        }
        String digits = text.substring(0, text.length() - 1);
        int year;
        String rest;
        if (time.tag() == DerElement.UTC_TIME && digits.length() == 12) {
            int twoDigits = Integer.parseInt(digits.substring(0, 2));
            year = twoDigits < UTC_TIME_CENTURY_SPLIT ? 2000 + twoDigits : 1900 + twoDigits;
            rest = digits.substring(2);
        } else if (time.tag() == DerElement.GENERALIZED_TIME && digits.length() == 14) {
            year = Integer.parseInt(digits.substring(0, 4));
            rest = digits.substring(4);
        } else {
            throw new DerElement.NotDer("an unreadable time");
        }
        return LocalDateTime.of(year,
                Integer.parseInt(rest.substring(0, 2)), Integer.parseInt(rest.substring(2, 4)),
                Integer.parseInt(rest.substring(4, 6)), Integer.parseInt(rest.substring(6, 8)),
                Integer.parseInt(rest.substring(8, 10))).toInstant(ZoneOffset.UTC);
    }

    boolean isValidAt(Instant moment) {
        return !moment.isBefore(notBefore) && !moment.isAfter(notAfter);
    }

    boolean isIssuerNamedBy(ParsedCertificate certificate) {
        return Arrays.equals(subject, certificate.issuer);
    }

    boolean isSameAs(ParsedCertificate other) {
        return Arrays.equals(encoded, other.encoded);
    }
}
