package com.example.jestra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.jestra.util.PasswordHasher;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PasswordHasherTest {

    @Test
    public void hash_producesPbkdf2FormatWithUniqueRandomSalts() {
        String raw = "Jestra2026!";
        String hash1 = PasswordHasher.hash(raw);
        String hash2 = PasswordHasher.hash(raw);

        assertNotNull(hash1);
        assertNotNull(hash2);
        assertTrue(hash1.startsWith("pbkdf2$120000$"));
        assertFalse(PasswordHasher.isLegacy(hash1));
        assertNotEquals(hash1, hash2);

        String[] parts = hash1.split("\\$");
        assertEquals(4, parts.length);
        assertEquals("pbkdf2", parts[0]);
        assertEquals("120000", parts[1]);
        assertFalse(parts[2].isEmpty());
        assertFalse(parts[3].isEmpty());
    }

    @Test
    public void verify_matchesCorrectPasswordAndRejectsIncorrectPassword() {
        String raw = "Şifre123!ğüşıöç";
        String stored = PasswordHasher.hash(raw);

        assertTrue(PasswordHasher.verify(raw, stored));
        assertFalse(PasswordHasher.verify("şifre123!ğüşıöç", stored));
        assertFalse(PasswordHasher.verify("YanlisSifre", stored));
        assertFalse(PasswordHasher.verify("", stored));
    }

    @Test
    public void verify_supportsLegacyPlaintextPasswords() {
        String legacyPlain = "eski_duz_metin_sifre";

        assertTrue(PasswordHasher.isLegacy(legacyPlain));
        assertTrue(PasswordHasher.isLegacy(null));
        assertTrue(PasswordHasher.verify(legacyPlain, legacyPlain));
        assertFalse(PasswordHasher.verify("farkli_sifre", legacyPlain));
    }

    @Test
    public void verify_handlesNullAndMalformedStoredHashesSafely() {
        String validHash = PasswordHasher.hash("Test1234");

        assertFalse(PasswordHasher.verify(null, validHash));
        assertFalse(PasswordHasher.verify("Test1234", null));
        assertFalse(PasswordHasher.verify("Test1234", "pbkdf2$120000$eksik_parca"));
        assertFalse(PasswordHasher.verify("Test1234", "pbkdf2$notanumber$AAAA$BBBB"));
        assertFalse(PasswordHasher.verify("Test1234", "pbkdf2$120000$***invalid_b64***$???"));
    }
}