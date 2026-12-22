package ar.edu.itba.paw.policy;

import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.util.UploadBinaryMegabyte;

class PaymentReceiptUploadPolicyTest {

    @Test
    void testConstructorUsesDefaultWhenPropertyMissing() {
        // 1.Arrange / 2.Act
        final PaymentReceiptUploadPolicy policy = new PaymentReceiptUploadPolicyImpl(environmentWith(Map.of()));

        // 3.Assert
        Assertions.assertEquals(5 * UploadBinaryMegabyte.DEFAULT_BYTES_PER_BINARY_MB, policy.getMaxBytes());
        Assertions.assertEquals(5, policy.getMaxMegabytesRoundedUp());
    }

    @Test
    void testConstructorUsesConfiguredMegabytes() {
        // 1.Arrange
        final Environment environment =
                environmentWith(Map.of(UploadBinaryMegabyte.PROPERTY_MAX_PAYMENT_RECEIPT_MB, "10"));

        // 2.Act
        final PaymentReceiptUploadPolicy policy = new PaymentReceiptUploadPolicyImpl(environment);

        // 3.Assert
        Assertions.assertEquals(10 * UploadBinaryMegabyte.DEFAULT_BYTES_PER_BINARY_MB, policy.getMaxBytes());
        Assertions.assertEquals(10, policy.getMaxMegabytesRoundedUp());
    }

    @Test
    void testConstructorThrowsWhenResolvedSizeOverflowsInteger() {
        // 1.Arrange
        final Environment environment =
                environmentWith(Map.of(UploadBinaryMegabyte.PROPERTY_MAX_PAYMENT_RECEIPT_MB, "5000"));

        // 2.Act / 3.Assert
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new PaymentReceiptUploadPolicyImpl(environment));
    }

    /** Only the given properties: no system property or environment variable leaks in. */
    private static Environment environmentWith(final Map<String, Object> properties) {
        final StandardEnvironment environment = new StandardEnvironment();
        final MutablePropertySources sources = environment.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.addFirst(new MapPropertySource("test", properties));
        return environment;
    }
}
