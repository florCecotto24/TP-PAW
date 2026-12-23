package ar.edu.itba.paw.webapp.support;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

import javax.ws.rs.NotAcceptableException;
import javax.ws.rs.core.CacheControl;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.EntityTag;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Variant;

import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.util.media.CarGalleryMediaContentTypes;

/**
 * Cache policy of the binary media the API serves. Both kinds carry a content-hash {@link EntityTag}.
 *
 * <ul>
 *   <li>{@link #versioned}: the URL names one content for good (a gallery item has its own id and a review
 *       image is never replaced; a profile picture URL with its current {@code v}), so the client keeps it
 *       for a year without asking again.</li>
 *   <li>{@link #of}: the URL can serve other bytes later (the profile picture without {@code v}), so the
 *       client keeps a copy but sends {@code If-None-Match} first and gets a 304 while it is the same.</li>
 * </ul>
 */
public final class CacheableBinaryResponses {

    private static final int IMMUTABLE_MAX_AGE_SECONDS = 31536000;

    private CacheableBinaryResponses() {
    }

    /**
     * Builds a 200 for a SENSITIVE binary (KYC documents, payment/refund receipts, chat attachments):
     * {@code Cache-Control: private, no-store} so no shared or local cache retains it, {@code nosniff}
     * so the browser cannot MIME-sniff it into an executable type, and {@code Content-Disposition:
     * attachment} so it downloads rather than rendering inline (defuses any stored-XSS via a crafted
     * upload). No ETag/conditional caching: these must never be cached. 406 when {@code request} does not accept
     * the type of the file.
     */
    public static Response sensitive(
            final Request request, final BinaryContent content, final String downloadFileName) {
        final String contentType = mediaTypeWithoutCharset(content.getContentType());
        requireAcceptable(request, contentType);
        final CacheControl noStore = new CacheControl();
        noStore.setPrivate(true);
        noStore.setNoStore(true);
        noStore.setNoCache(true);
        final String safeName = sanitizeFileName(downloadFileName);
        return Response.ok(content.getBytes())
                .type(contentType)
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
     * Builds a conditional 200 (or 304 if {@code request}'s {@code If-None-Match} still matches, or 412 if its
     * {@code If-Match} does not). Only raster
     * images and the allowed videos are served inline with their stored type; anything else goes out as
     * {@code application/octet-stream} and {@code attachment}, so a stored file can never run as a page of the app. 406
     * when {@code request} does not accept the type the file goes out with.
     */
    public static Response of(final Request request, final BinaryContent content) {
        return conditional(request, content, noCacheMustRevalidate());
    }

    /**
     * {@link #of} for a URL whose content never changes: {@code private}, because some of them are only
     * served to certain viewers, and {@code immutable} for a year.
     * With {@code size}, an image still waiting for its reduced copy is served whole: the same photo, only
     * heavier, so keeping it is harmless.
     */
    public static Response versioned(final Request request, final BinaryContent content) {
        return conditional(request, content, privateImmutable());
    }

    private static Response conditional(
            final Request request, final BinaryContent content, final CacheControl cacheControl) {
        final String storedType = mediaTypeWithoutCharset(content.getContentType());
        final boolean inline = CarGalleryMediaContentTypes.isServableInline(storedType);
        final String contentType = inline ? storedType : MediaType.APPLICATION_OCTET_STREAM;
        requireAcceptable(request, contentType);
        final EntityTag etag = new EntityTag(sha256Hex(content.getBytes()));
        final Optional<Response.ResponseBuilder> notModified = Preconditions.notModified(request, etag);
        if (notModified.isPresent()) {
            return notModified.get()
                    .cacheControl(cacheControl)
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }
        final Response.ResponseBuilder ok = Response.ok(content.getBytes())
                .type(contentType)
                .tag(etag)
                .cacheControl(cacheControl)
                .header("X-Content-Type-Options", "nosniff");
        if (!inline) {
            ok.header("Content-Disposition", "attachment; filename=\"download\"");
        }
        return ok.build();
    }

    /**
     * {@code @Produces} lists every type a file may have; the one this file has is only known here, and serving it
     * to who asked for another one would break the negotiation.
     */
    private static void requireAcceptable(final Request request, final String contentType) {
        if (request.selectVariant(Variant.mediaTypes(MediaType.valueOf(contentType)).build()) == null) {
            throw new NotAcceptableException();
        }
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

    private static CacheControl privateImmutable() {
        final CacheControl cacheControl = new CacheControl();
        cacheControl.setPrivate(true);
        cacheControl.setMaxAge(IMMUTABLE_MAX_AGE_SECONDS);
        cacheControl.getCacheExtension().put("immutable", "");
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
