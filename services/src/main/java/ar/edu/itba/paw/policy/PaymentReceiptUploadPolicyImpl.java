package ar.edu.itba.paw.policy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.util.UploadBinaryMegabyte;

/** Reads {@code app.upload.max-payment-receipt-megabytes}. */
@Component
public final class PaymentReceiptUploadPolicyImpl extends AbstractFileSizePolicy implements PaymentReceiptUploadPolicy {

    private static final long DEFAULT_MEGABYTES = 5L;

    @Autowired
    public PaymentReceiptUploadPolicyImpl(final Environment environment) {
        super(environment, UploadBinaryMegabyte.PROPERTY_MAX_PAYMENT_RECEIPT_MB, DEFAULT_MEGABYTES);
    }
}
