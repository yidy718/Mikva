package dev.yidy.mikva.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException

@Serializable
data class AuthSession(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at_ms") val expiresAtMs: Long,
    @SerialName("user_id") val userId: String,
    val email: String,
) {
    /** Never expose tokens in logs or crash dumps. */
    override fun toString(): String =
        "AuthSession(userId=$userId, email=$email, expiresAtMs=$expiresAtMs, tokens=[REDACTED])"
}

sealed class SignUpResult {
    data class SignedIn(val session: AuthSession) : SignUpResult()
    data object NeedsEmailConfirmation : SignUpResult()
}

enum class AuthErrorKind {
    INVALID_CREDENTIALS,
    EMAIL_NOT_CONFIRMED,
    USER_ALREADY_EXISTS,
    WEAK_PASSWORD,
    INVALID_EMAIL,
    RATE_LIMITED,
    SESSION_EXPIRED,
    NETWORK,
    UNKNOWN,
}

class AuthApiException(
    val httpCode: Int,
    val errorCode: String?,
    val serverMessage: String?,
    val kind: AuthErrorKind,
) : IOException("Auth error ($kind, HTTP $httpCode)")

class UnauthorizedException(message: String = "HTTP 401 Unauthorized") : IOException(message)

object AuthErrorMapper {

    fun classify(httpCode: Int, errorCode: String?, serverMessage: String?): AuthErrorKind {
        val code = errorCode?.trim()?.lowercase().orEmpty()
        val msg = serverMessage?.trim()?.lowercase().orEmpty()

        return when {
            code == "invalid_credentials" ||
                msg.contains("invalid login credentials") ||
                msg.contains("invalid email or password") -> AuthErrorKind.INVALID_CREDENTIALS

            code == "email_not_confirmed" ||
                msg.contains("email not confirmed") -> AuthErrorKind.EMAIL_NOT_CONFIRMED

            code == "user_already_exists" ||
                code == "email_exists" ||
                msg.contains("already registered") ||
                msg.contains("already exists") -> AuthErrorKind.USER_ALREADY_EXISTS

            code == "weak_password" ||
                msg.contains("at least 6") ||
                msg.contains("password should be") -> AuthErrorKind.WEAK_PASSWORD

            code == "email_address_invalid" ||
                msg.contains("unable to validate email") ||
                msg.contains("invalid email") ||
                msg.contains("valid email") -> AuthErrorKind.INVALID_EMAIL

            httpCode == 429 ||
                code == "over_email_send_rate_limit" ||
                code == "over_request_rate_limit" ||
                msg.contains("rate limit") ||
                msg.contains("for security purposes, you can only request this") -> AuthErrorKind.RATE_LIMITED

            code == "refresh_token_not_found" ||
                code == "refresh_token_already_used" ||
                code == "session_not_found" ||
                code == "session_expired" ||
                code == "invalid_grant" ||
                httpCode == 401 -> AuthErrorKind.SESSION_EXPIRED

            else -> AuthErrorKind.UNKNOWN
        }
    }

    fun userMessage(kind: AuthErrorKind, isHebrew: Boolean): String = when (kind) {
        AuthErrorKind.INVALID_CREDENTIALS ->
            if (isHebrew) "האימייל או הסיסמה שגויים." else "Wrong email or password."

        AuthErrorKind.EMAIL_NOT_CONFIRMED ->
            if (isHebrew) {
                "האימייל עדיין לא אומת. יש ללחוץ על הקישור שנשלח אליכם במייל ואז לנסות שוב."
            } else {
                "Your email isn't confirmed yet. Tap the link in your inbox, then sign in again."
            }

        AuthErrorKind.USER_ALREADY_EXISTS ->
            if (isHebrew) {
                "כבר קיים חשבון עם האימייל הזה. נסו להתחבר במקום."
            } else {
                "An account with this email already exists. Try signing in instead."
            }

        AuthErrorKind.WEAK_PASSWORD ->
            if (isHebrew) "הסיסמה חייבת להכיל לפחות 6 תווים." else "Password must be at least 6 characters."

        AuthErrorKind.INVALID_EMAIL ->
            if (isHebrew) "נא להזין כתובת אימייל תקינה." else "Please enter a valid email address."

        AuthErrorKind.RATE_LIMITED ->
            if (isHebrew) {
                "יותר מדי ניסיונות. המתינו דקה ונסו שוב."
            } else {
                "Too many attempts. Please wait a minute and try again."
            }

        AuthErrorKind.SESSION_EXPIRED ->
            if (isHebrew) "פג תוקף ההתחברות. יש להתחבר מחדש." else "Your session expired. Please sign in again."

        AuthErrorKind.NETWORK ->
            if (isHebrew) {
                "לא ניתן להתחבר לשרת. בדקו את החיבור לאינטרנט."
            } else {
                "Could not reach the server. Check your internet connection."
            }

        AuthErrorKind.UNKNOWN ->
            if (isHebrew) "משהו השתבש. נסו שוב." else "Something went wrong. Please try again."
    }

    fun userMessage(throwable: Throwable, isHebrew: Boolean): String = when (throwable) {
        is AuthApiException -> userMessage(throwable.kind, isHebrew)
        is UnauthorizedException -> userMessage(AuthErrorKind.SESSION_EXPIRED, isHebrew)
        is IOException -> userMessage(AuthErrorKind.NETWORK, isHebrew)
        else -> userMessage(AuthErrorKind.UNKNOWN, isHebrew)
    }
}
