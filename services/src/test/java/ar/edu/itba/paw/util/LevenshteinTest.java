package ar.edu.itba.paw.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class LevenshteinTest {

    @Test
    public void testDistanceBothNullIsZero() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(0, Levenshtein.distance(null, null));
    }

    @Test
    public void testDistanceOneNullIsOtherLength() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(3, Levenshtein.distance(null, "abc"));
        Assertions.assertEquals(3, Levenshtein.distance("abc", null));
    }

    @Test
    public void testDistanceEmptyStrings() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(0, Levenshtein.distance("", ""));
        Assertions.assertEquals(2, Levenshtein.distance("", "ab"));
    }

    @Test
    public void testDistanceEqualStringsIsZero() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(0, Levenshtein.distance("palermo", "palermo"));
    }

    @Test
    public void testDistanceKnownExamples() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(1, Levenshtein.distance("palermo", "palerm0"));
        Assertions.assertEquals(3, Levenshtein.distance("kitten", "sitting"));
    }
}
