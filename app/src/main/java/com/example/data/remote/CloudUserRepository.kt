package com.example.data.remote

import android.content.Context
import com.example.BuildConfig
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

enum class RegistrationOutcome {
  VERIFIED_ADMIN,
  OTP_SENT_AUTOMATICALLY,
  AWAITING_ADMIN_WHATSAPP_CODE,
}

enum class OtpCheckOutcome {
  VERIFIED,
  INVALID_CODE,
  EXPIRED_OR_MISSING,
  TOO_MANY_ATTEMPTS,
  BLOCKED,
}

class CloudUserRepository(
  private val context: Context,
  private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
  private val firestore: FirebaseFirestore =
    FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

  private val usersCollection get() = firestore.collection("users")
  private val phoneRegistryCollection get() = firestore.collection("phone_registry")
  private val usernameRegistryCollection get() = firestore.collection("username_registry")
  private val appConfigCollection get() = firestore.collection("app_config")

  companion object {
    const val ADMIN_EMAIL = "juancarlosgd@live.com"
    const val MAX_OTP_ATTEMPTS = 5L
    private const val CLOUD_OTP_TTL_MS = 15 * 60 * 1000L
    private const val ADMIN_OTP_TTL_MS = 24 * 60 * 60 * 1000L
  }

  fun isCurrentUserAdmin(): Boolean {
    val user = auth.currentUser ?: return false
    return user.email.equals(ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
  }

  fun observeUserProfile(userId: String): Flow<CloudProfileState> = callbackFlow {
    val docRef = usersCollection.document(userId)
    val registration = docRef.addSnapshotListener { snapshot, error ->
      if (error != null) {
        trySend(CloudProfileState.Error(error.localizedMessage ?: "Error al consultar tu perfil."))
        return@addSnapshotListener
      }
      if (snapshot == null || !snapshot.exists()) {
        trySend(CloudProfileState.Unregistered)
      } else {
        val profile = snapshot.toObject(
          UserProfile::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
        if (profile == null) {
          trySend(CloudProfileState.Unregistered)
        } else {
          trySend(CloudProfileState.Loaded(profile))
        }
      }
    }
    awaitClose { registration.remove() }
  }.distinctUntilChanged()

  fun observeAppSettings(): Flow<AppSettingsConfig> = callbackFlow {
    val docRef = appConfigCollection.document("settings")
    val registration = docRef.addSnapshotListener { snapshot, error ->
      if (error != null) {
        // Fail closed: keep tables locked if settings cannot be verified
        trySend(AppSettingsConfig(tablesLocked = true))
        return@addSnapshotListener
      }
      if (snapshot == null || !snapshot.exists()) {
        // Fail closed: default locked until admin explicitly unlocks
        trySend(AppSettingsConfig(tablesLocked = true))
      } else {
        val parsed = snapshot.toObject(
          AppSettingsConfig::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
        trySend(parsed ?: AppSettingsConfig(tablesLocked = true))
      }
    }
    awaitClose { registration.remove() }
  }

  fun observeAppRelease(): Flow<AppReleaseConfig?> = callbackFlow {
    val docRef = appConfigCollection.document("release")
    val registration = docRef.addSnapshotListener { snapshot, error ->
      if (error != null) {
        trySend(null)
        return@addSnapshotListener
      }
      if (snapshot == null || !snapshot.exists()) {
        trySend(null)
      } else {
        val parsed = snapshot.toObject(
          AppReleaseConfig::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
        trySend(parsed)
      }
    }
    awaitClose { registration.remove() }
  }

  fun observeAllUsersForAdmin(): Flow<List<UserProfile>> = callbackFlow {
    val query = usersCollection.orderBy("createdAt", Query.Direction.DESCENDING)
    val registration = query.addSnapshotListener { snapshot, error ->
      if (error != null) {
        trySend(emptyList())
        return@addSnapshotListener
      }
      val list = snapshot?.documents?.mapNotNull { doc ->
        doc.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      }.orEmpty()
      trySend(list)
    }
    awaitClose { registration.remove() }
  }

  suspend fun registerUser(
    rawUsername: String,
    rawPhoneNumber: String,
  ): Result<RegistrationOutcome> {
    val firebaseUser = auth.currentUser
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google primero."))
    val uid = firebaseUser.uid

    val cleanUsername = IdentityNormalizer.cleanUsername(rawUsername)
    val usernameKey = IdentityNormalizer.toUsernameKey(cleanUsername)
    if (cleanUsername.length !in 3..30 || usernameKey.length !in 3..30) {
      return Result.failure(IllegalArgumentException("El usuario debe tener entre 3 y 30 caracteres válidos."))
    }

    val normalizedPhone = IdentityNormalizer.normalizePhone(rawPhoneNumber)
      ?: return Result.failure(IllegalArgumentException("Introduce un número de teléfono válido con 7 a 15 dígitos (ej. 600123456 o +34600123456)."))
    val (e164Phone, phoneKey) = normalizedPhone

    val adminSelf = isCurrentUserAdmin()
    val cloudApiReady = WhatsAppOtpService.isCloudApiConfigured()
    val generatedCode = if (!adminSelf && cloudApiReady) OtpCrypto.generateSixDigitCode() else null
    val codeHash = generatedCode?.let { OtpCrypto.hashOtp(it, uid) }
    val expiresAtMs = if (generatedCode != null) System.currentTimeMillis() + CLOUD_OTP_TTL_MS else 0L

    val initialStatus = when {
      adminSelf -> "VERIFIED"
      generatedCode != null -> "CODE_SENT"
      else -> "PENDING_CODE"
    }

    return try {
      withTimeout(15_000L) {
        firestore.runTransaction { tx ->
          val phoneRef = phoneRegistryCollection.document(phoneKey)
          val usernameRef = usernameRegistryCollection.document(usernameKey)
          val userRef = usersCollection.document(uid)

          val phoneSnap = tx.get(phoneRef)
          if (phoneSnap.exists() && phoneSnap.getString("userId") != uid) {
            throw DuplicatePhoneException("Este número de teléfono ya está registrado por otro usuario.")
          }

          val usernameSnap = tx.get(usernameRef)
          if (usernameSnap.exists() && usernameSnap.getString("userId") != uid) {
            throw DuplicateUsernameException("Este nombre de usuario ya existe. Elige otro distinto.")
          }

          val userSnap = tx.get(userRef)
          if (userSnap.exists()) {
            throw IllegalStateException("Tu cuenta ya está registrada.")
          }

          val nowTs = FieldValue.serverTimestamp()
          if (!phoneSnap.exists()) {
            tx.set(phoneRef, hashMapOf("userId" to uid, "createdAt" to nowTs))
          }
          if (!usernameSnap.exists()) {
            tx.set(usernameRef, hashMapOf("userId" to uid, "createdAt" to nowTs))
          }

          val profileMap = hashMapOf<String, Any?>(
            "userId" to uid,
            "username" to cleanUsername,
            "usernameKey" to usernameKey,
            "phoneNumber" to e164Phone,
            "phoneKey" to phoneKey,
            "googleEmail" to (firebaseUser.email ?: ""),
            "verificationStatus" to initialStatus,
            "verified" to adminSelf,
            "verificationCodeHash" to codeHash,
            "verificationAttempts" to 0L,
            "verificationExpiresAtMs" to expiresAtMs,
            "role" to if (adminSelf) "ADMIN" else "USER",
            "appVersionCode" to BuildConfig.VERSION_CODE.toLong(),
            "createdAt" to nowTs,
            "updatedAt" to nowTs,
          )
          tx.set(userRef, profileMap)
        }.await()
      }

      if (adminSelf) {
        return Result.success(RegistrationOutcome.VERIFIED_ADMIN)
      }

      if (generatedCode != null) {
        val sendRes = WhatsAppOtpService.sendVerificationCodeViaCloudApi(
          phoneKeyDigits = phoneKey,
          username = cleanUsername,
          code = generatedCode,
        )
        return if (sendRes.isSuccess) {
          Result.success(RegistrationOutcome.OTP_SENT_AUTOMATICALLY)
        } else {
          // Revert back to PENDING_CODE so admin can dispatch via WhatsApp
          runCatching {
            usersCollection.document(uid).update(
              mapOf(
                "verificationStatus" to "PENDING_CODE",
                "verificationCodeHash" to null,
                "verificationAttempts" to 0L,
                "verificationExpiresAtMs" to 0L,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).await()
          }
          Result.success(RegistrationOutcome.AWAITING_ADMIN_WHATSAPP_CODE)
        }
      }

      Result.success(RegistrationOutcome.AWAITING_ADMIN_WHATSAPP_CODE)
    } catch (e: TimeoutCancellationException) {
      Result.failure(IllegalStateException("Tiempo de espera agotado al registrar. Comprueba la conexión a internet e inténtalo de nuevo."))
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      if (e is DuplicatePhoneException || e is DuplicateUsernameException || e is IllegalArgumentException || e is IllegalStateException) {
        Result.failure(e)
      } else {
        Result.failure(Exception(e.localizedMessage ?: "No se pudo completar el registro."))
      }
    }
  }

  suspend fun requestNewWhatsAppCode(profile: UserProfile): Result<RegistrationOutcome> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
    if (profile.verificationStatus == "BLOCKED") {
      return Result.failure(IllegalStateException("Tu cuenta ha sido bloqueada por el administrador."))
    }
    if (!WhatsAppOtpService.isCloudApiConfigured()) {
      return try {
        usersCollection.document(uid).update(
          mapOf(
            "verificationStatus" to "PENDING_CODE",
            "verificationCodeHash" to null,
            "verificationAttempts" to 0L,
            "verificationExpiresAtMs" to 0L,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        Result.success(RegistrationOutcome.AWAITING_ADMIN_WHATSAPP_CODE)
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        if (e.cause is CancellationException) throw e.cause!!
        Result.failure(e)
      }
    }

    val code = OtpCrypto.generateSixDigitCode()
    val codeHash = OtpCrypto.hashOtp(code, uid)
    val expiresAtMs = System.currentTimeMillis() + CLOUD_OTP_TTL_MS
    return try {
      usersCollection.document(uid).update(
        mapOf(
          "verificationStatus" to "CODE_SENT",
          "verificationCodeHash" to codeHash,
          "verificationAttempts" to 0L,
          "verificationExpiresAtMs" to expiresAtMs,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()

      val sendRes = WhatsAppOtpService.sendVerificationCodeViaCloudApi(
        phoneKeyDigits = profile.phoneKey,
        username = profile.username,
        code = code,
      )
      if (sendRes.isSuccess) {
        Result.success(RegistrationOutcome.OTP_SENT_AUTOMATICALLY)
      } else {
        usersCollection.document(uid).update(
          mapOf(
            "verificationStatus" to "PENDING_CODE",
            "verificationCodeHash" to null,
            "verificationAttempts" to 0L,
            "verificationExpiresAtMs" to 0L,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        Result.failure(sendRes.exceptionOrNull() ?: Exception("No se pudo enviar el WhatsApp."))
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      Result.failure(e)
    }
  }

  suspend fun verifyWhatsAppCode(enteredCode: String): Result<OtpCheckOutcome> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
    val cleanCode = enteredCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
      return Result.success(OtpCheckOutcome.INVALID_CODE)
    }

    return try {
      val docRef = usersCollection.document(uid)
      val snap = docRef.get(Source.SERVER).await()
      val profile = snap.toObject(
        UserProfile::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      ) ?: return Result.failure(IllegalStateException("Perfil no encontrado."))

      if (profile.verificationStatus == "BLOCKED") {
        return Result.success(OtpCheckOutcome.BLOCKED)
      }
      if (profile.verified) {
        return Result.success(OtpCheckOutcome.VERIFIED)
      }
      val storedHash = profile.verificationCodeHash
      if (profile.verificationStatus != "CODE_SENT" || storedHash.isNullOrBlank()) {
        return Result.success(OtpCheckOutcome.EXPIRED_OR_MISSING)
      }
      if (profile.verificationExpiresAtMs in 1 until System.currentTimeMillis()) {
        return Result.success(OtpCheckOutcome.EXPIRED_OR_MISSING)
      }
      if (profile.verificationAttempts >= MAX_OTP_ATTEMPTS) {
        return Result.success(OtpCheckOutcome.TOO_MANY_ATTEMPTS)
      }

      val enteredHash = OtpCrypto.hashOtp(cleanCode, uid)
      if (enteredHash == storedHash) {
        docRef.update(
          mapOf(
            "verified" to true,
            "verificationStatus" to "VERIFIED",
            "verificationCodeHash" to null,
            "verificationAttempts" to 0L,
            "appVersionCode" to BuildConfig.VERSION_CODE.toLong(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        Result.success(OtpCheckOutcome.VERIFIED)
      } else {
        docRef.update(
          mapOf(
            "verificationAttempts" to (profile.verificationAttempts + 1L),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        val outcome = if (profile.verificationAttempts + 1L >= MAX_OTP_ATTEMPTS) {
          OtpCheckOutcome.TOO_MANY_ATTEMPTS
        } else {
          OtpCheckOutcome.INVALID_CODE
        }
        Result.success(outcome)
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      Result.failure(e)
    }
  }

  suspend fun syncAppVersionIfNeeded(profile: UserProfile) {
    val uid = auth.currentUser?.uid ?: return
    if (!profile.verified || profile.appVersionCode == BuildConfig.VERSION_CODE.toLong()) return
    runCatching {
      usersCollection.document(uid).update(
        mapOf(
          "appVersionCode" to BuildConfig.VERSION_CODE.toLong(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  suspend fun adminIssueWhatsAppCode(targetUserId: String): Result<String> {
    if (!isCurrentUserAdmin()) {
      return Result.failure(SecurityException("Solo el administrador puede generar códigos."))
    }
    val code = OtpCrypto.generateSixDigitCode()
    val codeHash = OtpCrypto.hashOtp(code, targetUserId)
    val expiresAtMs = System.currentTimeMillis() + ADMIN_OTP_TTL_MS

    return try {
      usersCollection.document(targetUserId).update(
        mapOf(
          "verificationStatus" to "CODE_SENT",
          "verified" to false,
          "verificationCodeHash" to codeHash,
          "verificationAttempts" to 0L,
          "verificationExpiresAtMs" to expiresAtMs,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(code)
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "users/$targetUserId", auth)
    }
  }

  suspend fun adminSetUserBlocked(targetUserId: String, blocked: Boolean): Result<Unit> {
    if (!isCurrentUserAdmin()) {
      return Result.failure(SecurityException("Solo el administrador puede bloquear usuarios."))
    }
    return try {
      usersCollection.document(targetUserId).update(
        mapOf(
          "verificationStatus" to if (blocked) "BLOCKED" else "PENDING_CODE",
          "verified" to false,
          "verificationCodeHash" to null,
          "verificationAttempts" to 0L,
          "verificationExpiresAtMs" to 0L,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      Result.failure(e)
    }
  }

  suspend fun adminVerifyUserDirectly(targetUserId: String): Result<Unit> {
    if (!isCurrentUserAdmin()) {
      return Result.failure(SecurityException("Solo el administrador puede activar usuarios."))
    }
    return try {
      usersCollection.document(targetUserId).update(
        mapOf(
          "verificationStatus" to "VERIFIED",
          "verified" to true,
          "verificationCodeHash" to null,
          "verificationAttempts" to 0L,
          "verificationExpiresAtMs" to 0L,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      Result.failure(e)
    }
  }

  suspend fun adminUpdateTableLock(
    locked: Boolean,
    lockMessage: String,
    whatsappGroupUrl: String = "",
  ): Result<Unit> {
    val adminUid = auth.currentUser?.uid
    if (!isCurrentUserAdmin() || adminUid == null) {
      return Result.failure(SecurityException("Solo el administrador puede configurar las tablas."))
    }
    val cleanGroupUrl = whatsappGroupUrl.trim()
    if (cleanGroupUrl.isNotEmpty() && !cleanGroupUrl.startsWith("https://")) {
      return Result.failure(IllegalArgumentException("El enlace del grupo de WhatsApp debe empezar por https://"))
    }
    val cleanMsg = lockMessage.trim().ifBlank {
      if (locked) {
        "Las tablas salariales están bloqueadas por el administrador para evitar modificaciones."
      } else {
        "Las tablas salariales están desbloqueadas temporalmente."
      }
    }
    return try {
      appConfigCollection.document("settings").set(
        hashMapOf(
          "tablesLocked" to locked,
          "lockMessage" to cleanMsg.take(240),
          "whatsappGroupUrl" to cleanGroupUrl.take(512),
          "updatedBy" to adminUid,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      Result.failure(e)
    }
  }

  suspend fun adminPublishAppRelease(
    latestVersionCode: Int,
    latestVersionName: String,
    releaseNotes: String,
    downloadUrl: String,
    mandatoryUpdate: Boolean,
  ): Result<Unit> {
    val adminUid = auth.currentUser?.uid
    if (!isCurrentUserAdmin() || adminUid == null) {
      return Result.failure(SecurityException("Solo el administrador puede publicar actualizaciones."))
    }
    val cleanUrl = downloadUrl.trim()
    if (cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://")) {
      return Result.failure(IllegalArgumentException("El enlace de descarga debe empezar por https://"))
    }
    if (latestVersionCode < 1 || latestVersionName.isBlank()) {
      return Result.failure(IllegalArgumentException("Indica un número y nombre de versión válidos."))
    }
    return try {
      appConfigCollection.document("release").set(
        hashMapOf(
          "latestVersionCode" to latestVersionCode.toLong(),
          "latestVersionName" to latestVersionName.trim().take(32),
          "releaseNotes" to releaseNotes.trim().take(1000),
          "downloadUrl" to cleanUrl.take(512),
          "mandatoryUpdate" to mandatoryUpdate,
          "updatedBy" to adminUid,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      if (e.cause is CancellationException) throw e.cause!!
      Result.failure(e)
    }
  }
}
