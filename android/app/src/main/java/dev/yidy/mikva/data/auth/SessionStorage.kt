package dev.yidy.mikva.data.auth

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface SessionStorage {
    fun load(): AuthSession?
    fun save(session: AuthSession)
    fun clear()
}

class MemorySessionStorage(initial: AuthSession? = null) : SessionStorage {
    @Volatile
    private var current: AuthSession? = initial

    override fun load(): AuthSession? = current

    override fun save(session: AuthSession) {
        current = session
    }

    override fun clear() {
        current = null
    }
}

/**
 * Persists the Supabase auth session in app-private storage (intended to be initialized with
 * `context.noBackupFilesDir` so tokens stay private to the app UID and are excluded from cloud backups).
 */
class FileSessionStorage(private val dir: File) : SessionStorage {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val file: File = File(dir, "mikva_auth_session.json")

    @Synchronized
    override fun load(): AuthSession? {
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<AuthSession>(file.readText()) }.getOrNull()
    }

    @Synchronized
    override fun save(session: AuthSession) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(session))
            restrictPermissions(tmp)
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
            restrictPermissions(file)
        }
    }

    @Synchronized
    override fun clear() {
        runCatching {
            if (file.exists()) file.delete()
            val tmp = File(dir, "${file.name}.tmp")
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun restrictPermissions(target: File) {
        runCatching {
            target.setReadable(false, false)
            target.setReadable(true, true)
            target.setWritable(false, false)
            target.setWritable(true, true)
        }
    }
}
