package ar.edu.itba.paw.policy;

import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

@ExtendWith(MockitoExtension.class)
class ReservationTimingPolicyTest {

    @Mock
    private Environment environment;

    @Test
    void testTheAutoFinishGraceComesFromItsProperty() {
        // 1.Arrange
        final StandardEnvironment configured = new StandardEnvironment();
        configured.getPropertySources().addFirst(new MapPropertySource(
                "test", Map.of("app.reservation.auto-finish-days-after-end", "5")));

        // 2.Act
        final ReservationTimingPolicy policy = new ReservationTimingPolicyImpl(configured);

        // 3.Assert
        Assertions.assertEquals(5, policy.getAutoFinishDaysAfterEnd());
    }

    @Test
    void testConstructorAppliesDefaultsWhenAllPropertiesMissing() {
        // 1.Arrange

        // 2.Act
        final ReservationTimingPolicy policy = new ReservationTimingPolicyImpl(environment);

        // 3.Assert
        Assertions.assertEquals(24, policy.getPickupLeadHours());
        Assertions.assertEquals(12, policy.getPaymentProofDeadlineHours());
        Assertions.assertEquals(120, policy.getRefundProofDeadlineHours());
        Assertions.assertEquals(2, policy.getPaymentProofReminderLeadHours());
        Assertions.assertEquals(2, policy.getReturnReminderHoursBeforeCheckout());
        Assertions.assertEquals(30, policy.getMaxBillableDaysPerReservation());
    }

    @Test
    void testConstructorUsesPropertyValuesWhenAboveOne() {
        // 1.Arrange
        Mockito.when(environment.getProperty("app.reservation.pickup-lead-hours", Integer.class)).thenReturn(48);
        Mockito.when(environment.getProperty("app.reservation.payment-proof-deadline-hours", Integer.class))
                .thenReturn(6);
        Mockito.when(environment.getProperty("app.reservation.refund-proof-deadline-hours", Integer.class))
                .thenReturn(48);
        Mockito.when(environment.getProperty("app.reservation.payment-proof-reminder-lead-hours", Integer.class))
                .thenReturn(1);
        Mockito.when(environment.getProperty("app.reservation.return-reminder-hours-before-checkout", Integer.class))
                .thenReturn(4);
        Mockito.when(environment.getProperty("app.reservation.max-billable-days", Integer.class)).thenReturn(60);

        // 2.Act
        final ReservationTimingPolicy policy = new ReservationTimingPolicyImpl(environment);

        // 3.Assert
        Assertions.assertEquals(48, policy.getPickupLeadHours());
        Assertions.assertEquals(6, policy.getPaymentProofDeadlineHours());
        Assertions.assertEquals(48, policy.getRefundProofDeadlineHours());
        Assertions.assertEquals(1, policy.getPaymentProofReminderLeadHours());
        Assertions.assertEquals(4, policy.getReturnReminderHoursBeforeCheckout());
        Assertions.assertEquals(60, policy.getMaxBillableDaysPerReservation());
    }

    @Test
    void testConstructorFallsBackToDefaultsForZeroOrNegativeProperties() {
        // 1.Arrange
        Mockito.when(environment.getProperty("app.reservation.pickup-lead-hours", Integer.class)).thenReturn(0);
        Mockito.when(environment.getProperty("app.reservation.payment-proof-deadline-hours", Integer.class))
                .thenReturn(-2);
        Mockito.when(environment.getProperty("app.reservation.refund-proof-deadline-hours", Integer.class))
                .thenReturn(0);
        Mockito.when(environment.getProperty("app.reservation.payment-proof-reminder-lead-hours", Integer.class))
                .thenReturn(0);
        Mockito.when(environment.getProperty("app.reservation.return-reminder-hours-before-checkout", Integer.class))
                .thenReturn(-1);
        Mockito.when(environment.getProperty("app.reservation.max-billable-days", Integer.class)).thenReturn(0);

        // 2.Act
        final ReservationTimingPolicy policy = new ReservationTimingPolicyImpl(environment);

        // 3.Assert
        Assertions.assertEquals(24, policy.getPickupLeadHours());
        Assertions.assertEquals(12, policy.getPaymentProofDeadlineHours());
        Assertions.assertEquals(120, policy.getRefundProofDeadlineHours());
        Assertions.assertEquals(2, policy.getPaymentProofReminderLeadHours());
        Assertions.assertEquals(2, policy.getReturnReminderHoursBeforeCheckout());
        Assertions.assertEquals(30, policy.getMaxBillableDaysPerReservation());
    }
}
