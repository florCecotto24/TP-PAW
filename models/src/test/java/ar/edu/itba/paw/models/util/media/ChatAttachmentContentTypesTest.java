package ar.edu.itba.paw.models.util.media;

import java.util.HexFormat;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChatAttachmentContentTypesTest {

    @ParameterizedTest
    @CsvSource({"application/pdf, receipt.pdf, true", "application/octet-stream, receipt.pdf, true",
            "text/html, receipt.pdf, false", "application/javascript, notes.txt, false",
            "application/octet-stream, page.html, false", "application/octet-stream, photo.webp, true",
            "application/octet-stream, photo.bmp, false", "application/msword, a.exe, false",
            "text/plain, invoice.html, false", "text/plain, a.exe., false", "application/pdf, receipt, true",
            "application/vnd.ms-excel, prices.csv, true", "text/plain, server.log, true",
            "image/jpeg, photo.JFIF, true", "image/jpeg, photo.jpe, true",
            "image/jpeg, photo.pjpeg, true", "image/jpeg, photo.pjp, true",
            "video/mp4, clip.m4v, true", "application/octet-stream, photo.jfif, false"})
    void testIsAllowed(final String contentType, final String fileName, final boolean expected) {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(expected, ChatAttachmentContentTypes.isAllowed(contentType, fileName));
    }

    @ParameterizedTest
    @CsvSource({"image/jpeg, ffd8ffe0", "image/png, 89504e470d0a1a0a", "image/gif, 474946383961",
            "image/webp, 524946460000000057454250", "image/bmp, 424d4600000000000000", "image/svg+xml, 3c737667"})
    void testAnImageTypeIsAllowedOnlyIfItsBytesAreRecognized(final String contentType, final String hex) {
        // 1.Arrange
        final byte[] data = HexFormat.of().parseHex(hex);

        // 2.Act
        final boolean allowed = ChatAttachmentContentTypes.isAllowed(contentType, "photo");

        // 3.Assert
        Assertions.assertEquals(BinaryMagicBytes.matchesDeclared(contentType, data), allowed);
    }
}
