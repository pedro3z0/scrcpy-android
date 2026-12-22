package app.p3dr0.scrcpyclient.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.connectionHistoryStore: DataStore<Preferences> by preferencesDataStore(name = "connection_history")

/**
 * Represents a saved connection.
 */
@Serializable
data class SavedConnection(
    val name: String,
    val host: String,
    val port: Int,
    val serial: String? = null, // For Shizuku-managed connections
    val lastConnected: Long = System.currentTimeMillis()
)

/**
 * Repository for connection history.
 */
@Singleton
class ConnectionHistoryRepository @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private object Keys {
        val CONNECTIONS = stringPreferencesKey("connections_json")
    }
    
    private val json = Json { ignoreUnknownKeys = true }
    
    /**
     * Flow of saved connections.
     */
    val connections: Flow<List<SavedConnection>> = context.connectionHistoryStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val jsonString = preferences[Keys.CONNECTIONS] ?: "[]"
            parseConnections(jsonString)
        }
    
    /**
     * Adds or updates a connection in history.
     */
    suspend fun saveConnection(connection: SavedConnection) {
        context.connectionHistoryStore.edit { preferences ->
            val existing = parseConnections(preferences[Keys.CONNECTIONS] ?: "[]")
            
            // Remove duplicate and add new
            val updated = existing
                .filter { it.host != connection.host || it.port != connection.port }
                .toMutableList()
                .apply { add(0, connection.copy(lastConnected = System.currentTimeMillis())) }
                .take(10) // Keep max 10 entries
            
            preferences[Keys.CONNECTIONS] = serializeConnections(updated)
        }
    }
    
    /**
     * Removes a connection from history.
     */
    suspend fun removeConnection(host: String, port: Int) {
        context.connectionHistoryStore.edit { preferences ->
            val existing = parseConnections(preferences[Keys.CONNECTIONS] ?: "[]")
            val updated = existing.filter { it.host != host || it.port != port }
            preferences[Keys.CONNECTIONS] = serializeConnections(updated)
        }
    }
    
    /**
     * Clears all connection history.
     */
    suspend fun clearHistory() {
        context.connectionHistoryStore.edit { preferences ->
            preferences[Keys.CONNECTIONS] = "[]"
        }
    }
    
    private fun serializeConnections(connections: List<SavedConnection>): String {
        return json.encodeToString(connections)
    }
    
    private fun parseConnections(jsonString: String): List<SavedConnection> {
        if (jsonString.isEmpty() || jsonString == "[]") return emptyList()
        return try {
            json.decodeFromString<List<SavedConnection>>(jsonString)
        } catch (e: Exception) {
            emptyList()
        }
    }
}

