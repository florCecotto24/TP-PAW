package ar.edu.itba.paw.services.support;

import java.util.ArrayList;
import java.util.List;

import org.mockito.Mockito;

import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.services.email.EmailService;

/**
 * State-based fake for {@link EmailService} (AGENTS.md rule TEST-8): keeps the codes it mailed, so a
 * test can tell what the user received from what the DAO stored. Every other mail is discarded.
 */
public abstract class RecordingEmailService implements EmailService {

    private final List<String> mailedVerificationCodes = new ArrayList<>();
    private final List<String> mailedResetCodes = new ArrayList<>();

    public static RecordingEmailService create() {
        return Mockito.mock(RecordingEmailService.class, Mockito.withSettings()
                .useConstructor()
                .defaultAnswer(Mockito.CALLS_REAL_METHODS));
    }

    public List<String> mailedVerificationCodes() {
        return mailedVerificationCodes;
    }

    public List<String> mailedResetCodes() {
        return mailedResetCodes;
    }

    @Override
    public void sendEmailVerificationCode(final EmailVerificationCodeEmailPayload payload) {
        mailedVerificationCodes.add(payload.getCode());
    }

    @Override
    public void sendPasswordResetCode(final PasswordResetCodeEmailPayload payload) {
        mailedResetCodes.add(payload.getCode());
    }
}
