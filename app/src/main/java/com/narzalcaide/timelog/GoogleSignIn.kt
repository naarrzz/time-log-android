package com.narzalcaide.timelog

import android.app.Activity
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import org.json.JSONObject

/**
 * Google blocks its sign-in inside app web views, so the app shows Android's own account picker and hands the page only the
 * ID token, which Firebase accepts. Google allows it only for an app whose ID and signing key's SHA-1 have an Android OAuth
 * client in the Cloud project (time-log-110526): "Time Log Android" there is the GitHub version. The Play version needs its
 * own before BuildConfig.GOOGLE can be on for it (docs/play-store.md).
 */
internal object GoogleSignIn {
    /** The project's web OAuth client (not a secret): the token is made out to it, and Firebase checks that. */
    private const val WEB_CLIENT_ID = "217558064160-j3m6n6te824vh8n9296ttgta1vjtj55n.apps.googleusercontent.com"
    private var running = false

    /** Calls [done] on the main thread with the script that tells the page how it went. */
    fun start(activity: Activity, done: (js: String) -> Unit) {
        if (running) return
        running = true
        val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(WEB_CLIENT_ID).build()).build()
        CredentialManager.create(activity).getCredentialAsync(
            activity, request, CancellationSignal(), ContextCompat.getMainExecutor(activity),
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    running = false
                    val token = try {
                        (result.credential as? CustomCredential)?.takeIf { it.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL }
                            ?.let { GoogleIdTokenCredential.createFrom(it.data).idToken }
                    } catch (_: Exception) {
                        null
                    }
                    done(answer(token, if (token == null) "failed" else ""))
                }

                override fun onError(e: GetCredentialException) {
                    running = false
                    Log.w("TimeLog", "Google sign-in: ${e.type}")
                    done(answer(null, if (e is GetCredentialCancellationException) "cancelled" else "failed"))
                }
            },
        )
    }

    /** The same call the iPhone app makes. */
    fun answer(token: String?, error: String) =
        "if (window.timeLogGoogle) window.timeLogGoogle(${JSONObject.quote(token.orEmpty())}, ${JSONObject.quote(error)});"
}
