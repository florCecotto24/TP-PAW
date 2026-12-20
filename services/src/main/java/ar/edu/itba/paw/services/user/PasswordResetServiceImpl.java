package ar.edu.itba.paw.services.user;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.exception.user.RegistrationPasswordException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.util.format.EmailNormalizer;
import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.models.domain.user.PasswordResetCode;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.policy.UserValidationPolicy;
import ar.edu.itba.paw.policy.VerificationCodePolicy;
import ar.edu.itba.paw.persistence.user.PasswordResetCodeDao;

import ar.edu.itba.paw.services.email.EmailService;
/** Uses only {@link PasswordResetCodeDao}; user lookup and password hash updates go through {@link UserService}. */
@Service
public class PasswordResetServiceImpl implements PasswordResetService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PasswordResetServiceImpl.class);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final PasswordResetCodeDao passwordResetCodeDao;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final UserValidationPolicy validationPolicy;
    private final VerificationCodePolicy verificationCodePolicy;
    private final UserService userService;
    private final UserLocaleService userLocaleService;
    private final OtpAttemptLimiter otpAttemptLimiter;
    private final OtpCodeDigest otpCodeDigest;
    private final Clock clock;

    @Autowired
    public PasswordResetServiceImpl(
            final PasswordResetCodeDao passwordResetCodeDao,
            final EmailService emailService,
            final PasswordEncoder passwordEncoder,
            final UserValidationPolicy validationPolicy,
            final VerificationCodePolicy verificationCodePolicy,
            final UserService userService,
            final UserLocaleService userLocaleService,
            final OtpAttemptLimiter otpAttemptLimiter,
            final OtpCodeDigest otpCodeDigest,
            final Clock clock) {
        this.passwordResetCodeDao = passwordResetCodeDao;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
        this.validationPolicy = validationPolicy;
        this.verificationCodePolicy = verificationCodePolicy;
        this.userService = userService;
        this.userLocaleService = userLocaleService;
        this.otpAttemptLimiter = otpAttemptLimiter;
        this.otpCodeDigest = otpCodeDigest;
        this.clock = clock;
    }

    @Override
    @Transactional
    public boolean initiatePasswordReset(final String email, final Locale locale) {
        final Optional<User> userOpt = lockLiveVerifiedAccount(email);
        if (userOpt.isEmpty()) {
            LOGGER.atDebug().log("Password reset requested for unknown or unverified address (no-op).");
            return false;
        }
        final Instant now = Instant.now(clock);
        if (hasActiveCode(userOpt.get(), now)) {
            return false;
        }
        issueResetCode(userOpt.get(), locale, now);
        return true;
    }

    @Override
    @Transactional
    public void requestPasswordReset(final String email, final Locale locale) {
        final Optional<User> userOpt = lockLiveVerifiedAccount(email);
        if (userOpt.isEmpty()) {
            LOGGER.atDebug().log("Password reset requested for unknown or unverified address (no-op).");
            return;
        }
        final User user = userOpt.get();
        final Instant now = Instant.now(clock);
        if (hasActiveCode(user, now)) {
            return;
        }
        try {
            otpAttemptLimiter.registerResetRequest(user.getEmail());
        } catch (final OtpAttemptsExceededException ex) {
            LOGGER.atDebug().addArgument(user.getId())
                    .log("Password reset requests of user id={} past the quota (no-op)");
            return;
        }
        issueResetCode(user, locale, now);
    }

    private Optional<User> lockLiveVerifiedAccount(final String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return userService.findByEmail(EmailNormalizer.normalize(email))
                .flatMap(found -> userService.getUserByIdForUpdate(found.getId()))
                .filter(locked -> !locked.isDeleted())
                .filter(PasswordResetServiceImpl::hasVerifiedEmail);
    }

    private static boolean hasVerifiedEmail(final User user) {
        return Boolean.TRUE.equals(user.getEmailValidated().orElse(false));
    }

    private boolean hasActiveCode(final User user, final Instant now) {
        final boolean active = passwordResetCodeDao.hasActiveCode(user.getId(), now);
        if (active) {
            LOGGER.atDebug().addArgument(user.getId())
                    .log("Active password reset code already present for user id={}; skipping re-issue (no-op).");
        }
        return active;
    }

    private void issueResetCode(final User user, final Locale locale, final Instant now) {
        passwordResetCodeDao.deleteForUser(user.getId());
        final String code = generateNumericCode();
        final String salt = otpCodeDigest.newSalt();
        // Persist salt and digest only; plaintext goes exclusively in the mail payload.
        passwordResetCodeDao.insert(
                user.getId(),
                salt,
                otpCodeDigest.digest(salt, code),
                now.plus(verificationCodePolicy.getCodeTtl()),
                now);
        final Locale fallback = locale != null ? locale : SupportedLocales.DEFAULT;
        final Locale mailLocale = userLocaleService.resolveMailLocaleOrElse(user.getId(), fallback);
        emailService.sendPasswordResetCode(PasswordResetCodeEmailPayload.builder()
                .messageLocale(mailLocale)
                .recipientEmail(user.getEmail())
                .code(code)
                .build());
        LOGGER.atInfo().addArgument(user.getId()).log("Password reset code issued for user id={}");
    }

    private String generateNumericCode() {
        final int length = verificationCodePolicy.getCodeLength();
        final int upperBound = (int) Math.pow(10, length);
        return String.format("%0" + length + "d", RANDOM.nextInt(upperBound));
    }

    /**
     * Deliberately NOT {@code @Transactional}: the attempt commits before the code is checked, and a conflict
     * while counting it needs a new transaction.
     */
    @Override
    public boolean matchesResetCode(final String email, final String code) {
        if (email == null || email.isBlank() || code == null || code.isBlank()) {
            return false;
        }
        final String normalized = EmailNormalizer.normalize(email);
        final Optional<User> userOpt = userService.findByEmail(normalized);
        if (userOpt.isEmpty() || !passwordResetCodeDao.hasActiveCode(userOpt.get().getId(), Instant.now(clock))) {
            return false;
        }
        otpAttemptLimiter.registerAttempt(normalized);
        final boolean ok = findMatchingCode(userOpt.get().getId(), code, Instant.now(clock)).isPresent();
        if (ok) {
            otpAttemptLimiter.clear(normalized);
        }
        return ok;
    }

    @Override
    @Transactional
    public void completePasswordReset(
            final String email,
            final String code,
            final String newPassword,
            final String newPasswordConfirm) {
        final String normalized = EmailNormalizer.normalize(email);
        final User found = userService.findByEmail(normalized)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        if (newPassword == null || newPasswordConfirm == null || !newPassword.equals(newPasswordConfirm)) {
            throw new RegistrationPasswordException(MessageKeys.USER_REGISTRATION_PASSWORD_MISMATCH);
        }
        if (newPassword.isBlank() || newPassword.length() < validationPolicy.getRegistrationPasswordMinLength()) {
            throw new RegistrationPasswordException(
                    MessageKeys.USER_REGISTRATION_PASSWORD_TOO_SHORT,
                    validationPolicy.getRegistrationPasswordMinLength());
        }
        if (validationPolicy.isRegistrationPasswordTooLong(newPassword)) {
            throw new RegistrationPasswordException(
                    MessageKeys.USER_REGISTRATION_PASSWORD_TOO_LONG,
                    validationPolicy.getRegistrationPasswordMaxLength());
        }
        final User user = userService.getUserByIdForUpdate(found.getId())
                .filter(locked -> !locked.isDeleted())
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final Instant now = Instant.now(clock);
        final boolean ok = findMatchingCode(user.getId(), code, now)
                .filter(row -> passwordResetCodeDao.deleteIfValid(user.getId(), row.getCode(), now))
                .isPresent();
        if (!ok) {
            throw new PasswordResetCodeInvalidException(MessageKeys.USER_PASSWORD_RESET_CODE_INVALID);
        }
        passwordResetCodeDao.deleteForUser(user.getId());
        otpAttemptLimiter.clear(normalized);
        // Those attempts were against the password that is being replaced.
        otpAttemptLimiter.clear(OtpAttemptLimiter.loginKey(normalized));
        userService.replacePasswordHash(user.getId(), passwordEncoder.encode(newPassword));
        LOGGER.atInfo().addArgument(user.getId()).log("Password reset completed for user id={}");
    }

    private Optional<PasswordResetCode> findMatchingCode(final long userId, final String code, final Instant now) {
        return passwordResetCodeDao.findActiveCode(userId, now)
                .filter(row -> otpCodeDigest.matches(code, row.getSalt(), row.getCode()));
    }

    @Override
    @Transactional
    public void discardCodesOf(final long userId) {
        passwordResetCodeDao.deleteForUser(userId);
    }
}
