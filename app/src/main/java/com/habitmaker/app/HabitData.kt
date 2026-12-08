package com.habitmaker.app

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class Habit(
    val id: String, val name: String, val unit: String, val target: Int,
    val total: Long, val groupId: String?
) {
    val complete get() = total >= target
}

data class ActivityEntry(val name: String, val unit: String, val total: Long)
data class Member(val id: String, val name: String, val activity: List<ActivityEntry>)
data class Group(
    val id: String, val name: String, val timezone: String,
    val inviteCode: String?, val members: List<Member>
)
data class VoiceNudge(
    val id: String, val person: String, val group: String, val durationMs: Int,
    val expiresAt: Instant, val deadline: Long, val unread: Boolean
)

data class VoiceAudio(val bytes: ByteArray, val deadline: Long) {
    val available get() = SystemClock.elapsedRealtime() < deadline
}

data class HistoryDay(val date: LocalDate, val total: Long)
data class HabitHistoryData(val streak: Int, val days: List<HistoryDay>)

data class TodayData(val habits: List<Habit> = emptyList(), val groups: List<Group> = emptyList())

private fun JSONObject.objects(key: String): List<JSONObject> {
    val items = getJSONArray(key)
    return List(items.length()) { items.getJSONObject(it) }
}

private fun JSONObject.optionalText(key: String): String? =
    if (isNull(key)) null else getString(key)

private fun payload(vararg pairs: Pair<String, Any?>) = JSONObject().apply {
    pairs.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
}

private class ApiError(val status: Int, message: String) : Exception(message)

private class SupabaseApi(url: String, private val key: String) {
    private val baseUrl = url.trimEnd('/')
    var accountId: String? = null
        private set
    val configured = baseUrl.startsWith("https://") && key.isNotBlank()
    private var accessToken: String? = null
    private var refreshToken: String? = null

    suspend fun authenticate(email: String, password: String, displayName: String?): Boolean {
        val body = payload("email" to email, "password" to password)
        val endpoint = if (displayName == null) {
            "/auth/v1/token?grant_type=password"
        } else {
            body.put("data", payload("display_name" to displayName))
            "/auth/v1/signup"
        }
        return updateSession(request(endpoint, body) as JSONObject)
    }

    fun clearSession() {
        accessToken = null
        refreshToken = null
        accountId = null
    }

    private fun updateSession(response: JSONObject): Boolean {
        accessToken = response.optionalText("access_token")
        refreshToken = response.optionalText("refresh_token")
        response.optJSONObject("user")?.optionalText("id")?.let { accountId = it }
        return accessToken != null
    }

    suspend fun rpc(name: String, body: JSONObject): Any? {
        val endpoint = "/rest/v1/rpc/$name"
        try {
            return request(endpoint, body, accessToken)
        } catch (error: ApiError) {
            if (error.status != 401) throw error
            val refresh = refreshToken ?: throw error
            val session = request(
                "/auth/v1/token?grant_type=refresh_token",
                payload("refresh_token" to refresh)
            ) as JSONObject
            if (!updateSession(session)) throw error
            return request(endpoint, body, accessToken)
        }
    }

    private suspend fun request(path: String, body: JSONObject, token: String? = null): Any? =
        withContext(Dispatchers.IO) {
            val connection = URI.create(baseUrl + path).toURL().openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 15_000
                connection.doOutput = true
                connection.setRequestProperty("apikey", key)
                connection.setRequestProperty("Content-Type", "application/json")
                token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val success = status in 200..299
                val stream = if (success) connection.inputStream else connection.errorStream
                val value = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (!success) {
                    val detail = runCatching { JSONObject(value) }.getOrNull()
                    val message = listOf("message", "msg", "error_description")
                        .firstNotNullOfOrNull { detail?.optionalText(it)?.takeIf(String::isNotBlank) }
                    throw ApiError(status, message ?: "Supabase request failed ($status).")
                }
                value.takeIf(String::isNotBlank)?.let { JSONTokener(it).nextValue() }
            } finally {
                connection.disconnect()
            }
        }
}

class HabitViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = application.getSharedPreferences("backend", Context.MODE_PRIVATE)
    private var api by mutableStateOf(
        SupabaseApi(
            settings.getString("url", null) ?: BuildConfig.SUPABASE_URL,
            settings.getString("key", null) ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY
        )
    )
    val configured get() = api.configured

    fun connect(projectUrl: String, publishableKey: String) {
        val url = projectUrl.trim().trimEnd('/')
        val key = publishableKey.trim()
        if (!Regex("https://[a-z0-9-]+\\.supabase\\.co").matches(url)) {
            message = "Enter the HTTPS project URL from the Supabase Connect dialog."
            return
        }
        if (!Regex("sb_publishable_[A-Za-z0-9_-]+").matches(key)) {
            message = "Enter the project’s publishable key. It starts with sb_publishable_."
            return
        }
        settings.edit().putString("url", url).putString("key", key).apply()
        message = null
        api = SupabaseApi(url, key)
    }

    fun resetConnection() {
        if (busy || signedIn || BuildConfig.SUPABASE_URL.isNotBlank()) return
        settings.edit().clear().apply()
        message = null
        api = SupabaseApi("", "")
    }
    val accountId get() = api.accountId
    var inbox by mutableStateOf<List<VoiceNudge>>(emptyList())
        private set
    var inboxLoaded by mutableStateOf(false)
        private set
    var sentVoice by mutableStateOf<List<VoiceNudge>>(emptyList())
        private set
    var sentVoiceLoaded by mutableStateOf(false)
        private set
    var history by mutableStateOf<Map<String, HabitHistoryData>>(emptyMap())
        private set
    var historyMessage by mutableStateOf<String?>(null)
        private set

    var signedIn by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var data by mutableStateOf(TodayData())
        private set
    var selectedGroupId by mutableStateOf<String?>(null)
        private set

    fun selectGroup(id: String) {
        selectedGroupId = id
    }

    fun authenticate(email: String, password: String, displayName: String?) = runRequest {
        signedIn = api.authenticate(email.trim(), password, displayName?.trim())
        if (signedIn) fetchToday()
        else message = "Check your email to confirm your account, then sign in."
    }

    fun signOut() {
        if (busy) return
        api.clearSession()
        signedIn = false
        loaded = false
        data = TodayData()
        history = emptyMap()
        historyMessage = null
        inbox = emptyList()
        inboxLoaded = false
        sentVoice = emptyList()
        sentVoiceLoaded = false
        selectedGroupId = null
        message = null
    }

    fun refresh() = runRequest { fetchToday() }

    fun createGroup(id: String, name: String, done: () -> Unit) = runRequest {
        api.rpc("hm_create_group", payload("p_id" to id, "p_name" to name, "p_timezone" to timezone()))
        selectedGroupId = id
        done()
        fetchToday()
    }

    fun joinGroup(code: String, done: () -> Unit) = runRequest {
        selectedGroupId = api.rpc("hm_join_group", payload("p_code" to code)) as String
        done()
        fetchToday()
    }

    fun createHabit(
        id: String, name: String, unit: String, target: Int, groupId: String?, done: () -> Unit
    ) = runRequest {
        api.rpc("hm_create_habit", payload(
            "p_id" to id, "p_name" to name, "p_unit" to unit,
            "p_target" to target, "p_group_id" to groupId
        ))
        done()
        fetchToday()
    }

    fun log(habit: Habit, amount: Int, id: String = UUID.randomUUID().toString(), done: () -> Unit = {}) =
        runRequest {
            api.rpc("hm_log", payload(
                "p_id" to id, "p_habit_id" to habit.id, "p_amount" to amount, "p_timezone" to timezone()
            ))
            done()
            fetchToday()
        }

    fun sendVoice(
        requestId: String, groupId: String, recipientId: String, durationMs: Int,
        audio: ByteArray, sent: () -> Unit
    ) = runRequest {
        api.rpc("hm_voice_send", payload(
            "p_id" to requestId, "p_group_id" to groupId, "p_recipient_id" to recipientId,
            "p_duration_ms" to durationMs, "p_audio" to Base64.encodeToString(audio, Base64.NO_WRAP)
        ))
        sent()
    }

    fun refreshVoice(sent: Boolean) = runRequest {
        val requestedAt = SystemClock.elapsedRealtime()
        val response = api.rpc(if (sent) "hm_voice_sent" else "hm_voice_inbox", JSONObject()) as JSONArray
        val clips = List(response.length()) { index ->
            val item = response.getJSONObject(index)
            VoiceNudge(item.getString("id"), item.getString(if (sent) "recipient" else "sender"),
                item.getString("group"), item.getInt("duration_ms"), Instant.parse(item.getString("expires_at")),
                requestedAt + item.getLong("remaining_ms"), item.getBoolean("unread"))
        }
        if (sent) {
            sentVoice = clips
            sentVoiceLoaded = true
        } else {
            inbox = clips
            inboxLoaded = true
        }
    }

    fun deleteVoice(id: String, deleted: () -> Unit) = runRequest {
        api.rpc("hm_voice_delete", payload("p_id" to id))
        sentVoice = sentVoice.filterNot { it.id == id }
        deleted()
    }

    fun fetchVoice(id: String, markPlayed: Boolean, use: suspend (VoiceAudio) -> Unit) = runRequest {
        val requestedAt = SystemClock.elapsedRealtime()
        val response = api.rpc("hm_voice_audio", payload(
            "p_id" to id, "p_mark_played" to markPlayed
        )) as JSONObject
        val audio = VoiceAudio(
            Base64.decode(response.getString("audio"), Base64.DEFAULT),
            requestedAt + response.getLong("remaining_ms")
        )
        if (!audio.available) throw ApiError(410, "This voice nudge expired.")
        if (markPlayed) inbox = inbox.map { if (it.id == id) it.copy(unread = false) else it }
        use(audio)
    }

    private fun timezone() = ZoneId.systemDefault().id

    private suspend fun fetchToday() {
        val json = api.rpc("hm_today", payload("p_timezone" to timezone())) as JSONObject
        data = TodayData(
            habits = json.objects("habits").map {
                Habit(it.getString("id"), it.getString("name"), it.getString("unit"),
                    it.getInt("target"), it.getLong("total"), it.optionalText("group_id"))
            },
            groups = json.objects("groups").map { group ->
                Group(group.getString("id"), group.getString("name"), group.getString("timezone"),
                    group.optionalText("invite_code"), group.objects("members").map { member ->
                        Member(member.getString("id"), member.getString("name"), member.objects("activity").map {
                            ActivityEntry(it.getString("name"), it.getString("unit"), it.getLong("total"))
                        })
                    })
            }
        )
        if (data.groups.none { it.id == selectedGroupId }) selectedGroupId = data.groups.firstOrNull()?.id
        if (data.habits.isEmpty()) {
            history = emptyMap()
            historyMessage = null
        } else {
            fetchHistory()
        }
        loaded = true
    }

    private suspend fun fetchHistory() {
        try {
            val result = api.rpc("hm_habit_history", payload("p_timezone" to timezone())) as JSONArray
            history = List(result.length()) { result.getJSONObject(it) }.associate { habit ->
                habit.getString("id") to HabitHistoryData(habit.getInt("streak"),
                    habit.objects("days").map { day ->
                        HistoryDay(LocalDate.parse(day.getString("date")), day.getLong("total"))
                    })
            }
            historyMessage = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiError) {
            history = emptyMap()
            historyMessage = if (error.status == 404) {
                "Apply the habit history migration in Supabase, then refresh."
            } else "Habit history couldn't load. Refresh to try again."
        } catch (error: Exception) {
            history = emptyMap()
            historyMessage = "Habit history couldn't load. Refresh to try again."
        }
    }

    private fun runRequest(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiError) {
                message = error.message
            } catch (error: java.io.IOException) {
                message = "Couldn't reach Supabase. Check your connection and retry."
            } catch (error: Exception) {
                message = "Couldn't read the server response. Refresh and try again."
            } finally {
                busy = false
            }
        }
    }
}
