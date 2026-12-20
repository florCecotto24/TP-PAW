package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.persistence.user.EmailVerificationCodeDao;

/**
 * The transactional half of {@link EmailVerificationServiceImpl#verifyEmailAndConsumeCode}. Extracted so the
 * Spring proxy opens its transaction after the one that counts the attempt has committed.
 */
@Component
public class EmailVerificationCodeConsumer {

    private final EmailVerificationCodeDao emailVerificationCodeDao;
    private final UserService userService;
    private final OtpAttemptLimiter otpAttemptLimiter;
    private final OtpCodeDigest otpCodeDigest;
    private final Clock clock;

    @Autowired
    public EmailVerificationCodeConsumer(
            final EmailVerificationCodeDao emailVerificationCodeDao,
            final UserService userService,
            final OtpAttemptLimiter otpAttemptLimiter,
            final OtpCodeDigest otpCodeDigest,
            final Clock clock) {
        this.emailVerificationCodeDao = emailVerificationCodeDao;
        this.userService = userService;
        this.otpAttemptLimiter = otpAttemptLimiter;
        this.otpCodeDigest = otpCodeDigest;
        this.clock = clock;
    }

    /** Uses up {@code code}, clears the attempt window of {@code attemptKey} and marks the email verified. */
    @Transactional
    public void consume(final long userId, final String attemptKey, final String code) {
        final User user = userService.getUserByIdForUpdate(userId)
                .filter(locked -> !locked.isDeleted())
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final Instant now = Instant.now(clock);
        final boolean consumed = emailVerificationCodeDao.findActiveCodes(user.getId(), now).stream()
                .filter(row -> otpCodeDigest.matches(code, row.getSalt(), row.getCode()))
                .anyMatch(row -> emailVerificationCodeDao.deleteIfValid(user.getId(), row.getCode(), now));
        if (!consumed) {
            throw new VerificationCodeInvalidException(MessageKeys.USER_VERIFICATION_CODE_INVALID);
        }
        otpAttemptLimiter.clear(attemptKey);
        userService.markEmailVerified(user.getId());
    }
}
