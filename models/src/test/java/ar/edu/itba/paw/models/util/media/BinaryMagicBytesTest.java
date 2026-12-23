package ar.edu.itba.paw.models.util.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HexFormat;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BinaryMagicBytesTest {

    @ParameterizedTest
    @CsvSource({
        "25504446,         application/pdf",
        "ffd800,           image/jpeg",
        "89504e470d0a1a0a, image/png"
    })
    void testSniffMimeRecognizesPdfJpegPng(final String hex, final String expected) {
        // 1.Arrange
        final byte[] data = HexFormat.of().parseHex(hex);

        // 2.Act
        final Optional<String> mime = BinaryMagicBytes.sniffMime(data);

        // 3.Assert
        assertEquals(Optional.of(expected), mime);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<svg", "\0"})
    void testSniffMimeRejectsUnknownAndSvgMarkup(final String content) {
        // 1.Arrange
        final byte[] data = content.getBytes();

        // 2.Act
        final Optional<String> mime = BinaryMagicBytes.sniffMime(data);

        // 3.Assert
        assertTrue(mime.isEmpty());
    }

    @Test
    void testSniffMimeFindsNothingWithoutContent() {
        // 1.Arrange / 2.Act
        final Optional<String> mime = BinaryMagicBytes.sniffMime(null);

        // 3.Assert
        assertTrue(mime.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "00000018667479706d703432, video/mp4",
        "000000146674797071742020, video/quicktime",
        "1a45dfa301,               video/webm"
    })
    void testSniffVideoMimeRecognizesMp4QuickTimeAndWebm(final String hex, final String expected) {
        // 1.Arrange
        final byte[] data = HexFormat.of().parseHex(hex);

        // 2.Act
        final Optional<String> mime = BinaryMagicBytes.sniffVideoMime(data);

        // 3.Assert
        assertEquals(Optional.of(expected), mime);
    }

    @Test
    void testSniffVideoMimeRejectsMarkup() {
        // 1.Arrange
        final byte[] markup = "<html><body></body></html>".getBytes();

        // 2.Act
        final Optional<String> mime = BinaryMagicBytes.sniffVideoMime(markup);

        // 3.Assert
        assertTrue(mime.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "image/jpeg,                      ffd8ff00,   true",
        "application/pdf; charset=binary, 255044462d, true",
        "image/png,                       ffd8ff00,   false",
        "image/svg+xml,                   ffd8ff00,   false",
        "image/jpeg,                      255044462d, false"
    })
    void testMatchesDeclaredRequiresAllowlistAndMagicAgreement(
            final String declared, final String hex, final boolean expected) {
        // 1.Arrange
        final byte[] data = HexFormat.of().parseHex(hex);

        // 2.Act
        final boolean matches = BinaryMagicBytes.matchesDeclared(declared, data);

        // 3.Assert
        assertEquals(expected, matches);
    }
}
