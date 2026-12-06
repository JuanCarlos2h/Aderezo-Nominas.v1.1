package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object WhatsAppOtpService {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .writeTimeout(15, TimeUnit.SECONDS)
      .build()
  }

  fun isCloudApiConfigured(): Boolean {
    val token = BuildConfig.WHATSAPP_ACCESS_TOKEN.trim()
    val phoneNumberId = BuildConfig.WHATSAPP_PHONE_NUMBER_ID.trim()
    return token.isNotEmpty() &&
      !token.startsWith("YOUR_") &&
      !token.startsWith("MY_") &&
      phoneNumberId.isNotEmpty() &&
      !phoneNumberId.startsWith("YOUR_") &&
      !phoneNumberId.startsWith("MY_")
  }

  suspend fun sendVerificationCodeViaCloudApi(
    phoneKeyDigits: String,
    username: String,
    code: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (!isCloudApiConfigured()) {
      return@withContext Result.failure(IllegalStateException("WhatsApp Cloud API no configurada."))
    }

    val token = BuildConfig.WHATSAPP_ACCESS_TOKEN.trim()
    val phoneId = BuildConfig.WHATSAPP_PHONE_NUMBER_ID.trim()
    val url = "https://graph.facebook.com/v21.0/$phoneId/messages"

    val bodyJson = JSONObject().apply {
      put("messaging_product", "whatsapp")
      put("recipient_type", "individual")
      put("to", phoneKeyDigits)
      put("type", "text")
      put(
        "text",
        JSONObject().apply {
          put("preview_url", false)
          put(
            "body",
            "Aderezo-Nominas · Hola $username, tu código de activación por WhatsApp es: $code. Válido durante 15 minutos.",
          )
        },
      )
    }

    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $token")
      .post(bodyJson.toString().toRequestBody(jsonMediaType))
      .build()

    runCatching {
      httpClient.newCall(request).execute().use { response ->
        val rawBody = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          val metaError = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")
          }.getOrNull().orEmpty()
          throw IllegalStateException(
            metaError.ifBlank { "Error WhatsApp API (${response.code})" }
          )
        }
      }
    }
  }

  fun buildAdminWhatsAppIntent(
    phoneKeyDigits: String,
    username: String,
    code: String,
    targetPackage: String? = null,
  ): Intent {
    val message =
      "Hola $username, tu código de activación para Aderezo-Nominas es: $code. Introdúcelo en la aplicación para activar tu acceso."
    val uri = Uri.parse("https://wa.me/$phoneKeyDigits?text=${Uri.encode(message)}")
    return Intent(Intent.ACTION_VIEW, uri).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      if (!targetPackage.isNullOrBlank()) {
        setPackage(targetPackage)
      }
    }
  }

  fun openAdminWhatsApp(
    context: Context,
    phoneKeyDigits: String,
    username: String,
    code: String,
  ): Boolean {
    return runCatching {
      context.startActivity(buildAdminWhatsAppIntent(phoneKeyDigits, username, code, "com.whatsapp"))
    }.recoverCatching {
      context.startActivity(buildAdminWhatsAppIntent(phoneKeyDigits, username, code, null))
    }.isSuccess
  }

  fun openWhatsAppGroup(context: Context, groupUrl: String): Boolean {
    val trimmed = groupUrl.trim()
    if (!trimmed.startsWith("https://")) return false
    val uri = Uri.parse(trimmed)
    return runCatching {
      val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        setPackage("com.whatsapp")
      }
      context.startActivity(intent)
    }.recoverCatching {
      val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(fallbackIntent)
    }.isSuccess
  }
}
