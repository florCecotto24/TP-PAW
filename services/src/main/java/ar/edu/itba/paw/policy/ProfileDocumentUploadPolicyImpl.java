package ar.edu.itba.paw.policy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.util.UploadBinaryMegabyte;

/** Reads {@code app.upload.max-profile-document-megabytes}. */
@Component
public final class ProfileDocumentUploadPolicyImpl extends AbstractFileSizePolicy implements ProfileDocumentUploadPolicy {

    private static final long DEFAULT_MEGABYTES = 5L;

    @Autowired
    public ProfileDocumentUploadPolicyImpl(final Environment environment) {
        super(environment, UploadBinaryMegabyte.PROPERTY_MAX_PROFILE_DOCUMENT_MB, DEFAULT_MEGABYTES);
    }
}
