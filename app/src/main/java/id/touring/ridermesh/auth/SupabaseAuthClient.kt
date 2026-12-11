package id.touring.ridermesh.auth

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class AuthSession(
    val userId: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val authProvider: String,
    val expiresAtEpochSec: Long
)

data class RiderRegistrationProfile(
    val userId: String,
    val email: String,
    val displayName: String,
    val bikeModel: String,
    val bloodType: String,
    val emergencyContact: String,
    val authProvider: String
) {
    val medicalSosTag: String
        get() {
            val parts = mutableListOf<String>()
            if (bloodType.isNotBlank() && bloodType != "-") parts += "Gol.$bloodType"
            if (emergencyContact.isNotBlank()) parts += emergencyContact
            return parts.joinToString(" ").take(24)
        }
}

sealed class AuthActionResult<out T> {
    data class Success<T>(val data: T) : AuthActionResult<T>()
    data class NeedsOtpConfirmation(val email: String) : AuthActionResult<Nothing>()
    data class Failure(val message: String) : AuthActionResult<Nothing>()
}

object SupabaseAuthClient {
    const val PROJECT_URL = "https://stluftkjamodsbbipwzp.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_zjdc6RoZR-XGhAfliOuHOQ_8a7xPNbN"
    const val REDIRECT_URI = "konvox://auth-callback"

    private val random = SecureRandom()

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeS256Challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildGooglePkceAuthorizeUrl(codeChallenge: String): String {
        val encodedRedirect = URLEncoder.encode(REDIRECT_URI, "UTF-8")
        val encodedChallenge = URLEncoder.encode(codeChallenge, "UTF-8")
        return "$PROJECT_URL/auth/v1/authorize?provider=google&redirect_to=$encodedRedirect&code_challenge=$encodedChallenge&code_challenge_method=s256"
    }

    fun extractAuthCodeFromCallback(callbackUri: String): String? {
        val queryPart = callbackUri.substringAfter("?", "")
        if (queryPart.isNotBlank()) {
            val cleanQuery = queryPart.substringBefore("#")
            for (pair in cleanQuery.split("&")) {
                val kv = pair.split("=", limit = 2)
                if (kv.size == 2 && kv[0] == "code" && kv[1].isNotBlank()) {
                    return java.net.URLDecoder.decode(kv[1], "UTF-8")
                }
            }
        }
        return null
    }

