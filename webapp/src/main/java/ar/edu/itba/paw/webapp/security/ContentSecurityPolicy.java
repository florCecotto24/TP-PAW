package ar.edu.itba.paw.webapp.security;

/**
 * The one Content-Security-Policy of the app, sent by the security chain on {@code /api} and by
 * {@code SpaFallbackFilter} on the SPA shell, which the chain does not reach.
 *
 * Scripts stay {@code 'self'} (the Vite bundle is same-origin). {@code 'unsafe-inline'} on styles covers
 * React and Bootstrap inline styles; Google Fonts stay allowed until the fonts are self-hosted. Images and
 * media also take {@code data:} and {@code blob:} for local upload previews. No plugins, no framing, fixed
 * base URI.
 */
public final class ContentSecurityPolicy {

    public static final String DIRECTIVES = "default-src 'self'; img-src 'self' data: blob:; "
            + "media-src 'self' blob:; "
            + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; "
            + "font-src 'self' https://fonts.gstatic.com; "
            + "object-src 'none'; base-uri 'self'; frame-ancestors 'none'";

    private ContentSecurityPolicy() {
    }
}
