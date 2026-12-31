package io.github.treefinderer.weather.data

import android.content.Context
import androidx.core.content.edit
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.exception.NoSessionFoundException
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Keeps the session as one JSON text. [read] and [write] do the storage; writing null removes it. */
internal class SessionStore(
    private val read: suspend () -> String?,
    private val write: suspend (String?) -> Unit,
) : SessionManager {
    // The defaults include the expiry time, which is worked out when the session arrives.
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    override suspend fun saveSession(session: UserSession) = write(json.encodeToString(UserSession.serializer(), session))

    override suspend fun loadSession(): UserSession =
        json.decodeFromString(UserSession.serializer(), read() ?: throw NoSessionFoundException())

    override suspend fun deleteSession() = write(null)

    companion object {
        /** App-private storage, left out of backups by the manifest. */
        fun inPreferences(context: Context): SessionStore {
            val preferences by lazy { context.getSharedPreferences("session", Context.MODE_PRIVATE) }
            return SessionStore(
                read = { withContext(Dispatchers.IO) { preferences.getString("session", null) } },
                // commit, so a session is on disk before the app goes on: a refresh token works only once.
                write = { text -> withContext(Dispatchers.IO) { preferences.edit(commit = true) { putString("session", text) } } },
            )
        }
    }
}
