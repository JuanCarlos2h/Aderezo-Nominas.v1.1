package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.example.data.remote.AppReleaseConfig
import com.example.data.remote.AppSettingsConfig
import com.example.data.remote.CloudProfileState
import com.example.data.remote.CloudUserRepository
import com.example.data.remote.OtpCheckOutcome
import com.example.data.remote.RegistrationOutcome
import com.example.data.remote.UserProfile
import com.example.data.remote.WhatsAppOtpService
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusBadge
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

suspend fun attemptAutoGoogleSignIn(context: Context) {
  if (Firebase.auth.currentUser != null) return
  val webClientId = context.getString(R.string.default_web_client_id)
  if (webClientId.isBlank()) return
  val credentialManager = CredentialManager.create(context)
  try {
    val googleIdOption = GetGoogleIdOption.Builder()
      .setServerClientId(webClientId)
      .setFilterByAuthorizedAccounts(true)
      .setAutoSelectEnabled(true)
      .build()
    val request = GetCredentialRequest.Builder()
      .addCredentialOption(googleIdOption)
      .build()
    val result = credentialManager.getCredential(context, request)
    val credential = result.credential
    if (credential is CustomCredential &&
      credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
      val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
      Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }
  } catch (e: CancellationException) {
    throw e
  } catch (_: GetCredentialException) {
    // Silent startup probe: fallback to explicit Sign-In screen
  } catch (e: Exception) {
    Log.w("GoogleAuth", "Silent sign-in skipped", e)
  }
}

suspend fun signOutCompletely(context: Context) {
  withContext(NonCancellable) {
    val credentialManager = CredentialManager.create(context)
    runCatching {
      credentialManager.clearCredentialState(ClearCredentialStateRequest())
    }
    Firebase.auth.signOut()
  }
}

