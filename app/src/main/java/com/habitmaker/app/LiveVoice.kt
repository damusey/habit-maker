package com.habitmaker.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.io.RandomAccessFile
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val MaxClipMs = 15_000
private const val MaxClipBytes = 131_072
private const val VoicePlaybackGainMb = 800

@Composable
internal fun LiveVoiceComposer(
    model: HabitViewModel, group: Group, member: Member, onSent: () -> Unit
) {
    val context = LocalContext.current
    val recording = remember { VoiceRecording(context) }
    val player = remember { VoicePlayer() }
    var draft by remember { mutableStateOf<RecordedVoice?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var elapsed by remember { mutableIntStateOf(0) }
    var playedMs by remember { mutableIntStateOf(0) }
    LaunchedEffect(player.playing) {
        if (player.playing) {
            while (true) {
                playedMs = player.positionMs()
                delay(80)
            }
        } else playedMs = 0
    }

    fun stopRecording() {
        draft = runCatching { recording.finish() }.getOrNull()
        if (draft == null) error = "That recording was too short or could not be saved. Try again."
    }

    fun deleteDraft() {
        player.stop()
        draft = null
        error = null
        elapsed = 0
    }

    fun startRecording() {
        player.stop()
        draft = null
        error = null
        requestId = UUID.randomUUID().toString()
        elapsed = 0
        runCatching { recording.start() }.onFailure { error = "Microphone recording could not start." }
    }

    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording()
        else error = "Allow microphone access to record a voice nudge."
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, recording, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                recording.discard()
                player.stop()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            recording.discard()
            player.close()
        }
    }
    LaunchedEffect(recording.startedAt) {
        val start = recording.startedAt ?: return@LaunchedEffect
        while (true) {
            elapsed = (SystemClock.elapsedRealtime() - start).toInt().coerceAtMost(MaxClipMs)
            if (elapsed >= MaxClipMs) {
                stopRecording()
                break
            }
            delay(60)
        }
    }

    DotCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Voice nudge to ${member.name}", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            Text(group.name)
            Text("Record up to 15 seconds. ${member.name} can save a copy before it expires in 48 hours.")
            val clip = draft
            if (clip == null) {
                Text(voiceDuration(elapsed),
                    style = MaterialTheme.typography.titleLarge)
                DotProgress(
                    progress = { elapsed.toFloat() / MaxClipMs },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                val previewStatus = when {
                    player.playing -> "Playing preview"
                    player.activeId != null -> "Preparing preview…"
                    else -> "Preview ready"
                }
                Text(previewStatus, color = MaterialTheme.colorScheme.primary)
                Text("${voiceDuration(playedMs.coerceAtMost(clip.durationMs), roundUp = false)} / ${voiceDuration(clip.durationMs)}",
                    style = MaterialTheme.typography.titleLarge)
                DotProgress(
                    progress = { (playedMs.toFloat() / clip.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (recording.startedAt != null) {
                DotButton(onClick = ::stopRecording) { Text("Stop recording") }
            } else if (draft == null) {
                DotButton(onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED) startRecording()
                    else requestPermission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Record voice nudge") }
            }
            draft?.let { clip ->
                TextButton(enabled = !model.busy, onClick = {
                    if (player.activeId != null) player.stop()
                    else player.play("draft", VoiceAudio(clip.bytes, Long.MAX_VALUE)) {
                        error = "The recording could not play. Try recording again."
                    }
                }) { Text(if (player.activeId != null) "Stop preview" else "Play preview") }
                TextButton(enabled = !model.busy, onClick = ::deleteDraft) {
                    Text("Delete recording", color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DotOutlinedButton(enabled = !model.busy, onClick = ::startRecording) { Text("Re-record") }
                    DotButton(enabled = !model.busy, onClick = {
                        player.stop()
                        model.sendVoice(requestId, group.id, member.id, clip.durationMs, clip.bytes, onSent)
                    }) { Text("Send") }
                }
            }
            if (model.busy) DotProgress(Modifier.fillMaxWidth())
            (error ?: model.message)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun LiveVoiceInbox(
    model: HabitViewModel, sent: Boolean, sentConfirmed: Boolean, select: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val player = remember { VoicePlayer() }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.close()
        }
    }
    LaunchedEffect(sent) {
        player.stop()
        status = null
        if (model.busy) snapshotFlow { model.busy }.first { !it }
        model.refreshVoice(sent)
    }
    LaunchedEffect(Unit) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    LaunchedEffect(player.activeId) {
        if (player.activeId != null) {
            delay((player.deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            player.stop()
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) {
            model.fetchVoice(id, markPlayed = false) { audio ->
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        check(audio.available)
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { stream ->
                            check(audio.available)
                            stream.write(audio.bytes)
                        }
                    }.isSuccess
                }
                status = if (saved) "Voice nudge saved to your device." else "Couldn't save the voice nudge."
            }
        }
    }

    deleteId?.let { id ->
        DotDialog(
            onDismissRequest = { if (!model.busy) deleteId = null },
            title = { Text("Delete voice nudge?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This removes the nudge from Sent and Received. Any copy already saved to a device stays there.")
                    model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !model.busy, onClick = {
                    player.stop()
                    status = null
                    model.deleteVoice(id) {
                        deleteId = null
                        status = "Voice nudge deleted."
                    }
                }) { Text("Delete for everyone", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(enabled = !model.busy, onClick = { deleteId = null }) { Text("Cancel") }
            }
        )
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        DotChip(selected = !sent, onClick = { select(false) }, label = { Text("Received") })
        DotChip(selected = sent, onClick = { select(true) }, label = { Text("Sent") })
        Spacer(Modifier.weight(1f))
        TextButton(enabled = !model.busy, onClick = { model.refreshVoice(sent) }) { Text("Refresh") }
    }
    if (sentConfirmed && sent) Text("Voice nudge sent", color = MaterialTheme.colorScheme.primary)
    if (model.busy) DotProgress(Modifier.fillMaxWidth())
    model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    status?.let { Text(it) }
    val visible = (if (sent) model.sentVoice else model.inbox).filter { it.deadline > now }
    val loaded = if (sent) model.sentVoiceLoaded else model.inboxLoaded
    if (visible.isEmpty() && loaded && !model.busy) {
        Text(if (sent) "No active sent nudges. Messages expire after 48 hours."
            else "No active voice nudges. Messages expire after 48 hours.")
    }
    visible.forEach { clip ->
        DotCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val name = if (sent) "To ${clip.person}" else clip.person
                Text(if (clip.unread) "$name · New" else name, fontWeight = FontWeight.Bold)
                Text("${clip.group} · ${voiceDuration(clip.durationMs)}")
                val expiry = DateTimeFormatter.ofPattern("d MMM, h:mm a")
                    .format(clip.expiresAt.atZone(ZoneId.systemDefault()))
                Text("Expires $expiry", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (player.activeId == clip.id) {
                        DotTonalButton(onClick = player::stop) { Text("Stop") }
                    } else {
                        DotTonalButton(enabled = !model.busy, onClick = {
                            player.stop()
                            status = null
                            model.fetchVoice(clip.id, markPlayed = !sent) { audio ->
                                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                    player.play(clip.id, audio) { status = "This clip couldn't play." }
                                }
                            }
                        }) { Text("Play") }
                    }
                    if (sent) {
                        TextButton(enabled = !model.busy, onClick = { deleteId = clip.id }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        TextButton(enabled = !model.busy && exportId == null, onClick = {
                            exportId = clip.id
                            export.launch("voice-nudge-${clip.id.take(8)}.m4a")
                        }) { Text("Save to device") }
                    }
                }
            }
        }
    }
}

private fun voiceDuration(ms: Int, roundUp: Boolean = true): String {
    val seconds = (ms + if (roundUp) 999 else 0) / 1000
    return "0:" + seconds.toString().padStart(2, '0')
}

private data class RecordedVoice(val bytes: ByteArray, val durationMs: Int)

private class VoiceRecording(private val context: Context) {
    var startedAt by mutableStateOf<Long?>(null)
        private set
    private var file: RandomAccessFile? = null
    private var recorder: MediaRecorder? = null

    @Suppress("DEPRECATION")
    fun start() {
        val temporary = File.createTempFile("voice-", ".m4a", context.cacheDir)
        var opened: RandomAccessFile? = null
        var mediaRecorder: MediaRecorder? = null
        try {
            val descriptor = RandomAccessFile(temporary, "rw").also { opened = it }
            // Keep the descriptor, but give the draft no on-disk name to outlive the app.
            check(temporary.delete())
            val media = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context)
                else MediaRecorder()).also { mediaRecorder = it }
            media.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(44_100)
                setAudioEncodingBitRate(48_000)
                setMaxDuration(MaxClipMs)
                setOutputFile(descriptor.fd)
                prepare()
                start()
            }
            file = descriptor
            recorder = media
            startedAt = SystemClock.elapsedRealtime()
        } catch (error: Exception) {
            mediaRecorder?.release()
            opened?.close()
            temporary.delete()
            throw error
        }
    }

    fun finish(): RecordedVoice? {
        if (startedAt == null) return null
        val output = file ?: return null
        return try {
            recorder?.let { media ->
                // Android may already have stopped the stream at its configured duration limit.
                runCatching { media.stop() }
                media.release()
                recorder = null
            }
            val size = output.length()
            if (size !in 1L..MaxClipBytes.toLong()) return null
            val metadata = MediaMetadataRetriever()
            val duration = try {
                metadata.setDataSource(output.fd)
                metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull()
            } finally {
                metadata.release()
            } ?: return null
            if (duration < 300) return null
            output.seek(0)
            RecordedVoice(ByteArray(size.toInt()).also { output.readFully(it) }, duration.coerceAtMost(MaxClipMs))
        } finally {
            discard()
        }
    }

    fun discard() {
        startedAt = null
        recorder?.release()
        recorder = null
        file?.close()
        file = null
    }
}

