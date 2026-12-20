package ar.edu.itba.paw.webapp.dto.rest;

/** Links of a resource whose only link is itself (neighborhood, price insight, client config). */
public final class SelfLinksDto extends ResourceLinksDto {

    /** The links of a resource with only {@code self}. */
    public static SelfLinksDto ofSelf(final String selfUri) {
        final SelfLinksDto links = new SelfLinksDto();
        links.setSelf(selfUri);
        return links;
    }
}