@Composable
fun GoogleAuthGateScreen(
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isSigningIn by remember { mutableStateOf(false) }
  var errorMessage by remember { mutableStateOf<String?>(null) }

  Box(
    modifier = modifier
      .fillMaxSize()
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 460.dp)
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Image(
        painter = painterResource(id = R.drawable.logo_welcome),
        contentDescription = "Logotipo Aderezo-Nominas",
        contentScale = ContentScale.Fit,
        modifier = Modifier.size(110.dp),
      )

      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.Security,
          title = "Acceso seguro a Aderezo-Nominas",
          subtitle = "Paso 1 de 2 · Identificación de cuenta",
        )
        Text(
          text = "Para evitar usuarios duplicados y poder enviarte tu código de activación por WhatsApp, primero valida tu cuenta de Google.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Importante: en la pantalla de Google inicia sesión con tu correo electrónico (si ves un error con el teléfono, pulsa «Sign in another way» / «Iniciar sesión de otra forma»). Tu usuario y número de WhatsApp se piden justo en el siguiente paso.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(12.dp),
          )
        }

        if (errorMessage != null) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = errorMessage.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        Button(
          onClick = {
            if (isSigningIn) return@Button
            isSigningIn = true
            errorMessage = null
            scope.launch {
              try {
                val webClientId = context.getString(R.string.default_web_client_id)
                val activity = context.findActivity() ?: context
                val credentialManager = CredentialManager.create(activity)
                val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                val request = GetCredentialRequest.Builder()
                  .addCredentialOption(signInOption)
                  .build()
                val result = credentialManager.getCredential(activity, request)
                val cred = result.credential
                if (cred is CustomCredential &&
                  cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                  val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                  Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(idToken, null)
                  ).await()
                } else {
                  errorMessage = "Credencial no compatible. Inténtalo de nuevo."
                }
              } catch (_: GetCredentialCancellationException) {
                // User dismissed sheet cleanly
              } catch (_: NoCredentialException) {
                errorMessage = "No se encontró ninguna cuenta Google configurada en este dispositivo."
              } catch (e: GetCredentialException) {
                errorMessage = e.localizedMessage ?: "No se pudo iniciar sesión con Google."
              } catch (e: Exception) {
                if (e is CancellationException) throw e
                errorMessage = e.localizedMessage ?: "Error al validar la cuenta."
              } finally {
                isSigningIn = false
              }
            }
          },
          enabled = !isSigningIn,
          contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("google_sign_in_button"),
        ) {
          if (isSigningIn) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text("Conectando...")
          } else {
            Icon(Icons.Default.AccountCircle, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Continuar con Google", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
fun UserRegistrationAndWhatsAppScreen(
  profileState: CloudProfileState,
  appSettings: AppSettingsConfig,
  isTrialExpired: Boolean,
  cloudRepository: CloudUserRepository,
  googleEmail: String,
  onSignedOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var username by rememberSaveable { mutableStateOf("") }
  var phoneNumber by rememberSaveable { mutableStateOf("") }
  var otpCode by rememberSaveable { mutableStateOf("") }
  var isSubmitting by remember { mutableStateOf(false) }
  var feedbackMessage by remember { mutableStateOf<String?>(null) }
  var isError by remember { mutableStateOf(false) }

  Box(
    modifier = modifier
      .fillMaxSize()
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 480.dp)
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      when (profileState) {
        CloudProfileState.Loading -> {
          LedgerCard {
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
              Spacer(modifier = Modifier.width(12.dp))
              Text("Comprobando tu registro...")
            }
            OutlinedButton(
              onClick = {
                scope.launch {
                  signOutCompletely(context)
                  onSignedOut()
                }
              },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Cambiar cuenta")
            }
          }
        }

        is CloudProfileState.Error -> {
          LedgerCard {
            SectionHeaderRow(
              icon = Icons.Default.Security,
              title = "Error de conexión",
              subtitle = googleEmail,
            )
            Text(
              text = profileState.message,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
              onClick = {
                scope.launch {
                  signOutCompletely(context)
                  onSignedOut()
                }
              },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Cambiar cuenta")
            }
          }
        }

        CloudProfileState.Unregistered -> {
          LedgerCard {
            SectionHeaderRow(
              icon = Icons.Default.Phone,
              title = "Registro de Usuario y WhatsApp",
              subtitle = "Paso 2 de 2 · Control de usuarios sin duplicados",
            )
            if (googleEmail.isNotBlank()) {
              StatusBadge(
                text = googleEmail,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            Text(
              text = "Introduce tu nombre de usuario y tu número de teléfono. Tendrás 24 horas de prueba libre y después podrás solicitar el desbloqueo en el grupo de WhatsApp.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
              value = username,
              onValueChange = { username = it; feedbackMessage = null },
              label = { Text("Usuario") },
              placeholder = { Text("Ej. maria.lopez") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("register_username_input"),
            )

            OutlinedTextField(
              value = phoneNumber,
              onValueChange = { phoneNumber = it; feedbackMessage = null },
              label = { Text("Teléfono WhatsApp") },
              placeholder = { Text("Ej. 600123456 o +34600123456") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("register_phone_input"),
            )

            if (feedbackMessage != null) {
              FeedbackBanner(message = feedbackMessage.orEmpty(), isError = isError)
            }

            Button(
              onClick = {
                if (isSubmitting) return@Button
                isSubmitting = true
                feedbackMessage = null
                isError = false
                scope.launch {
                  val res = cloudRepository.registerUser(username, phoneNumber)
                  res.onSuccess { outcome ->
                    when (outcome) {
                      RegistrationOutcome.VERIFIED_ADMIN -> {
                        feedbackMessage = "Cuenta de administrador registrada."
                        isError = false
                      }
                      RegistrationOutcome.OTP_SENT_AUTOMATICALLY -> {
                        feedbackMessage = "Hemos enviado un código de 6 dígitos a tu WhatsApp."
                        isError = false
                      }
                      RegistrationOutcome.AWAITING_ADMIN_WHATSAPP_CODE -> {
                        feedbackMessage = "Registro guardado. Dispones de 24 horas de prueba."
                        isError = false
                      }
                    }
                  }.onFailure { err ->
                    feedbackMessage = err.message ?: "No se pudo completar el registro."
                    isError = true
                  }
                  isSubmitting = false
                }
              },
              enabled = !isSubmitting && username.trim().length >= 3 && phoneNumber.filter { it.isDigit() }.length >= 7,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("register_submit_button"),
            ) {
              if (isSubmitting) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Registrando...")
              } else {
                Icon(Icons.Default.Sms, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  if (WhatsAppOtpService.isCloudApiConfigured()) {
                    "Registrar y enviar código WhatsApp"
                  } else {
                    "Registrar y probar 24 horas"
                  }
                )
              }
            }

            OutlinedButton(
              onClick = {
                scope.launch {
                  signOutCompletely(context)
                  onSignedOut()
                }
              },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Usar otra cuenta de Google")
            }
          }
        }

        is CloudProfileState.Loaded -> {
          val profile = profileState.profile
          VerificationCodeCard(
            profile = profile,
            appSettings = appSettings,
            isTrialExpired = isTrialExpired,
            otpCode = otpCode,
            onOtpChange = { otpCode = it.filter { c -> c.isDigit() }.take(6); feedbackMessage = null },
            isSubmitting = isSubmitting,
            feedbackMessage = feedbackMessage,
            isError = isError,
            onCopiedRequestInfo = {
              feedbackMessage = "Datos copiados. Pégalos en el grupo de WhatsApp para pedir tu desbloqueo."
              isError = false
            },
            onGroupLinkMissing = {
              feedbackMessage = "Solicita el desbloqueo directamente en el grupo de WhatsApp creado para la app."
              isError = false
            },
            onVerifyClick = {
              if (isSubmitting) return@VerificationCodeCard
              isSubmitting = true
              feedbackMessage = null
              isError = false
              scope.launch {
                val res = cloudRepository.verifyWhatsAppCode(otpCode)
                res.onSuccess { outcome ->
                  when (outcome) {
                    OtpCheckOutcome.VERIFIED -> {
                      feedbackMessage = "¡Acceso desbloqueado! Entrando en Aderezo-Nominas..."
                      isError = false
                    }
                    OtpCheckOutcome.INVALID_CODE -> {
                      val left = (CloudUserRepository.MAX_OTP_ATTEMPTS - profile.verificationAttempts - 1).coerceAtLeast(0)
                      feedbackMessage = "Código incorrecto. Intentos restantes: $left."
                      isError = true
                    }
                    OtpCheckOutcome.EXPIRED_OR_MISSING -> {
                      feedbackMessage = "Aún no tienes un código activo. Pide el desbloqueo en el grupo de WhatsApp."
                      isError = true
                    }
                    OtpCheckOutcome.TOO_MANY_ATTEMPTS -> {
                      feedbackMessage = "Has superado el máximo de intentos. Pide un nuevo código en el grupo de WhatsApp."
                      isError = true
                    }
                    OtpCheckOutcome.BLOCKED -> {
                      feedbackMessage = "Tu cuenta ha sido bloqueada por el administrador."
                      isError = true
                    }
                  }
                }.onFailure { err ->
                  feedbackMessage = err.message ?: "No se pudo comprobar el código."
                  isError = true
                }
                isSubmitting = false
              }
            },
            onResendClick = {
              if (isSubmitting) return@VerificationCodeCard
              isSubmitting = true
              feedbackMessage = null
              isError = false
              scope.launch {
                val res = cloudRepository.requestNewWhatsAppCode(profile)
                res.onSuccess { outcome ->
                  feedbackMessage = when (outcome) {
                    RegistrationOutcome.OTP_SENT_AUTOMATICALLY -> "Nuevo código enviado por WhatsApp a ${profile.phoneNumber}."
                    else -> "Solicitud registrada. Pide el desbloqueo en el grupo de WhatsApp."
                  }
                  isError = false
                }.onFailure { err ->
                  feedbackMessage = err.message ?: "No se pudo solicitar el código."
                  isError = true
                }
                isSubmitting = false
              }
            },
            onSignOut = {
              scope.launch {
                signOutCompletely(context)
                onSignedOut()
              }
            },
          )
        }
      }
    }
  }
}

@Composable
private fun VerificationCodeCard(
  profile: UserProfile,
  appSettings: AppSettingsConfig,
  isTrialExpired: Boolean,
  otpCode: String,
  onOtpChange: (String) -> Unit,
  isSubmitting: Boolean,
  feedbackMessage: String?,
  isError: Boolean,
  onCopiedRequestInfo: () -> Unit,
  onGroupLinkMissing: () -> Unit,
  onVerifyClick: () -> Unit,
  onResendClick: () -> Unit,
  onSignOut: () -> Unit,
) {
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current
  val isBlocked = profile.verificationStatus == "BLOCKED"
  val hasSentCode = profile.verificationStatus == "CODE_SENT"
  val hasGroupUrl = appSettings.whatsappGroupUrl.startsWith("https://")

  LedgerCard {
    SectionHeaderRow(
      icon = when {
        isBlocked -> Icons.Default.Block
        isTrialExpired -> Icons.Default.LockClock
        else -> Icons.Default.MarkChatRead
      },
      title = when {
        isBlocked -> "Acceso bloqueado"
        isTrialExpired -> "Prueba de 24h finalizada"
        else -> "Verificación por WhatsApp"
      },
      subtitle = "Usuario: ${profile.username} · ${profile.phoneNumber}",
    )

    StatusBadge(
      text = when {
        isBlocked -> "Usuario bloqueado"
        isTrialExpired -> "Requiere desbloqueo por WhatsApp"
        hasSentCode -> "Código WhatsApp enviado"
        profile.verified -> "Verificado"
        else -> "Pendiente de desbloqueo"
      },
      containerColor = when {
        isBlocked || isTrialExpired -> MaterialTheme.colorScheme.errorContainer
        hasSentCode -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
      },
      contentColor = when {
        isBlocked || isTrialExpired -> MaterialTheme.colorScheme.onErrorContainer
        hasSentCode -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
      },
    )

    if (isBlocked) {
      Text(
        text = "El administrador ha bloqueado el acceso de este usuario. Solicita tu reactivación en el grupo de WhatsApp.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
      )
      if (hasGroupUrl) {
        Button(
          onClick = { WhatsAppOtpService.openWhatsAppGroup(context, appSettings.whatsappGroupUrl) },
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        ) {
          Icon(Icons.Default.Groups, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Ir al grupo de WhatsApp")
        }
      }
    } else {
      Text(
        text = when {
          isTrialExpired && hasSentCode ->
            "Tu prueba de 24 horas ha terminado y el administrador te ha enviado un código. Introdúcelo debajo o entra al grupo de WhatsApp."
          isTrialExpired ->
            "Has completado las 24 horas de prueba gratuita. Para desbloquear la app definitivamente, pide el desbloqueo en el grupo de WhatsApp indicando tu usuario (${profile.username}) y teléfono (${profile.phoneNumber}). En cuanto el administrador te active, podrás entrar automáticamente."
          hasSentCode ->
            "Hemos enviado un código de 6 dígitos a tu WhatsApp (${profile.phoneNumber}). Introdúcelo aquí para activar tu cuenta."
          else ->
            "Tu usuario y número ${profile.phoneNumber} han quedado registrados. Solicita tu desbloqueo en el grupo de WhatsApp."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (isTrialExpired || !WhatsAppOtpService.isCloudApiConfigured()) {
        Button(
          onClick = {
            if (hasGroupUrl) {
              val opened = WhatsAppOtpService.openWhatsAppGroup(context, appSettings.whatsappGroupUrl)
              if (!opened) onGroupLinkMissing()
            } else {
              onGroupLinkMissing()
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .testTag("open_whatsapp_group_button"),
        ) {
          Icon(Icons.Default.Groups, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Pedir desbloqueo en grupo WhatsApp")
        }

        OutlinedButton(
          onClick = {
            clipboardManager.setText(
              AnnotatedString(
                "Hola, solicito desbloqueo en Aderezo-Nominas. Usuario: ${profile.username} · Teléfono: ${profile.phoneNumber}"
              )
            )
            onCopiedRequestInfo()
          },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("copy_unlock_request_button"),
        ) {
          Icon(Icons.Default.ContentCopy, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Copiar mis datos para el grupo")
        }
      }

      if (hasSentCode || WhatsAppOtpService.isCloudApiConfigured()) {
        OutlinedTextField(
          value = otpCode,
          onValueChange = onOtpChange,
          label = { Text("Código WhatsApp (6 dígitos)") },
          placeholder = { Text("000000") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("whatsapp_otp_input"),
        )

        Button(
          onClick = onVerifyClick,
          enabled = !isSubmitting && otpCode.length == 6,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("verify_whatsapp_code_button"),
        ) {
          Icon(Icons.Default.CheckCircle, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Verificar código y desbloquear", fontWeight = FontWeight.Bold)
        }
      }

      if (feedbackMessage != null) {
        FeedbackBanner(message = feedbackMessage, isError = isError)
      }

      if (WhatsAppOtpService.isCloudApiConfigured()) {
        OutlinedButton(
          onClick = onResendClick,
          enabled = !isSubmitting,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("resend_whatsapp_code_button"),
        ) {
          Icon(Icons.Default.Refresh, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Enviar / Reenviar código por WhatsApp")
        }
      }
    }

    HorizontalDivider()

    TextButton(
      onClick = onSignOut,
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
      Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
      Spacer(modifier = Modifier.width(8.dp))
      Text("Cerrar sesión (${profile.googleEmail})")
    }
  }
}

@Composable
private fun FeedbackBanner(
  message: String,
  isError: Boolean,
) {
  Surface(
    color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
    shape = MaterialTheme.shapes.small,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodySmall,
      color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
      modifier = Modifier.padding(12.dp),
    )
  }
}

@Composable
fun UpdateAvailableBanner(
  release: AppReleaseConfig,
  onDismiss: () -> Unit,
  onOpenDownload: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.tertiaryContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .testTag("app_update_banner"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          Icons.Default.SystemUpdate,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Text(
          text = "Nueva actualización v${release.latestVersionName} disponible",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
          modifier = Modifier.weight(1f),
        )
      }
      if (release.releaseNotes.isNotBlank()) {
        Text(
          text = release.releaseNotes,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        TextButton(onClick = onDismiss) {
          Text("Más tarde", color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
        if (release.downloadUrl.startsWith("https://")) {
          Spacer(modifier = Modifier.width(8.dp))
          Button(
            onClick = { onOpenDownload(release.downloadUrl) },
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.tertiary,
              contentColor = MaterialTheme.colorScheme.onTertiary,
            ),
          ) {
            Text("Descargar v${release.latestVersionName}")
          }
        }
      }
    }
  }
}

@Composable
fun MandatoryUpdateDialog(
  release: AppReleaseConfig,
  onOpenDownload: (String) -> Unit,
  onSignOut: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = { /* Mandatory update cannot be dismissed */ },
    icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null) },
    title = { Text("Actualización obligatoria v${release.latestVersionName}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Tu versión actual es v${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE}). Para seguir usando Aderezo-Nominas debes instalar la nueva versión publicada por el administrador.",
          style = MaterialTheme.typography.bodySmall,
        )
        if (release.releaseNotes.isNotBlank()) {
          Text(
            text = release.releaseNotes,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    },
    confirmButton = {
      if (release.downloadUrl.startsWith("https://")) {
        Button(
          onClick = { onOpenDownload(release.downloadUrl) },
          modifier = Modifier.testTag("mandatory_update_download_button"),
        ) {
          Text("Descargar actualización")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onSignOut) {
        Text("Cerrar sesión")
      }
    },
  )
}

fun launchValidatedHttpsUrl(context: Context, url: String): Boolean {
  val trimmed = url.trim()
  if (!trimmed.startsWith("https://")) return false
  return runCatching {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
  }.isSuccess
}
