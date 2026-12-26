package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.CertificateMistrust;
import dev.jebol.domain.host.ChainVerdict;
import dev.jebol.domain.host.DigestPort;
import dev.jebol.domain.value.Lists;

import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class CoreCertificateAuthority implements CertificateAuthority {

    @FunctionalInterface
    public interface SystemTrust {

        boolean trusts(List<byte[]> chain);

        static SystemTrust none() {
            return chain -> false;
        }
    }

    private static final int MOST_AUTHORITIES_BETWEEN_LEAF_AND_ROOT = 5;
    private static final int FEWEST_RSA_BITS = 1024;
    private static final String RSA_KEY = "1.2.840.113549.1.1.1";
    private static final String ELLIPTIC_CURVE_KEY = "1.2.840.10045.2.1";
    private static final String RSA_PSS = "1.2.840.113549.1.1.10";
    private static final Map<String, String> RSA_SIGNATURE_HASHES = Map.of(
            "1.2.840.113549.1.1.5", "sha1",
            "1.2.840.113549.1.1.14", "sha224",
            "1.2.840.113549.1.1.11", "sha256",
            "1.2.840.113549.1.1.12", "sha384",
            "1.2.840.113549.1.1.13", "sha512");
    private static final Map<String, String> ECDSA_SIGNATURE_HASHES = Map.of(
            "1.2.840.10045.4.1", "sha1",
            "1.2.840.10045.4.3.1", "sha224",
            "1.2.840.10045.4.3.2", "sha256",
            "1.2.840.10045.4.3.3", "sha384",
            "1.2.840.10045.4.3.4", "sha512");
    private static final Map<String, String> HASH_IDENTIFIERS = Map.of(
            "1.3.14.3.2.26", "sha1",
            "2.16.840.1.101.3.4.2.4", "sha224",
            "2.16.840.1.101.3.4.2.1", "sha256",
            "2.16.840.1.101.3.4.2.2", "sha384",
            "2.16.840.1.101.3.4.2.3", "sha512");
    private static final Map<String, String> CURVES = Map.of(
            "1.2.840.10045.3.1.7", "secp256r1",
            "1.3.132.0.34", "secp384r1",
            "1.3.132.0.35", "secp521r1");

    private final List<ParsedCertificate> anchors;
    private final Supplier<Instant> now;
    private final Encodings encodings;
    private final SystemTrust systemTrust;

    public CoreCertificateAuthority(List<byte[]> anchors, Supplier<Instant> now, DigestPort digests) {
        this(anchors, now, digests, SystemTrust.none());
    }

    public CoreCertificateAuthority(List<byte[]> anchors, Supplier<Instant> now, DigestPort digests,
                                    SystemTrust systemTrust) {
        this.anchors = anchors.stream().map(ParsedCertificate::read).flatMap(Optional::stream).collect(Lists.snapshot());
        this.now = now;
        this.encodings = new Encodings(digests);
        this.systemTrust = systemTrust;
    }

    @Override
    public ChainVerdict judge(List<byte[]> chain) {
        if (chain.isEmpty()) {
            return new ChainVerdict.Mistrusted(CertificateMistrust.NO_CERTIFICATE);
        }
        if (chain.size() > MOST_CERTIFICATES_SENT) {
            return new ChainVerdict.Mistrusted(CertificateMistrust.BROKEN_CHAIN);
        }
        Optional<ParsedCertificate> leaf = ParsedCertificate.read(Lists.first(chain));
        if (leaf.isEmpty() || leaf.get().isAuthority()) {
            return new ChainVerdict.Mistrusted(CertificateMistrust.BROKEN_CHAIN);
        }
        Instant moment = now.get();
        Optional<CertificateMistrust> outOfDate = checkDates(leaf.get(), moment);
        if (outOfDate.isPresent()) {
            return new ChainVerdict.Mistrusted(outOfDate.get());
        }
        Set<ParsedCertificate> candidates = parseEveryReadable(chain.subList(1, chain.size()));
        Set<ParsedCertificate> forServers = candidates.stream()
                .filter(candidate -> candidate.usage().mayServe()).collect(Collectors.toCollection(LinkedHashSet::new));
        PathSearch search = new PathSearch();
        if (isTrustAnchor(leaf.get())) {
            return new ChainVerdict.Trusted(leaf.get().names());
        }
        if (search.buildPathAt(moment, leaf.get(), forServers).isPresent() || systemTrust.trusts(chain)) {
            return leaf.get().usage().mayServe()
                    ? new ChainVerdict.Trusted(leaf.get().names())
                    : new ChainVerdict.Mistrusted(CertificateMistrust.WRONG_PURPOSE);
        }
        if (search.buildPathAt(moment, leaf.get(), candidates).isPresent()) {
            return new ChainVerdict.Mistrusted(CertificateMistrust.WRONG_PURPOSE);
        }
        if (search.hasBrokenIssuerSignature(leaf.get(), candidates)) {
            return new ChainVerdict.Mistrusted(CertificateMistrust.BROKEN_CHAIN);
        }
        return new ChainVerdict.Mistrusted(search.explainMistrust(leaf.get(), candidates, moment));
    }

    private static Set<ParsedCertificate> parseEveryReadable(List<byte[]> rest) {
        Set<ParsedCertificate> readable = new LinkedHashSet<>();
        rest.forEach(encoded -> ParsedCertificate.read(encoded).ifPresent(readable::add));
        return readable;
    }

    private static Optional<CertificateMistrust> checkDates(ParsedCertificate certificate, Instant moment) {
        if (certificate.notAfter().isBefore(moment)) {
            return Optional.of(CertificateMistrust.EXPIRED);
        }
        if (certificate.notBefore().isAfter(moment)) {
            return Optional.of(CertificateMistrust.NOT_YET_VALID);
        }
        return Optional.empty();
    }

    private boolean isTrustAnchor(ParsedCertificate leaf) {
        return anchors.stream().anyMatch(anchor -> anchor.isSameAs(leaf));
    }

    private final class PathSearch {

        private final Map<List<ParsedCertificate>, Boolean> signaturesChecked = new HashMap<>();

        Optional<List<ParsedCertificate>> buildPathAt(Instant moment, ParsedCertificate leaf,
                                                      Set<ParsedCertificate> candidates) {
            if (!leaf.isValidAt(moment) || !leaf.usage().isUnderstood() || hasShortKey(leaf)) {
                return Optional.empty();
            }
            List<ParsedCertificate> path = new ArrayList<>();
            path.add(leaf);
            return extendPath(moment, path, candidates) ? Optional.of(List.copyOf(path)) : Optional.empty();
        }

        private boolean extendPath(Instant moment, List<ParsedCertificate> path, Set<ParsedCertificate> candidates) {
            ParsedCertificate last = Lists.last(path);
            for (ParsedCertificate anchor : anchors) {
                if (anchor.isIssuerNamedBy(last) && hasSigned(anchor, last)) {
                    return true;
                }
            }
            int authoritiesSoFar = path.size() - 1;
            if (authoritiesSoFar == MOST_AUTHORITIES_BETWEEN_LEAF_AND_ROOT) {
                return false;
            }
            for (ParsedCertificate candidate : candidates) {
                if (canExtendPath(moment, path, candidate, authoritiesSoFar)) {
                    path.add(candidate);
                    if (extendPath(moment, path, candidates)) {
                        return true;
                    }
                    path.remove(path.size() - 1);
                }
            }
            return false;
        }

        private boolean canExtendPath(Instant moment, List<ParsedCertificate> path, ParsedCertificate candidate,
                                      int authoritiesBelow) {
            ParsedCertificate last = Lists.last(path);
            return candidate.isAuthority()
                    && candidate.usage().maySignCertificates()
                    && candidate.usage().isUnderstood()
                    && candidate.isIssuerNamedBy(last)
                    && path.stream().noneMatch(already -> already.isSameAs(candidate))
                    && candidate.isValidAt(moment)
                    && (candidate.mostAuthoritiesBelow() == ParsedCertificate.NO_LIMIT
                            || authoritiesBelow <= candidate.mostAuthoritiesBelow())
                    && !hasShortKey(candidate)
                    && hasSigned(candidate, last);
        }

        private boolean hasSigned(ParsedCertificate issuer, ParsedCertificate certificate) {
            return signaturesChecked.computeIfAbsent(List.of(issuer, certificate),
                    pair -> isSignedBy(certificate, issuer));
        }

        boolean hasBrokenIssuerSignature(ParsedCertificate leaf, Set<ParsedCertificate> candidates) {
            List<ParsedCertificate> namedIssuers = candidates.stream()
                    .filter(candidate -> candidate.isIssuerNamedBy(leaf)).collect(Lists.snapshot());
            return !namedIssuers.isEmpty() && namedIssuers.stream().noneMatch(issuer -> hasSigned(issuer, leaf));
        }

        CertificateMistrust explainMistrust(ParsedCertificate leaf, Set<ParsedCertificate> candidates,
                                            Instant moment) {
            for (Instant inside : findOverlapMidpoints(leaf, candidates)) {
                Optional<List<ParsedCertificate>> path = buildPathAt(inside, leaf, candidates);
                if (path.isPresent()) {
                    return path.get().stream()
                            .map(certificate -> checkDates(certificate, moment))
                            .flatMap(Optional::stream)
                            .findFirst()
                            .orElse(CertificateMistrust.UNKNOWN_AUTHORITY);
                }
            }
            return CertificateMistrust.UNKNOWN_AUTHORITY;
        }
    }

    private static boolean hasShortKey(ParsedCertificate certificate) {
        if (!certificate.key().algorithm().equals(RSA_KEY)) {
            return false;
        }
        try {
            byte[] modulus = DerElement.readWhole(certificate.key().keyOctets()).expect(DerElement.SEQUENCE)
                    .child(0).expect(DerElement.INTEGER).contents();
            return new BigInteger(1, modulus).bitLength() < FEWEST_RSA_BITS;
        } catch (RuntimeException unreadableKey) {
            return true;
        }
    }

    private static List<Instant> findOverlapMidpoints(ParsedCertificate leaf,
                                                      Set<ParsedCertificate> candidates) {
        Set<Instant> moments = new LinkedHashSet<>();
        moments.add(midpoint(leaf.notBefore(), leaf.notAfter()));
        for (ParsedCertificate candidate : candidates) {
            Instant from = later(leaf.notBefore(), candidate.notBefore());
            Instant until = earlier(leaf.notAfter(), candidate.notAfter());
            if (!from.isAfter(until)) {
                moments.add(midpoint(from, until));
            }
        }
        return List.copyOf(moments);
    }

    private static Instant midpoint(Instant from, Instant until) {
        return from.plusMillis((until.toEpochMilli() - from.toEpochMilli()) / 2);
    }

    private static Instant later(Instant one, Instant other) {
        return one.isAfter(other) ? one : other;
    }

    private static Instant earlier(Instant one, Instant other) {
        return one.isBefore(other) ? one : other;
    }

    private boolean isSignedBy(ParsedCertificate certificate, ParsedCertificate issuer) {
        try {
            String algorithm = certificate.signatureAlgorithm();
            ParsedCertificate.PublicKeyInfo key = issuer.key();
            if (RSA_SIGNATURE_HASHES.containsKey(algorithm)) {
                return key.algorithm().equals(RSA_KEY)
                        && verifiesWithRsa(certificate, key, RSA_SIGNATURE_HASHES.get(algorithm), false);
            }
            if (algorithm.equals(RSA_PSS)) {
                return key.algorithm().equals(RSA_KEY)
                        && verifiesWithRsa(certificate, key, readPssHash(certificate.signatureParameters()), true);
            }
            if (ECDSA_SIGNATURE_HASHES.containsKey(algorithm)) {
                return verifiesWithEllipticCurve(certificate, key, ECDSA_SIGNATURE_HASHES.get(algorithm));
            }
            return false;
        } catch (RuntimeException unreadableKeyOrSignature) {
            return false;
        }
    }

    private boolean verifiesWithRsa(ParsedCertificate certificate, ParsedCertificate.PublicKeyInfo key,
                                    String hashName, boolean probabilistic) {
        List<DerElement> numbers = DerElement.readWhole(key.keyOctets()).expect(DerElement.SEQUENCE).children();
        Optional<RsaKey> rsa = RsaKey.makePublicKeyFrom(
                numbers.get(0).expect(DerElement.INTEGER).contents(),
                numbers.get(1).expect(DerElement.INTEGER).contents());
        Optional<RsaHash> hash = RsaHash.named(hashName, encodings);
        if (rsa.isEmpty() || hash.isEmpty()) {
            return false;
        }
        return probabilistic
                ? rsa.get().verifiesProbabilistically(certificate.signedPart(), certificate.signature(), hash.get())
                : rsa.get().verifies(certificate.signedPart(), certificate.signature(), hash.get());
    }

    private static String readPssHash(DerElement parameters) {
        if (parameters == null || parameters.tag() != DerElement.SEQUENCE) {
            return "sha1";
        }
        for (DerElement part : parameters.children()) {
            if (part.isContextTag(0)) {
                String identifier = part.child(0).child(0).objectIdentifier();
                return Optional.ofNullable(HASH_IDENTIFIERS.get(identifier))
                        .orElseThrow(() -> new DerElement.NotDer("an unknown hash " + identifier));
            }
        }
        return "sha1";
    }

    private boolean verifiesWithEllipticCurve(ParsedCertificate certificate, ParsedCertificate.PublicKeyInfo key,
                                              String hashName) {
        if (!key.algorithm().equals(ELLIPTIC_CURVE_KEY) || key.curve().isEmpty()) {
            return false;
        }
        String curve = CURVES.get(key.curve().get());
        if (curve == null) {
            return false;
        }
        byte[] hash = encodings.digestOf(certificate.signedPart(), hashName);
        return EllipticCurveKey.verifiesWithPublishedPoint(key.keyOctets(), curve, hash, certificate.signature());
    }
}
