package ar.edu.itba.paw.webapp.support;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import javax.ws.rs.core.CacheControl;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.EntityTag;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;

import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.util.media.CarGalleryMediaContentTypes;

/**
 * Shared conditional-GET support for publicly served binary media ({@code /reviews/{id}/image},
 * {@code /cars/{id}/pictures/{pictureId}} — images and gallery videos alike,
 * {@code /users/{id}/profile-picture}).
 *
 * These URLs are stable but their content is editable (a user can replace their profile
 * picture, an owner can replace a car photo/video), so serving them with no cache policy at all
 * lets browsers/proxies apply heuristic caching that can keep showing stale bytes after an edit —
 * the URL never changes to bust it. Rather than an aggressive {@code max-age} (which has the same
 * staleness problem) this uses a content-hash {@link EntityTag} + {@code Cache-Control: no-cache}
 * (HTTP's confusingly-named "cache but always revalidate" directive): the client can keep a local
 * copy but must send {@code If-None-Match} first, so an edit is reflected on the very next request
 * while the byte-identical common case is a cheap 304 instead of a full re-download.
 */
public final class CacheableBinaryResponses {

    private CacheableBinaryResponses() {
    }

    /**
     * Builds a 200 for a SENSITIVE binary (KYC documents, payment/refund receipts, chat attachments):
     * {@code Cache-Control: private, no-store} so no shared or local cache retains it, {@code nosniff}
     * so the browser cannot MIME-sniff it into an executable type, and {@code Content-Disposition:
     * attachment} so it downloads rather than rendering inline (defuses any stored-XSS via a crafted
     * upload). No ETag/conditional caching: these must never be cached.
     */
    public static Response sensitive(final BinaryContent content, final String downloadFileName) {
        final CacheControl noStore = new CacheControl();
        noStore.setPrivate(true);
        noStore.setNoStore(true);
        noStore.setNoCache(true);
        final String safeName = sanitizeFileName(downloadFileName);
        return Response.ok(content.getBytes())
                .type(mediaTypeWithoutCharset(content.getContentType()))
                .cacheControl(noStore)
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "attachment; filename=\"" + safeName + "\"")
                .build();
    }

    private static String sanitizeFileName(final String name) {
        if (name == null || name.isBlank()) {
            return "download";
        }
        // Strip anything that could break out of the quoted filename or inject header/path characters.
        final String cleaned = name.replaceAll("[\\r\\n\"\\\\/]", "_").trim();
        return cleaned.isEmpty() ? "download" : cleaned;
    }

    /**
     * Builds a conditional 200 (or 304 if {@code request}'s {@code If-None-Match} still matches). Only raster
     * images and the allowed videos are served inline with their stored type; anything else goes out as
     * {@code application/octet-stream} and {@code attachment}, so a stored file can never run as a page of the app.
     */
    public static Response of(final Request request, final BinaryContent content) {
        final EntityTag etag = new EntityTag(sha256Hex(content.getBytes()));
        final Response.ResponseBuilder notModified = request.evaluatePreconditions(etag);
        if (notModified != null) {
            return notModified
                    .cacheControl(noCacheMustRevalidate())
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }
        final String contentType = mediaTypeWithoutCharset(content.getContentType());
        final Response.ResponseBuilder ok = Response.ok(content.getBytes())
                .tag(etag)
                .cacheControl(noCacheMustRevalidate())
                .header("X-Content-Type-Options", "nosniff");
        if (CarGalleryMediaContentTypes.isServableInline(contentType)) {
            return ok.type(contentType).build();
        }
        return ok.type(MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Disposition", "attachment; filename=\"download\"")
                .build();
    }

    /**
     * Binary {@code Content-Type} must not carry a {@code charset} parameter: browsers with
     * {@code nosniff} treat {@code image/png;charset=UTF-8} as non-image and {@code <img>} fails.
     */
    private static String mediaTypeWithoutCharset(final String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        final int semi = contentType.indexOf(';');
        return semi < 0 ? contentType.trim() : contentType.substring(0, semi).trim();
    }

    private static CacheControl noCacheMustRevalidate() {
        final CacheControl cacheControl = new CacheControl();
        cacheControl.setNoCache(true);
        cacheControl.setMustRevalidate(true);
        return cacheControl;
    }

    private static String sha256Hex(final byte[] bytes) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
