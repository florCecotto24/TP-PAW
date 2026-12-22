package ar.edu.itba.paw.webapp.support;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;
import ar.edu.itba.paw.webapp.form.common.OctetStreamBodyForm;

/** Reads binary bodies and multipart parts into memory, never past the {@link UploadLimit} of the endpoint. */
@Component
public final class BinaryPayloadSupport {

    private final FormValidationSupport formValidationSupport;

    @Autowired
    public BinaryPayloadSupport(final FormValidationSupport formValidationSupport) {
        this.formValidationSupport = formValidationSupport;
    }

    /** Like {@link #readBounded}, and an empty payload is a validation error. */
    public byte[] readValidatedBody(final InputStream body, final UploadLimit limit) throws IOException {
        final byte[] bytes = readBounded(body, limit);
        formValidationSupport.validate(OctetStreamBodyForm.of(bytes));
        return bytes;
    }

    /**
     * Reads the whole stream ({@code null} reads as empty).
     *
     * @throws PayloadTooLargeException as soon as the stream goes past the limit
     */
    public byte[] readBounded(final InputStream body, final UploadLimit limit) throws IOException {
        if (body == null) {
            return new byte[0];
        }
        final byte[] bytes = body.readNBytes(limit.maxBytes());
        if (bytes.length == limit.maxBytes() && body.read() >= 0) {
            throw new PayloadTooLargeException(limit.tooLargeMessageCode(), limit.maxMegabytes());
        }
        return bytes;
    }
}
