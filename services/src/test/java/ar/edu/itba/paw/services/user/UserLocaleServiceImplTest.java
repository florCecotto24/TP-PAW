package ar.edu.itba.paw.services.user;

import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.util.rules.SupportedLocales;

@ExtendWith(MockitoExtension.class)
class UserLocaleServiceImplTest {

    private static final long USER_ID = 7L;

    @Mock
    private UserService userService;

    @InjectMocks
    private UserLocaleServiceImpl service;

    @Test
    void testTheMailLocaleIsTheStoredOneWithoutItsRegion() {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID))
                .thenReturn(Optional.of(userWithLocale(Locale.forLanguageTag("en-US"))));

        // 2.Act
        final Locale locale = service.resolveMailLocaleOrElse(USER_ID, SupportedLocales.SPANISH);

        // 3.Assert
        Assertions.assertEquals(SupportedLocales.ENGLISH, locale);
    }

    @Test
    void testTheMailLocaleOfAUserWithoutOneIsTheFallback() {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(userWithLocale(null)));

        // 2.Act
        final Locale locale = service.resolveMailLocaleOrElse(USER_ID, SupportedLocales.ENGLISH);

        // 3.Assert
        Assertions.assertEquals(SupportedLocales.ENGLISH, locale);
    }

    @Test
    void testTheMailLocaleWithoutAFallbackIsTheDefaultOne() {
        // 1.Arrange
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.empty());

        // 2.Act
        final Locale locale = service.resolveMailLocaleOrElse(USER_ID, null);

        // 3.Assert
        Assertions.assertEquals(SupportedLocales.DEFAULT, locale);
    }

    @Test
    void testALocaleThatIsNotSupportedReadsAsTheDefaultOne() {
        // 1.Arrange
        final User user = userWithLocale(Locale.FRENCH);

        // 2.Act
        final Locale locale = service.resolveMailLocaleFor(user);

        // 3.Assert
        Assertions.assertEquals(SupportedLocales.DEFAULT, locale);
    }

    private static User userWithLocale(final Locale locale) {
        return User.builder().id(USER_ID).email("ada@test.com").forename("Ada").surname("Lovelace")
                .latestLocale(locale).build();
    }
}
