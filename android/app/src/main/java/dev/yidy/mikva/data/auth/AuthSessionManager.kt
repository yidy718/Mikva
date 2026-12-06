package dev.yidy.mikva.data.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates auth actions, persists the session in private storage, proactively refreshes
 * expiring access tokens, and retries authenticated requests once on HTTP 401.
 */
class AuthSessionManager(
    private val authApi: SupabaseAuthApi,
    private val storage: SessionStorage,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val refreshLeewayMs: Long = 60_000L,
) {
    private val refreshMutex = Mutex()
    private val _session = MutableStateFlow(storage.load())
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    val currentSession: AuthSession?
        get() = _session.value

    suspend fun signIn(email: String, password: String): AuthSession {
        val trimmed = email.trim()
        if (!isPlausibleEmail(trimmed)) {
            throw AuthApiException(400, "email_address_invalid", null, AuthErrorKind.INVALID_EMAIL)
        }
        if (password.isEmpty()) {
            throw AuthApiException(400, "invalid_credentials", null, AuthErrorKind.INVALID_CREDENTIALS)
        }
        val created = authApi.signIn(trimmed, password)
        storage.save(created)
        _session.value = created
        return created
    }

    suspend fun signUp(email: String, password: String): SignUpResult {
        val trimmed = email.trim()
        if (!isPlausibleEmail(trimmed)) {
            throw AuthApiException(400, "email_address_invalid", null, AuthErrorKind.INVALID_EMAIL)
        }
        if (password.length < MIN_PASSWORD_LENGTH) {
            throw AuthApiException(422, "weak_password", null, AuthErrorKind.WEAK_PASSWORD)
        }
        val result = authApi.signUp(trimmed, password)
        if (result is SignUpResult.SignedIn) {
            storage.save(result.session)
            _session.value = result.session
        }
        return result
    }

    suspend fun resetPassword(email: String) {
        val trimmed = email.trim()
        if (!isPlausibleEmail(trimmed)) {
            throw AuthApiException(400, "email_address_invalid", null, AuthErrorKind.INVALID_EMAIL)
        }
        authApi.resetPassword(trimmed)
    }

    suspend fun signOut() {
        val token = _session.value?.accessToken
        if (!token.isNullOrBlank()) {
            runCatching { authApi.signOut(token) }
        }
        clearLocalSession()
    }

    suspend fun ensureValidSession(forceRefresh: Boolean = false): AuthSession? =
        refreshMutex.withLock {
            val current = _session.value ?: return@withLock null
            if (!forceRefresh && clockMs() + refreshLeewayMs < current.expiresAtMs) {
                return@withLock current
            }
            try {
                val refreshed = authApi.refreshSession(current.refreshToken)
                val merged = if (refreshed.email.isBlank() && current.email.isNotBlank()) {
                    refreshed.copy(email = current.email)
                } else {
                    refreshed
                }
                storage.save(merged)
                _session.value = merged
                merged
            } catch (e: AuthApiException) {
                if (e.httpCode in setOf(400, 401, 403)) {
                    clearLocalSession()
                    null
                } else {
                    throw e
                }
            }
        }

    /**
     * Runs [block] with a valid access token. Proactively refreshes if expiring soon,
     * and refreshes once if [block] throws [UnauthorizedException] (HTTP 401).
     */
    suspend fun <T> withValidSession(block: suspend (AuthSession) -> T): T {
        val initial = ensureValidSession(forceRefresh = false)
            ?: throw AuthApiException(401, "session_expired", null, AuthErrorKind.SESSION_EXPIRED)
        return try {
            block(initial)
        } catch (_: UnauthorizedException) {
            val refreshed = ensureValidSession(forceRefresh = true)
                ?: throw AuthApiException(401, "session_expired", null, AuthErrorKind.SESSION_EXPIRED)
            try {
                block(refreshed)
            } catch (_: UnauthorizedException) {
                clearLocalSession()
                throw AuthApiException(401, "session_expired", null, AuthErrorKind.SESSION_EXPIRED)
            }
        }
    }

    private fun clearLocalSession() {
        storage.clear()
        _session.value = null
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 6

        fun isPlausibleEmail(value: String): Boolean {
            val trimmed = value.trim()
            val at = trimmed.indexOf('@')
            if (at <= 0 || at == trimmed.lastIndex) return false
            val domain = trimmed.substring(at + 1)
            return domain.contains('.') && !domain.startsWith('.') && !domain.endsWith('.') && !trimmed.contains(' ')
        }
    }
}