    fun isGoogleProviderEnabled(): Boolean {
        return try {
            val resp = httpRequest("GET", "$PROJECT_URL/auth/v1/settings", null, null)
            if (resp.code !in 200..299) return false
            val root = JSONObject(resp.body)
            root.optJSONObject("external")?.optBoolean("google", false) ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun signInWithEmailPassword(email: String, password: String): AuthActionResult<AuthSession> {
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .toString()
        val resp = httpRequest("POST", "$PROJECT_URL/auth/v1/token?grant_type=password", body, null)
        return parseSessionResponse(resp, fallbackEmail = email.trim(), provider = "email")
    }

    fun signUpWithEmailPassword(email: String, password: String): AuthActionResult<AuthSession> {
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .toString()
        val resp = httpRequest("POST", "$PROJECT_URL/auth/v1/signup", body, null)
        if (resp.code in 200..299) {
            val json = runCatching { JSONObject(resp.body) }.getOrNull()
            if (json != null && !json.has("access_token")) {
                return AuthActionResult.NeedsOtpConfirmation(email.trim())
            }
        }
        return parseSessionResponse(resp, fallbackEmail = email.trim(), provider = "email")
    }

    fun verifyEmailOtp(email: String, token: String): AuthActionResult<AuthSession> {
        val body = JSONObject()
            .put("email", email.trim())
            .put("token", token.trim())
            .put("type", "signup")
            .toString()
        val resp = httpRequest("POST", "$PROJECT_URL/auth/v1/verify", body, null)
        return parseSessionResponse(resp, fallbackEmail = email.trim(), provider = "email")
    }

    fun exchangePkceCode(authCode: String, codeVerifier: String): AuthActionResult<AuthSession> {
        val body = JSONObject()
            .put("auth_code", authCode)
            .put("code_verifier", codeVerifier)
            .toString()
        val resp = httpRequest("POST", "$PROJECT_URL/auth/v1/token?grant_type=pkce", body, null)
        return parseSessionResponse(resp, fallbackEmail = "", provider = "google")
    }

    fun fetchRiderProfile(userId: String, accessToken: String): RiderRegistrationProfile? {
        return try {
            val url = "$PROJECT_URL/rest/v1/rider_profiles?user_id=eq.$userId&select=*"
            val resp = httpRequest("GET", url, null, accessToken)
            if (resp.code !in 200..299) return null
            val arr = JSONArray(resp.body)
            if (arr.length() == 0) return null
            val obj = arr.getJSONObject(0)
            RiderRegistrationProfile(
                userId = obj.optString("user_id", userId),
                email = obj.optString("email", ""),
                displayName = obj.optString("display_name", ""),
                bikeModel = obj.optString("bike_model", ""),
                bloodType = obj.optString("blood_type", ""),
                emergencyContact = obj.optString("emergency_contact", ""),
                authProvider = obj.optString("auth_provider", "email")
            )
        } catch (_: Exception) {
            null
        }
    }

    fun upsertRiderProfile(
        profile: RiderRegistrationProfile,
        accessToken: String
    ): AuthActionResult<RiderRegistrationProfile> {
        val body = JSONObject()
            .put("user_id", profile.userId)
            .put("email", profile.email.trim())
            .put("display_name", profile.displayName.trim().take(40))
            .put("bike_model", profile.bikeModel.trim().take(40))
            .put("blood_type", profile.bloodType.trim().take(8))
            .put("emergency_contact", profile.emergencyContact.trim().take(40))
            .put("auth_provider", profile.authProvider)
            .toString()

        val resp = httpRequest(
            method = "POST",
            urlStr = "$PROJECT_URL/rest/v1/rider_profiles",
            jsonBody = body,
            bearerToken = accessToken,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=representation")
        )
        return if (resp.code in 200..299) {
            AuthActionResult.Success(profile)
        } else {
            AuthActionResult.Failure(extractErrorMessage(resp.body, "Cloud sync failed (${resp.code})"))
        }
    }

    private fun parseSessionResponse(
        resp: HttpResp,
        fallbackEmail: String,
        provider: String
    ): AuthActionResult<AuthSession> {
        if (resp.code !in 200..299) {
            return AuthActionResult.Failure(extractErrorMessage(resp.body, "Auth failed (${resp.code})"))
        }
        return try {
            val json = JSONObject(resp.body)
            val accessToken = json.optString("access_token", "")
            val refreshToken = json.optString("refresh_token", "")
            val expiresIn = json.optLong("expires_in", 3600L)
            val userObj = json.optJSONObject("user")
            val uid = userObj?.optString("id", "") ?: ""
            val email = userObj?.optString("email", fallbackEmail)?.ifBlank { fallbackEmail } ?: fallbackEmail
            val appMetaProvider = userObj?.optJSONObject("app_metadata")?.optString("provider", provider) ?: provider
            if (accessToken.isBlank() || uid.isBlank()) {
                AuthActionResult.Failure("Missing session token")
            } else {
                AuthActionResult.Success(
                    AuthSession(
                        userId = uid,
                        email = email,
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        authProvider = appMetaProvider.ifBlank { provider },
                        expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + expiresIn
                    )
                )
            }
        } catch (e: Exception) {
            AuthActionResult.Failure(e.message ?: "Parse error")
        }
    }

    private fun extractErrorMessage(body: String, fallback: String): String {
        return try {
            val obj = JSONObject(body)
            obj.optString("msg")
                .ifBlank { obj.optString("error_description") }
                .ifBlank { obj.optString("message") }
                .ifBlank { fallback }
        } catch (_: Exception) {
            fallback
        }
    }

    private data class HttpResp(val code: Int, val body: String)

    private fun httpRequest(
        method: String,
        urlStr: String,
        jsonBody: String?,
        bearerToken: String?,
        extraHeaders: Map<String, String> = emptyMap()
    ): HttpResp {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 9000
            readTimeout = 9000
            setRequestProperty("apikey", PUBLISHABLE_KEY)
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            for ((k, v) in extraHeaders) {
                setRequestProperty(k, v)
            }
            if (jsonBody != null) {
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                doOutput = true
            }
        }
        return try {
            if (jsonBody != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(jsonBody)
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            HttpResp(code, text)
        } finally {
            conn.disconnect()
        }
    }
}
