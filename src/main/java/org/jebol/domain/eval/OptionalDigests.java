package org.jebol.domain.eval;

import java.util.List;

/** The checksum methods an optional part adds to CHECKSUM, its port and `system/catalog/checksums`. */
public interface OptionalDigests {

    List<CarriedDigest> digests();
}
