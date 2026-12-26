package dev.jebol.adapter.web;

import dev.jebol.domain.host.ImagePort;

import java.util.Optional;

public interface BrowserPictures {

    Optional<ImagePort.Pixels> decode(byte[] encoded);

    Optional<byte[]> encode(ImagePort.Pixels image, String mediaType);
}
