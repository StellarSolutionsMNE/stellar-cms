package me.stellarsolutions.cms;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class SecurityConfigTest {
    @Test
    void canonicalEmail() {
        assertEquals("v@example.me", SecurityConfig.normalize(" V@Example.ME "));
    }

    @Test
    void encodingIsSaltedAndChecksTheWholePassword() {
        var encoder = new SecurityConfig().passwords();
        String value = "Šifra iz primjera ".repeat(5);
        String encoded = encoder.encode(value);
        assertNotEquals(encoded, encoder.encode(value));
        assertTrue(encoder.matches(value, encoded));
        assertFalse(encoder.matches(value + "x", encoded));
    }
}
