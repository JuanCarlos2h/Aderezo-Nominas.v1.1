package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val username: String = "",
  val usernameKey: String = "",
  val phoneNumber: String = "",
  val phoneKey: String = "",
  val googleEmail: String = "",
  val verificationStatus: String = "PENDING_CODE",
  val verified: Boolean = false,
  val verificationCodeHash: String? = null,
  val verificationAttempts: Long = 0L,
  val verificationExpiresAtMs: Long = 0L,
  val role: String = "USER",
  val appVersionCode: Long = 1L,
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AppSettingsConfig(
  @DocumentId val id: String = "",
  val tablesLocked: Boolean = true,
  val lockMessage: String = "Las tablas salariales están bloqueadas por el administrador para evitar modificaciones.",
  val whatsappGroupUrl: String = "",
  val updatedBy: String = "",
  val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AppReleaseConfig(
  @DocumentId val id: String = "",
  val latestVersionCode: Long = 1L,
  val latestVersionName: String = "1.0",
  val releaseNotes: String = "",
  val downloadUrl: String = "",
  val mandatoryUpdate: Boolean = false,
  val updatedBy: String = "",
  val updatedAt: Timestamp? = null,
)

sealed class CloudProfileState {
  data object Loading : CloudProfileState()
  data object Unregistered : CloudProfileState()
  data class Loaded(val profile: UserProfile) : CloudProfileState()
  data class Error(val message: String) : CloudProfileState()
}

class DuplicatePhoneException(message: String) : IllegalStateException(message)
class DuplicateUsernameException(message: String) : IllegalStateException(message)

object IdentityNormalizer {
  private val combiningMarksRegex = "\\p{InCombiningDiacriticalMarks}+".toRegex()
  private val invalidUsernameKeyChars = "[^a-z0-9._-]".toRegex()

  fun cleanUsername(raw: String): String = raw.trim().replace("\\s+".toRegex(), " ")

  fun toUsernameKey(raw: String): String {
    val normalized = Normalizer.normalize(raw.trim().lowercase(), Normalizer.Form.NFD)
    val ascii = combiningMarksRegex.replace(normalized, "")
    val compact = ascii.replace("\\s+".toRegex(), ".")
    return invalidUsernameKeyChars.replace(compact, "")
  }

  /**
   * Returns Pair(e164PhoneNumber, digitsOnlyPhoneKey), or null if invalid length.
   * Defaults 9-digit Spanish mobile/landline numbers (6/7/8/9...) to +34.
   */
  fun normalizePhone(raw: String, defaultCountryDigits: String = "34"): Pair<String, String>? {
    val trimmed = raw.trim()
    val hasExplicitPlus = trimmed.startsWith("+")
    val digitsRaw = trimmed.filter { it.isDigit() }
    if (digitsRaw.isEmpty()) return null

    val digits = when {
      hasExplicitPlus -> digitsRaw
      digitsRaw.startsWith("00") && digitsRaw.length > 4 -> digitsRaw.drop(2)
      digitsRaw.length == 9 && (digitsRaw.startsWith("6") || digitsRaw.startsWith("7") || digitsRaw.startsWith("8") || digitsRaw.startsWith("9")) ->
        "$defaultCountryDigits$digitsRaw"
      else -> digitsRaw
    }

    if (digits.length !in 7..15) return null
    return "+$digits" to digits
  }
}

object OtpCrypto {
  private val random = SecureRandom()

  fun generateSixDigitCode(): String {
    val num = random.nextInt(900_000) + 100_000
    return num.toString()
  }

  fun hashOtp(code: String, userId: String): String {
    val input = "${code.trim()}:$userId"
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }
}

object TrialPolicy {
  const val TRIAL_DURATION_MS: Long = 24L * 60L * 60L * 1000L

  fun isTrialExpired(profile: UserProfile, nowMs: Long = System.currentTimeMillis()): Boolean {
    if (profile.verified || profile.role == "ADMIN") return false
    val startMs = profile.createdAt?.toDate()?.time ?: return false
    return (nowMs - startMs) >= TRIAL_DURATION_MS
  }

  fun remainingTrialMillis(profile: UserProfile, nowMs: Long = System.currentTimeMillis()): Long {
    if (profile.verified || profile.role == "ADMIN") return TRIAL_DURATION_MS
    val startMs = profile.createdAt?.toDate()?.time ?: return TRIAL_DURATION_MS
    return ((startMs + TRIAL_DURATION_MS) - nowMs).coerceAtLeast(0L)
  }

  fun formatRemaining(remainingMs: Long): String {
    val totalMinutes = (remainingMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
  }
}
