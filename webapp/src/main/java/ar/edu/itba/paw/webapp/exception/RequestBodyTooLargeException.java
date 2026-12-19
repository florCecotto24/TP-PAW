package ar.edu.itba.paw.webapp.exception;

import java.io.IOException;

// An IOException on purpose: MIMEPull deletes its temporary files only when the read fails with one.
public final class RequestBodyTooLargeException extends IOException {

    private static final long serialVersionUID = 1L;
}
