package Utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NameNormalizerTest {

    @Test
    void accentsSurroundingSpacesAndCaseAreIgnored() {
        assertEquals("pieges contre", NameNormalizer.normalize("  Pièges Contre "));
        assertEquals("pieges contre", NameNormalizer.normalize("  Pièges Contre "));
    }

    @Test
    void nullGivesAnEmptyName() {
        assertEquals("", NameNormalizer.normalize(null));
    }
}
