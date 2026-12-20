package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import ar.edu.itba.paw.persistence.user.EmailVerificationCodeDao;
import ar.edu.itba.paw.persistence.user.PasswordResetCodeDao;

/**
 * Not {@code @Transactional}: each DAO call is its own transaction. The deletes take no user row lock, and one
 * transaction over the three tables could wait on a writer that holds the user's rows in the other order.
 */
@Service
public class OtpPurgeServiceImpl implements OtpPurgeService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OtpPurgeServiceImpl.class);

    private final PasswordResetCodeDao passwordResetCodeDao;
    private final EmailVerificationCodeDao emailVerificationCodeDao;
    private final OtpAttemptLimiter otpAttemptLimiter;
    private final Clock clock;

    @Autowired
    public OtpPurgeServiceImpl(
            final PasswordResetCodeDao passwordResetCodeDao,
            final EmailVerificationCodeDao emailVerificationCodeDao,
            final OtpAttemptLimiter otpAttemptLimiter,
            final Clock clock) {
        this.passwordResetCodeDao = passwordResetCodeDao;
        this.emailVerificationCodeDao = emailVerificationCodeDao;
        this.otpAttemptLimiter = otpAttemptLimiter;
        this.clock = clock;
    }

    @Override
    public void purgeExpired() {
        final Instant now = Instant.now(clock);
        final int resetCodes = passwordResetCodeDao.deleteExpired(now);
        final int verificationCodes = emailVerificationCodeDao.deleteExpired(now);
        final int windows = otpAttemptLimiter.purgeExpiredWindows(now);
        LOGGER.atInfo()
                .addArgument(resetCodes)
                .addArgument(verificationCodes)
                .addArgument(windows)
                .log("Purged {} reset codes, {} verification codes and {} attempt windows");
    }
}
