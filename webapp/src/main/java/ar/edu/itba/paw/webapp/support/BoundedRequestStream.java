package ar.edu.itba.paw.webapp.support;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import ar.edu.itba.paw.webapp.exception.RequestBodyTooLargeException;

public final class BoundedRequestStream extends FilterInputStream {

    private final long maxBytes;
    private long readBytes;

    public BoundedRequestStream(final InputStream in, final long maxBytes) {
        super(in);
        this.maxBytes = maxBytes;
    }

    @Override
    public int read() throws IOException {
        final int value = in.read();
        if (value >= 0) {
            count(1);
        }
        return value;
    }

    @Override
    public int read(final byte[] buffer, final int offset, final int length) throws IOException {
        final int count = in.read(buffer, offset, length);
        if (count > 0) {
            count(count);
        }
        return count;
    }

    @Override
    public long skip(final long length) throws IOException {
        final long count = in.skip(length);
        count(count);
        return count;
    }

    @Override
    public boolean markSupported() {
        return false;
    }

    private void count(final long bytes) throws RequestBodyTooLargeException {
        readBytes += bytes;
        if (readBytes > maxBytes) {
            throw new RequestBodyTooLargeException();
        }
    }
}
