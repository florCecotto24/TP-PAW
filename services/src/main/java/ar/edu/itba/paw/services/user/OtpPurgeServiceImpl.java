package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Not {@code @Transactional}: each service call is its own transaction. The deletes take no user row lock, and one
 * transaction over the three tables could wait on a writer that holds the user's rows in the other order.
 */
@Service
public class OtpPurgeServiceImpl implements OtpPurgeService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OtpPurgeServiceImpl.class);

    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final OtpAttemptLimiter otpAttemptLimiter;
    private final Clock clock;

    @Autowired
    public OtpPurgeServiceImpl(
            final PasswordResetService passwordResetService,
            final EmailVerificationService emailVerificationService,
            final OtpAttemptLimiter otpAttemptLimiter,
            final Clock clock) {
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.otpAttemptLimiter = otpAttemptLimiter;
        this.clock = clock;
    }

    @Override
    public void purgeExpired() {
        final Instant now = Instant.now(clock);
        final int resetCodes = passwordResetService.purgeExpiredCodes(now);
        final int verificationCodes = emailVerificationService.purgeExpiredCodes(now);
        final int windows = otpAttemptLimiter.purgeExpiredWindows(now);
        LOGGER.atInfo()
                .addArgument(resetCodes)
                .addArgument(verificationCodes)
                .addArgument(windows)
                .log("Purged {} reset codes, {} verification codes and {} attempt windows");
    }
}
