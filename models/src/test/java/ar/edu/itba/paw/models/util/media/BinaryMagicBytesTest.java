package ar.edu.itba.paw.models.util.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;

class BinaryMagicBytesTest {

    @Test
    void testSniffMimeRecognizesPdfJpegPng() {
        // 1.Arrange / 2.Act / 3.Assert
        assertEquals(Optional.of("application/pdf"), BinaryMagicBytes.sniffMime(new byte[] {0x25, 0x50, 0x44, 0x46}));
        assertEquals(Optional.of("image/jpeg"),
                BinaryMagicBytes.sniffMime(new byte[] {(byte) 0xff, (byte) 0xd8, 0x00}));
        assertEquals(Optional.of("image/png"),
                BinaryMagicBytes.sniffMime(new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a}));
    }

    @Test
    void testSniffMimeRejectsUnknownAndSvgMarkup() {
        // 1.Arrange / 2.Act / 3.Assert
        assertTrue(BinaryMagicBytes.sniffMime(null).isEmpty());
        assertTrue(BinaryMagicBytes.sniffMime(new byte[] {0x3c, 0x73, 0x76, 0x67}).isEmpty()); // "<svg"
        assertTrue(BinaryMagicBytes.sniffMime(new byte[] {0x00}).isEmpty());
    }

    @Test
    void testSniffVideoMimeRecognizesMp4QuickTimeAndWebm() {
        // 1.Arrange
        final byte[] mp4 = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'};
        final byte[] quickTime = {0, 0, 0, 0x14, 'f', 't', 'y', 'p', 'q', 't', ' ', ' '};
        final byte[] webm = {0x1a, 0x45, (byte) 0xdf, (byte) 0xa3, 0x01};

        // 2.Act / 3.Assert
        assertEquals(Optional.of("video/mp4"), BinaryMagicBytes.sniffVideoMime(mp4));
        assertEquals(Optional.of("video/quicktime"), BinaryMagicBytes.sniffVideoMime(quickTime));
        assertEquals(Optional.of("video/webm"), BinaryMagicBytes.sniffVideoMime(webm));
    }

    @Test
    void testSniffVideoMimeRejectsMarkup() {
        // 2.Act / 3.Assert
        assertTrue(BinaryMagicBytes.sniffVideoMime("<html><body></body></html>".getBytes()).isEmpty());
    }

    @Test
    void testMatchesDeclaredRequiresAllowlistAndMagicAgreement() {
        // 1.Arrange
        final byte[] jpeg = new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0x00};
        final byte[] pdf = new byte[] {0x25, 0x50, 0x44, 0x46, 0x2d};

        // 2.Act / 3.Assert
        assertTrue(BinaryMagicBytes.matchesDeclared("image/jpeg", jpeg));
        assertTrue(BinaryMagicBytes.matchesDeclared("application/pdf; charset=binary", pdf));
        assertFalse(BinaryMagicBytes.matchesDeclared("image/png", jpeg));
        assertFalse(BinaryMagicBytes.matchesDeclared("image/svg+xml", jpeg));
        assertFalse(BinaryMagicBytes.matchesDeclared("image/jpeg", pdf));
    }
}
