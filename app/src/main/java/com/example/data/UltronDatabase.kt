package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.ui.theme.UltronAccent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ultronDataStore: DataStore<Preferences> by preferencesDataStore(name = "ultron_prefs")

@Dao
interface UltronDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("SELECT * FROM memory_facts ORDER BY timestamp DESC")
    fun observeMemories(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts ORDER BY timestamp DESC LIMIT 20")
    suspend fun getRecentMemories(): List<MemoryFactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(fact: MemoryFactEntity): Long

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun deleteMemory(id: Long)

    @Query("DELETE FROM memory_facts WHERE LOWER(fact) LIKE '%' || LOWER(:query) || '%'")
    suspend fun deleteMemoriesMatching(query: String): Int

    @Query("SELECT * FROM reminders ORDER BY isDone ASC, timestamp DESC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE isDone = 0 ORDER BY timestamp DESC")
    suspend fun getActiveReminders(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Query("UPDATE reminders SET isDone = :done WHERE id = :id")
    suspend fun setReminderDone(id: Long, done: Boolean)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: Long)

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 120")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogs()
}

@Database(
    entities = [
        ChatMessageEntity::class,
        MemoryFactEntity::class,
        ReminderEntity::class,
        AuditLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class UltronDatabase : RoomDatabase() {
    abstract fun ultronDao(): UltronDao

    companion object {
        @Volatile
        private var INSTANCE: UltronDatabase? = null

        fun getInstance(context: Context): UltronDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UltronDatabase::class.java,
                    "open_ultron.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class UltronRepository(
    private val context: Context,
    private val dao: UltronDao
) {
    private object Keys {
        val ACCENT = stringPreferencesKey("accent")
        val ORB_STYLE = stringPreferencesKey("orb_style")
        val REPLY_STYLE = stringPreferencesKey("reply_style")
        val CALL_ME = stringPreferencesKey("call_me")
        val CREATOR_NAME = stringPreferencesKey("creator_name")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val VOICE_RATE = floatPreferencesKey("voice_rate")
        val PRIVACY_SHIELD = booleanPreferencesKey("privacy_shield")
        val BARGE_IN = booleanPreferencesKey("barge_in")
    }

    val messages: Flow<List<ChatMessageEntity>> = dao.observeMessages()
    val memories: Flow<List<MemoryFactEntity>> = dao.observeMemories()
    val reminders: Flow<List<ReminderEntity>> = dao.observeReminders()
    val auditLogs: Flow<List<AuditLogEntity>> = dao.observeAuditLogs()

    val settings: Flow<UltronSettings> = context.ultronDataStore.data.map { prefs ->
        UltronSettings(
            accent = UltronAccent.fromKey(prefs[Keys.ACCENT]),
            orbStyle = OrbStyle.fromKey(prefs[Keys.ORB_STYLE]),
            replyStyle = ReplyStyle.fromKey(prefs[Keys.REPLY_STYLE]),
            callMe = prefs[Keys.CALL_ME] ?: "sir",
            creatorName = prefs[Keys.CREATOR_NAME] ?: "",
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en-US",
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            voicePitch = prefs[Keys.VOICE_PITCH] ?: 0.84f,
            voiceRate = prefs[Keys.VOICE_RATE] ?: 1.05f,
            privacyShieldEnabled = prefs[Keys.PRIVACY_SHIELD] ?: true,
            bargeInEnabled = prefs[Keys.BARGE_IN] ?: true
        )
    }

    suspend fun updateSettings(transform: (UltronSettings) -> UltronSettings) {
        context.ultronDataStore.edit { prefs ->
            val current = UltronSettings(
                accent = UltronAccent.fromKey(prefs[Keys.ACCENT]),
                orbStyle = OrbStyle.fromKey(prefs[Keys.ORB_STYLE]),
                replyStyle = ReplyStyle.fromKey(prefs[Keys.REPLY_STYLE]),
                callMe = prefs[Keys.CALL_ME] ?: "sir",
                creatorName = prefs[Keys.CREATOR_NAME] ?: "",
                languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en-US",
                autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
                voicePitch = prefs[Keys.VOICE_PITCH] ?: 0.84f,
                voiceRate = prefs[Keys.VOICE_RATE] ?: 1.05f,
                privacyShieldEnabled = prefs[Keys.PRIVACY_SHIELD] ?: true,
                bargeInEnabled = prefs[Keys.BARGE_IN] ?: true
            )
            val updated = transform(current)
            prefs[Keys.ACCENT] = updated.accent.name
            prefs[Keys.ORB_STYLE] = updated.orbStyle.name
            prefs[Keys.REPLY_STYLE] = updated.replyStyle.name
            prefs[Keys.CALL_ME] = updated.callMe
            prefs[Keys.CREATOR_NAME] = updated.creatorName
            prefs[Keys.LANGUAGE_TAG] = updated.languageTag
            prefs[Keys.AUTO_SPEAK] = updated.autoSpeak
            prefs[Keys.VOICE_PITCH] = updated.voicePitch
            prefs[Keys.VOICE_RATE] = updated.voiceRate
            prefs[Keys.PRIVACY_SHIELD] = updated.privacyShieldEnabled
            prefs[Keys.BARGE_IN] = updated.bargeInEnabled
        }
    }

    suspend fun addMessage(message: ChatMessageEntity) = dao.insertMessage(message)
    suspend fun clearMessages() = dao.clearMessages()

    suspend fun getRecentMemories(): List<MemoryFactEntity> = dao.getRecentMemories()
    suspend fun addMemory(fact: String, category: String = "Personal") =
        dao.insertMemory(MemoryFactEntity(fact = fact.trim(), category = category))

    suspend fun deleteMemory(id: Long) = dao.deleteMemory(id)
    suspend fun forgetMatching(query: String): Int = dao.deleteMemoriesMatching(query)

    suspend fun getActiveReminders(): List<ReminderEntity> = dao.getActiveReminders()
    suspend fun addReminder(title: String, dueLabel: String = "Today") =
        dao.insertReminder(ReminderEntity(title = title.trim(), dueLabel = dueLabel))

    suspend fun toggleReminder(id: Long, isDone: Boolean) = dao.setReminderDone(id, isDone)
    suspend fun deleteReminder(id: Long) = dao.deleteReminder(id)

    suspend fun logAction(channel: String, tool: String, summary: String, outcome: String) {
        dao.insertAuditLog(
            AuditLogEntity(
                channel = channel,
                tool = tool,
                summary = summary.take(240),
                outcome = outcome
            )
        )
    }

    suspend fun clearAuditLogs() = dao.clearAuditLogs()
}
