package ar.edu.itba.paw.services.user;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;
import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.util.format.EmailNormalizer;
import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.persistence.user.EmailVerificationCodeDao;
import ar.edu.itba.paw.policy.VerificationCodePolicy;

import ar.edu.itba.paw.services.email.EmailService;
/** Uses only {@link EmailVerificationCodeDao}; user and mail side effects go through {@link UserService} and {@link EmailService}. */
@Service
public class EmailVerificationServiceImpl implements EmailVerificationService {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmailVerificationServiceImpl.class);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailVerificationCodeDao emailVerificationCodeDao;
    private final EmailService emailService;
    private final UserService userService;
    private final UserLocaleService userLocaleService;
    private final VerificationCodePolicy verificationCodePolicy;
    private final OtpAttemptLimiter otpAttemptLimiter;
    private final OtpCodeDigest otpCodeDigest;
    private final EmailVerificationCodeConsumer emailVerificationCodeConsumer;
    private final Clock clock;

    @Autowired
    public EmailVerificationServiceImpl(
            final EmailVerificationCodeDao emailVerificationCodeDao,
            final EmailService emailService,
            final UserService userService,
            final UserLocaleService userLocaleService,
            final VerificationCodePolicy verificationCodePolicy,
            final OtpAttemptLimiter otpAttemptLimiter,
            final OtpCodeDigest otpCodeDigest,
            final EmailVerificationCodeConsumer emailVerificationCodeConsumer,
            final Clock clock) {
        this.emailVerificationCodeDao = emailVerificationCodeDao;
        this.emailService = emailService;
        this.userService = userService;
        this.userLocaleService = userLocaleService;
        this.verificationCodePolicy = verificationCodePolicy;
        this.otpAttemptLimiter = otpAttemptLimiter;
        this.otpCodeDigest = otpCodeDigest;
        this.emailVerificationCodeConsumer = emailVerificationCodeConsumer;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void issueFreshVerificationCode(final long userId, final String email, final Locale locale) {
        emailVerificationCodeDao.deleteForUser(userId);
        insertAndSend(userId, email, locale);
    }

    @Override
    @Transactional
    public void requestVerificationCode(final String email, final Locale locale) {
        final Optional<User> userOpt = email == null || email.isBlank()
                ? Optional.empty()
                : userService.findByEmail(EmailNormalizer.normalize(email))
                        .flatMap(found -> userService.getUserByIdForUpdate(found.getId()))
                        .filter(locked -> !locked.isDeleted());
        if (userOpt.isEmpty()) {
            LOGGER.atDebug().log("Verification-code request for an unknown or deleted address (no-op)");
            return;
        }
        final User user = userOpt.get();
        final long userId = user.getId();
        if (Boolean.TRUE.equals(user.getEmailValidated().orElse(false))) {
            LOGGER.atDebug().addArgument(userId)
                    .log("Verification-code request for already verified user id={} (no-op)");
            return;
        }
        final Instant now = Instant.now(clock);
        if (emailVerificationCodeDao.hasActiveCode(userId, now)) {
            LOGGER.atDebug().addArgument(userId)
                    .log("Verification-code request for user id={} with an active code (no-op)");
            return;
        }
        // Issuance quota (separate key space from failed-verify lockout), distinct from Basic OTP
        // attempt limiting. Over quota is a silent no-op, like an active code.
        final String issuanceKey = OtpAttemptLimiter.issuanceKey(user.getEmail());
        try {
            otpAttemptLimiter.registerAttempt(issuanceKey);
        } catch (final OtpAttemptsExceededException ex) {
            LOGGER.atDebug().addArgument(userId)
                    .log("Verification-code issuance rate-limited for user id={} (no-op)");
            return;
        }
        emailVerificationCodeDao.deleteForUser(userId);
        try {
            insertAndSend(userId, user.getEmail(), locale);
        } catch (final RuntimeException e) {
            LOGGER.atWarn()
                    .addArgument(userId)
                    .setCause(e)
                    .log("Failed to dispatch verification code for user id={}; responding success anyway");
        }
    }

    private void insertAndSend(final long userId, final String email, final Locale locale) {
        final String code = generateNumericCode();
        final String salt = otpCodeDigest.newSalt();
        final Instant now = Instant.now(clock);
        emailVerificationCodeDao.insert(
                userId,
                salt,
                otpCodeDigest.digest(salt, code),
                now.plus(verificationCodePolicy.getCodeTtl()),
                now);
        final Locale fallback = locale != null ? locale : SupportedLocales.DEFAULT;
        final Locale mailLocale = userLocaleService.resolveMailLocaleOrElse(userId, fallback);
        emailService.sendEmailVerificationCode(EmailVerificationCodeEmailPayload.builder()
                .messageLocale(mailLocale)
                .recipientEmail(email)
                .code(code)
                .build());
    }

    private String generateNumericCode() {
        final int length = verificationCodePolicy.getCodeLength();
        final int upperBound = (int) Math.pow(10, length);
        return String.format("%0" + length + "d", RANDOM.nextInt(upperBound));
    }

    /** Deliberately NOT {@code @Transactional}: the attempt commits before the code is checked. */
    @Override
    public boolean matchesVerificationCode(final String email, final String code) {
        if (email == null || email.isBlank() || code == null || code.isBlank()) {
            return false;
        }
        final String normalized = EmailNormalizer.normalize(email);
        final Optional<User> pending = userService.findByEmail(normalized)
                .filter(user -> !user.isDeleted())
                .filter(user -> !Boolean.TRUE.equals(user.getEmailValidated().orElse(false)));
        if (pending.isEmpty() || !emailVerificationCodeDao.hasActiveCode(pending.get().getId(), Instant.now(clock))) {
            return false;
        }
        otpAttemptLimiter.registerAttempt(normalized);
        final boolean matches = emailVerificationCodeDao.findActiveCodes(pending.get().getId(), Instant.now(clock))
                .stream()
                .anyMatch(row -> otpCodeDigest.matches(code, row.getSalt(), row.getCode()));
        if (matches) {
            otpAttemptLimiter.clear(normalized);
        }
        return matches;
    }

    /**
     * Deliberately NOT {@code @Transactional}: the attempt commits before the code is checked, so it stays
     * counted when the check rolls back.
     */
    @Override
    public long verifyEmailAndConsumeCode(final String email, final String code) {
        final String normalized = EmailNormalizer.normalize(email);
        final long userId = userService.findByEmail(normalized)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND))
                .getId();
        if (!emailVerificationCodeDao.hasActiveCode(userId, Instant.now(clock))) {
            throw new VerificationCodeInvalidException(MessageKeys.USER_VERIFICATION_CODE_INVALID);
        }
        otpAttemptLimiter.registerAttempt(normalized);
        emailVerificationCodeConsumer.consume(userId, normalized, code);
        LOGGER.atInfo().addArgument(userId).log("Email verified for user id={}");
        return userId;
    }

    @Override
    @Transactional
    public void discardCodesOf(final long userId) {
        emailVerificationCodeDao.deleteForUser(userId);
    }
}