private class VoicePlayer {
    var activeId by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var deadline = Long.MAX_VALUE
        private set
    private var player: MediaPlayer? = null
    private var loudness: LoudnessEnhancer? = null
    private var closed = false

    fun play(id: String, audio: VoiceAudio, failed: () -> Unit) {
        if (closed || !audio.available) return
        stop()
        val media = MediaPlayer()
        player = media
        activeId = id
        deadline = audio.deadline
        runCatching {
            media.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            media.setDataSource(object : MediaDataSource() {
                override fun getSize() = audio.bytes.size.toLong()
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (!audio.available || position < 0 || position >= audio.bytes.size) return -1
                    val count = minOf(size, audio.bytes.size - position.toInt())
                    audio.bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
                    return count
                }
                override fun close() = Unit
            })
            media.setOnPreparedListener {
                if (player === it && audio.available) {
                    applyLoudness(it.audioSessionId)
                    runCatching { it.start() }
                        .onSuccess { playing = true }
                        .onFailure { stop(); failed() }
                } else if (player === it) stop()
            }
            media.setOnCompletionListener { stop() }
            media.setOnErrorListener { _, _, _ -> stop(); failed(); true }
            media.prepareAsync()
        }.onFailure { stop(); failed() }
    }

    fun positionMs(): Int = if (playing) {
        runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
    } else 0

    private fun applyLoudness(sessionId: Int) {
        if (sessionId <= 0) return
        val effect = runCatching { LoudnessEnhancer(sessionId) }.getOrNull() ?: return
        if (runCatching {
                effect.setTargetGain(VoicePlaybackGainMb)
                effect.enabled = true
                effect.enabled
            }.getOrDefault(false)) {
            loudness = effect
        } else {
            effect.release()
        }
    }

    fun stop() {
        playing = false
        loudness?.release()
        loudness = null
        player?.release()
        player = null
        activeId = null
        deadline = Long.MAX_VALUE
    }

    fun close() {
        closed = true
        stop()
    }
}
