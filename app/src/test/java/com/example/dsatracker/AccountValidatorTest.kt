package com.example.dsatracker

import com.example.dsatracker.data.security.PasswordHasher
import com.example.dsatracker.domain.validation.AccountValidator
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountValidatorTest {

    // Fixed reference date: 2025-06-15 12:00:00 UTC
    private val fixedNowUtcMillis = 1_749_988_800_000L

    @Test
    fun `normalizeName trims outer and redundant inner whitespace`() {
        assertEquals("Aarav Sharma", AccountValidator.normalizeName("  Aarav   Sharma  "))
        assertEquals("", AccountValidator.normalizeName("    "))
    }

    @Test
    fun `validateName enforces empty min and max bounds`() {
        assertEquals(NameValidationError.EMPTY, AccountValidator.validateName("   "))
        assertEquals(NameValidationError.TOO_SHORT, AccountValidator.validateName(" A "))
        assertEquals(
            NameValidationError.TOO_LONG,
            AccountValidator.validateName("a".repeat(51)),
        )
        assertNull(AccountValidator.validateName("Aarav Sharma"))
        assertNull(AccountValidator.validateName("a".repeat(50)))
    }

    @Test
    fun `validateUsername enforces handle characters and bounds without spaces`() {
        assertEquals(UsernameValidationError.EMPTY, AccountValidator.validateUsername("   "))
        assertEquals(UsernameValidationError.TOO_SHORT, AccountValidator.validateUsername("ab"))
        assertEquals(
            UsernameValidationError.TOO_LONG,
            AccountValidator.validateUsername("u".repeat(31)),
        )
        assertEquals(
            UsernameValidationError.INVALID_CHARACTERS,
            AccountValidator.validateUsername("aarav sharma"),
        )
        assertEquals(
            UsernameValidationError.INVALID_CHARACTERS,
            AccountValidator.validateUsername("aarav@dev"),
        )
        assertNull(AccountValidator.validateUsername("aarav_dev.01"))
        assertNull(AccountValidator.validateUsername("  riya-verma  "))
    }

    @Test
    fun `validateDateOfBirthIso rejects blank malformed impossible and future dates`() {
        assertEquals(
            DobValidationError.EMPTY,
            AccountValidator.validateDateOfBirthIso("", fixedNowUtcMillis),
        )
        assertEquals(
            DobValidationError.INVALID,
            AccountValidator.validateDateOfBirthIso("14-05-2002", fixedNowUtcMillis),
        )
        assertEquals(
            DobValidationError.INVALID,
            AccountValidator.validateDateOfBirthIso("2023-02-30", fixedNowUtcMillis),
        )
        assertEquals(
            DobValidationError.INVALID,
            AccountValidator.validateDateOfBirthIso("1850-01-01", fixedNowUtcMillis),
        )
        assertEquals(
            DobValidationError.IN_FUTURE,
            AccountValidator.validateDateOfBirthIso("2025-06-16", fixedNowUtcMillis),
        )
        assertNull(AccountValidator.validateDateOfBirthIso("2002-05-14", fixedNowUtcMillis))
        assertNull(AccountValidator.validateDateOfBirthIso("2025-06-15", fixedNowUtcMillis))
    }

    @Test
    fun `validatePassword enforces empty length bounds and no edge whitespace`() {
        assertEquals(PasswordValidationError.EMPTY, AccountValidator.validatePassword(""))
        assertEquals(PasswordValidationError.TOO_SHORT, AccountValidator.validatePassword("123"))
        assertEquals(
            PasswordValidationError.TOO_LONG,
            AccountValidator.validatePassword("p".repeat(65)),
        )
        assertEquals(
            PasswordValidationError.HAS_EDGE_WHITESPACE,
            AccountValidator.validatePassword(" 14052002"),
        )
        assertEquals(
            PasswordValidationError.HAS_EDGE_WHITESPACE,
            AccountValidator.validatePassword("14052002 "),
        )
        assertNull(AccountValidator.validatePassword("14052002"))
        assertNull(AccountValidator.validatePassword("my pass 2025"))
        assertNull(AccountValidator.validatePassword("p".repeat(64)))
    }

    @Test
    fun `password hasher derives DDMMYYYY from ISO dob and verifies salted PBKDF2 hashes`() {
        assertEquals("14052002", PasswordHasher.defaultPasswordFromDobIso("2002-05-14"))

        val firstHash = PasswordHasher.hashPassword("14052002")
        val secondHash = PasswordHasher.hashPassword("14052002")

        assertNotEquals(firstHash.saltHex, secondHash.saltHex)
        assertNotEquals(firstHash.hashHex, secondHash.hashHex)
        assertTrue(PasswordHasher.verifyPassword("14052002", firstHash.hashHex, firstHash.saltHex))
        assertTrue(PasswordHasher.verifyPassword("14052002", secondHash.hashHex, secondHash.saltHex))
        assertFalse(PasswordHasher.verifyPassword("15052002", firstHash.hashHex, firstHash.saltHex))
        assertFalse(PasswordHasher.verifyPassword("14052002", "", firstHash.saltHex))
        assertFalse(PasswordHasher.verifyPassword("14052002", firstHash.hashHex, "not-hex!"))
    }
}
