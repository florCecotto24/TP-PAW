package ar.edu.itba.paw.exception.user;

import ar.edu.itba.paw.exception.MessageKeys;

/** A document cannot be marked as validated when the user has not uploaded it. */
public final class ProfileDocumentMissingException extends UserException {

    public ProfileDocumentMissingException() {
        super(MessageKeys.USER_PROFILE_DOCUMENT_MISSING);
    }
}
