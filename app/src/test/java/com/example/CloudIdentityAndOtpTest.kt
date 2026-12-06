package com.example

import com.example.data.remote.IdentityNormalizer
import com.example.data.remote.OtpCrypto
import com.example.data.remote.TrialPolicy
import com.example.data.remote.UserProfile
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class CloudIdentityAndOtpTest {

  @Test
  fun phoneNormalizationNormalizesSpanishAndInternationalFormatsToSameKey() {
    val localMobile = IdentityNormalizer.normalizePhone("600 11 22 33")
    val plusMobile = IdentityNormalizer.normalizePhone("+34 600-112-233")
    val doubleZero = IdentityNormalizer.normalizePhone("0034600112233")

    assertNotNull(localMobile)
    assertEquals("+34600112233", localMobile!!.first)
    assertEquals("34600112233", localMobile.second)
    assertEquals(localMobile, plusMobile)
    assertEquals(localMobile, doubleZero)
  }

  @Test
  fun phoneNormalizationRejectsTooShortOrTooLongNumbers() {
    assertNull(IdentityNormalizer.normalizePhone("12345"))
    assertNull(IdentityNormalizer.normalizePhone("abc"))
    assertNull(IdentityNormalizer.normalizePhone("+12345678901234567"))
  }

  @Test
  fun usernameKeyDetectsCaseAccentAndSpacingDuplicates() {
    val k1 = IdentityNormalizer.toUsernameKey("María López")
    val k2 = IdentityNormalizer.toUsernameKey("maria.lopez")
    val k3 = IdentityNormalizer.toUsernameKey("  MARIA   LOPEZ ")

    assertEquals("maria.lopez", k1)
    assertEquals(k1, k2)
    assertEquals(k1, k3)
  }

  @Test
  fun otpCryptoGeneratesSixDigitsAndUidScopedSha256() {
    val code = OtpCrypto.generateSixDigitCode()
    assertEquals(6, code.length)
    assertTrue(code.all { it.isDigit() })

    val hashUser1 = OtpCrypto.hashOtp("123456", "uid-1")
    val hashUser1Again = OtpCrypto.hashOtp(" 123456 ", "uid-1")
    val hashUser2 = OtpCrypto.hashOtp("123456", "uid-2")

    assertEquals(64, hashUser1.length)
    assertEquals(hashUser1, hashUser1Again)
    assertNotEquals(hashUser1, hashUser2)
  }

  @Test
  fun trialPolicyLocksUnverifiedUsersAfter24HoursAndExemptsVerifiedOrAdmin() {
    val startMs = 1_700_000_000_000L
    val createdAt = Timestamp(Date(startMs))
    val unverified = UserProfile(
      userId = "u1",
      verified = false,
      role = "USER",
      createdAt = createdAt,
    )

    val beforeExpiry = startMs + TrialPolicy.TRIAL_DURATION_MS - (90L * 60_000L)
    assertFalse(TrialPolicy.isTrialExpired(unverified, beforeExpiry))
    assertEquals(90L * 60_000L, TrialPolicy.remainingTrialMillis(unverified, beforeExpiry))
    assertEquals("1h 30m", TrialPolicy.formatRemaining(TrialPolicy.remainingTrialMillis(unverified, beforeExpiry)))

    val atExpiry = startMs + TrialPolicy.TRIAL_DURATION_MS
    assertTrue(TrialPolicy.isTrialExpired(unverified, atExpiry))
    assertEquals(0L, TrialPolicy.remainingTrialMillis(unverified, atExpiry))
    assertEquals("0m", TrialPolicy.formatRemaining(0L))

    val afterExpiry = startMs + TrialPolicy.TRIAL_DURATION_MS + 3_600_000L
    val verifiedUser = unverified.copy(verified = true)
    val adminUser = unverified.copy(role = "ADMIN")
    assertFalse(TrialPolicy.isTrialExpired(verifiedUser, afterExpiry))
    assertFalse(TrialPolicy.isTrialExpired(adminUser, afterExpiry))
  }
}
