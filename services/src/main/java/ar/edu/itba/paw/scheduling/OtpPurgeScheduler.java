package ar.edu.itba.paw.scheduling;

import ar.edu.itba.paw.services.user.OtpPurgeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes expired OTP codes and attempt windows (cron from {@code app.scheduler.otp-purge.cron}).
 */
@Component
public final class OtpPurgeScheduler {

    private final OtpPurgeService otpPurgeService;

    @Autowired
    public OtpPurgeScheduler(final OtpPurgeService otpPurgeService) {
        this.otpPurgeService = otpPurgeService;
    }

    @Scheduled(
            cron = "${app.scheduler.otp-purge.cron:0 30 3 * * ?}",
            zone = "${app.scheduler.otp-purge.zone:${app.scheduler.default-zone}}")
    public void purgeExpired() {
        otpPurgeService.purgeExpired();
    }
}
