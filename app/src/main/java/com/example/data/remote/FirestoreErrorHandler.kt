package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
  CREATE,
  UPDATE,
  DELETE,
  LIST,
  GET,
  WRITE,
}

object FirestoreErrorHandler {
  fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String,
    auth: FirebaseAuth,
  ): Nothing {
    val currentUser = auth.currentUser
    val providerInfo = JSONArray().apply {
      currentUser?.providerData?.forEach { profile ->
        put(
          JSONObject().apply {
            put("providerId", profile.providerId)
            put("displayName", profile.displayName)
            put("email", profile.email)
          }
        )
      }
    }

    val payload = JSONObject().apply {
      put("error", error.message ?: error.javaClass.simpleName)
      put("operationType", operationType.name.lowercase())
      put("path", path)
      put(
        "authInfo",
        JSONObject().apply {
          put("userId", currentUser?.uid)
          put("email", currentUser?.email)
          put("emailVerified", currentUser?.isEmailVerified ?: false)
          put("providerInfo", providerInfo)
        },
      )
    }

    val jsonError = payload.toString()
    Log.e("FirestoreError", jsonError, error)
    throw RuntimeException(jsonError, error)
  }
}
