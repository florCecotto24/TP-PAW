package ar.edu.itba.paw.policy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.util.UploadBinaryMegabyte;

/** Reads {@code app.upload.max-chat-attachment-megabytes}. */
@Component
public final class ChatAttachmentUploadPolicyImpl extends AbstractFileSizePolicy implements ChatAttachmentUploadPolicy {

    private static final long DEFAULT_MEGABYTES = 25L;

    @Autowired
    public ChatAttachmentUploadPolicyImpl(final Environment environment) {
        super(environment, UploadBinaryMegabyte.PROPERTY_MAX_CHAT_ATTACHMENT_MB, DEFAULT_MEGABYTES);
    }
}
