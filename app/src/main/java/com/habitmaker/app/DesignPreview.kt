package com.habitmaker.app

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay

private val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
private val Carbon: Color @Composable get() = MaterialTheme.colorScheme.background
private val Border: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val Ash: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private const val InviteCode = "SUN482"
private const val InviteLink = "habitmaker://preview/join/SUN482"

private enum class Day { Done, Partial, Missed, Rest }

private data class DemoHabit(
    val title: String,
    val unit: String,
    val target: Int,
    val streak: Int,
    val symbol: String,
    val week: List<Day>
)

private val demoHabits = listOf(
    DemoHabit("Read a novel", "pages", 20, 4, "▤",
        listOf(Day.Missed, Day.Rest, Day.Done, Day.Done, Day.Done, Day.Done, Day.Partial)),
    DemoHabit("Plank", "sec", 45, 3, "⏱",
        listOf(Day.Missed, Day.Done, Day.Rest, Day.Missed, Day.Done, Day.Done, Day.Done)),
    DemoHabit("Evening walk", "min", 20, 2, "↗",
        listOf(Day.Rest, Day.Done, Day.Rest, Day.Missed, Day.Rest, Day.Done, Day.Done))
)

@Composable
internal fun DesignPreview(inviteOpened: Boolean, onInviteHandled: () -> Unit, onExit: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf("Today") }
    var overlay by rememberSaveable { mutableStateOf("") }
    var habitIndex by rememberSaveable { mutableIntStateOf(0) }
    var reading by rememberSaveable { mutableIntStateOf(8) }
    var plank by rememberSaveable { mutableIntStateOf(45) }
    var walking by rememberSaveable { mutableIntStateOf(20) }
    var unread by rememberSaveable { mutableStateOf(true) }
    var joined by rememberSaveable { mutableStateOf(false) }
    var joinCode by rememberSaveable { mutableStateOf("") }
    var recipient by rememberSaveable { mutableStateOf("") }
    var pulse by remember { mutableIntStateOf(3) }
    val snackbar = remember { SnackbarHostState() }
    val totals = listOf(reading, plank, walking)
    val done = demoHabits.indices.count { totals[it] >= demoHabits[it].target }
    val activeMembers = if (reading > 8) 3 else 2
    val groupSize = if (joined) 4 else 3

    LaunchedEffect(inviteOpened) {
        if (inviteOpened) {
            joinCode = InviteCode
            overlay = "join"
            onInviteHandled()
        }
    }
    LaunchedEffect(done) {
        if (done == 3 && pulse < 3) {
            for (step in 1..3) {
                pulse = step
                delay(100)
            }
        }
    }

    fun openGroup() {
        screen = "Groups"
    }

    val back = { overlay = "" }
    BackHandler(overlay.isNotEmpty() || screen != "Today") {
        if (overlay.isNotEmpty()) back() else screen = "Today"
    }

    val habit = demoHabits[habitIndex]
    when (overlay) {
        "loader" -> {
            val systemDark = isSystemInDarkTheme()
            var overrideDark by rememberSaveable { mutableStateOf<Boolean?>(null) }
            val dark = overrideDark ?: systemDark
            LoadingScreen("Loading group…", darkTheme = dark) {
                val colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
                Row {
                    TextButton(onClick = back, colors = colors) { Text("‹ Back") }
                    TextButton(onClick = { overrideDark = !dark }, colors = colors) {
                        Text(if (dark) "Light preview" else "Dark preview")
                    }
                }
            }
            return
        }
        "history" -> {
            PreviewPage("Habit history", back) {
                HabitHistory(habit, totals[habitIndex]) { overlay = "log" }
            }
            return
        }
        "invite" -> {
            PreviewPage("Invite", back) { InviteCard("The Sunday Club", InviteCode, InviteLink, demo = true) }
            return
        }
        "nudge" -> {
            PreviewPage("Voice nudge", back) { NudgePreview(recipient) }
            return
        }
        "completion" -> {
            PreviewPage("Today", back) { DayCompletePreview() }
            return
        }
    }

    Scaffold(
        modifier = Modifier.ambientGradient(isSystemInDarkTheme()),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("HABIT MAKER", color = Ash,
                    fontSize = 12.sp, letterSpacing = 2.sp)
                Row {
                    TextButton(onClick = { screen = "Voice inbox"; unread = false }) {
                        Text(if (unread) "Voice inbox •" else "Voice inbox")
                    }
                    TextButton(onClick = { overlay = "options" }) { Text("⋮", fontSize = 22.sp,
                        modifier = Modifier.semantics { contentDescription = "Preview options" }) }
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { screen = "Today" }) {
                        Text("Today", color = if (screen == "Today") Accent else Ash)
                    }
                    TextButton(onClick = ::openGroup) {
                        Text("Groups", color = if (screen == "Groups") Accent else Ash)
                    }
                }
            }
        }
    ) { padding ->
        key(screen) {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    screen == "Today" -> {
                        PreviewTitle("Today")
                        Panel {
                            Text(if (done == 3) "All done today" else "$done of 3 complete",
                                fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(3) { index ->
                                    val filled = index < if (done == 3) pulse else done
                                    DotTrack(if (filled) 1f else 0f, Modifier.weight(1f))
                                }
                            }
                        }
                        Section("Due today")
                        demoHabits.forEachIndexed { index, habit ->
                            val total = totals[index]
                            HabitRow(habit, total,
                                { habitIndex = index; overlay = "history" },
                                { habitIndex = index; overlay = "log" })
                        }
                        Section("Upcoming")
                        Panel {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Stretch")
                                Text("Tomorrow", color = Ash)
                            }
                        }
                        TextButton(onClick = ::openGroup) { Text("The Sunday Club  →") }
                        Panel {
                            MemberRow("Mira", "Read 12 pages") { recipient = "Mira"; overlay = "nudge" }
                            DotDivider(color = Border)
                            MemberRow("Dev", "Plank · 45 sec") { recipient = "Dev"; overlay = "nudge" }
                        }
                    }
                    screen == "Groups" -> {
                        PreviewTitle("The Sunday Club")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("$groupSize members", color = Ash)
                            DotOutlinedButton(onClick = { overlay = "invite" }) { Text("▦  Invite") }
                        }
                        Panel {
                            Text("$activeMembers of $groupSize checked in",
                                fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Mira", "Dev", "Akhil").forEach { Initial(it) }
                                if (joined) Initial("You")
                            }
                        }
                        Section("Today’s activity")
                        Panel {
                            MemberRow("Mira", "Read 12 pages") { recipient = "Mira"; overlay = "nudge" }
                            DotDivider(color = Border)
                            MemberRow("Dev", "Plank · 45 sec") { recipient = "Dev"; overlay = "nudge" }
                            if (reading > 8) {
                                DotDivider(color = Border)
                                MemberRow("You", "Read ${reading - 8} pages")
                            }
                        }
                        Section("Shared habits")
                        Panel {
                            Text("Read a novel", fontWeight = FontWeight.Bold)
                            Text(if (reading >= 20) "3 finished today · Mira, Akhil and you"
                                else "2 finished today · Mira and Akhil", color = Ash)
                            TextButton(onClick = { overlay = "celebrate" }) { Text("Replay celebration") }
                        }
                        TextButton(onClick = { joinCode = ""; overlay = "join" }) { Text("Join with a code") }
                    }
                    else -> {
                        PreviewTitle("Voice inbox")
                        VoiceInbox(snackbar)
                    }
                }
            }
        }
    }

    when (overlay) {
        "options" -> PreviewDialog("Design preview", back) {
            TextButton(onClick = { habitIndex = 0; overlay = "history" }) { Text("Habit history") }
            TextButton(onClick = { overlay = "invite" }) { Text("Group invite") }
            TextButton(onClick = { overlay = ""; screen = "Voice inbox"; unread = false }) {
                Text("Voice inbox")
            }
            TextButton(onClick = { recipient = "Dev"; overlay = "nudge" }) { Text("Voice nudge") }
            TextButton(onClick = { overlay = "completion" }) { Text("Day completed") }
            TextButton(onClick = { overlay = "loader" }) { Text("Preview loading animation") }
            DotDivider(color = Border)
            TextButton(onClick = onExit) { Text("Open live app") }
        }
        "log" -> PreviewAmount(habit, { overlay = "" }) { amount ->
            if (done == 2 && totals[habitIndex] + amount >= habit.target &&
                ValueAnimator.areAnimatorsEnabled()) pulse = 0
            when (habitIndex) {
                0 -> reading = (reading + amount).coerceAtMost(100_000)
                1 -> plank = (plank + amount).coerceAtMost(100_000)
                else -> walking = (walking + amount).coerceAtMost(100_000)
            }
            overlay = ""
        }
        "join" -> {
            PreviewDialog("Join The Sunday Club", { overlay = "" }) {
                Text("Try the group invite with code $InviteCode.", color = Ash)
                DotField(joinCode, { joinCode = it.take(12) }, label = { Text("Invite code") },
                    singleLine = true)
                DotButton(enabled = joinCode.trim().equals(InviteCode, true), onClick = {
                    joined = true
                    screen = "Groups"
                    overlay = ""
                }) { Text("Join group") }
            }
        }
        "celebrate" -> {
            var connected by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { if (ValueAnimator.areAnimatorsEnabled()) delay(180); connected = true }
            PreviewDialog(if (reading >= 20) "You, Mira and Akhil read today"
                else "Mira and Akhil both read today", { overlay = "" }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Initial("Mira")
                    Text(if (connected) "✦" else "·", color = Accent, fontSize = 28.sp)
                    Initial("Akhil")
                    if (reading >= 20) Initial("You")
                }
            }
        }
    }
}

@Composable
private fun PreviewTitle(text: String) {
    Text(text, fontSize = 36.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    DotCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content)
    }
}

@Composable
private fun Initial(name: String) {
    val index = listOf("Mira", "Dev", "Akhil", "You").indexOf(name)
    if (index < 0) {
        Box(Modifier.size(38.dp).background(Border, CircleShape), contentAlignment = Alignment.Center) {
            Text(name.take(1), fontWeight = FontWeight.SemiBold)
        }
        return
    }
    val portraits = ImageBitmap.imageResource(R.drawable.demo_portraits)
    Canvas(Modifier.size(42.dp).clip(CircleShape).background(Border)) {
        val width = portraits.width / 2
        val height = portraits.height / 2
        drawImage(portraits,
            srcOffset = IntOffset(index % 2 * width, index / 2 * height),
            srcSize = IntSize(width, height),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Medium)
    }
}

@Composable
private fun MemberRow(name: String, detail: String, onNudge: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Initial(name)
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Bold)
            Text(detail, color = Ash, style = MaterialTheme.typography.bodySmall)
        }
        if (onNudge != null) {
            IconButton(onClick = onNudge, modifier = Modifier.semantics {
                contentDescription = "Send voice nudge to $name"
            }) { DotNudgeIcon() }
        }
    }
}

private fun currentWeek(habit: DemoHabit, total: Int): List<Day> =
    habit.week.dropLast(1) + if (total >= habit.target) Day.Done else Day.Partial

@Composable
private fun HabitRow(habit: DemoHabit, total: Int, onHistory: () -> Unit, onLog: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(habit.symbol, color = Accent, fontSize = 22.sp)
            Column(Modifier.weight(1f).clickable(onClick = onHistory),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(habit.title, fontWeight = FontWeight.Bold)
                Text("$total / ${habit.target} ${habit.unit} · ${habit.streak}-day streak",
                    color = Ash, style = MaterialTheme.typography.bodySmall)
                DayStrip(currentWeek(habit, total))
            }
            if (total < habit.target) DotButton(onClick = onLog) { Text("Check in") }
            else Text("Done", color = Accent, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun DayStrip(days: List<Day>, vertical: Boolean = false) {
    val border = Border
    val carbon = Carbon
    val gold = Accent
    val cells: @Composable () -> Unit = {
        days.forEach { day ->
            Canvas(Modifier.size(if (vertical) 20.dp else 12.dp).semantics {
                contentDescription = day.name
            }) {
                drawRect(if (day == Day.Done) gold else border)
                when (day) {
                    Day.Partial -> drawRect(gold, size = Size(size.width / 2, size.height))
                    Day.Missed -> drawRect(carbon, Offset(1.dp.toPx(), 1.dp.toPx()),
                        Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()))
                    else -> Unit
                }
            }
        }
    }
    if (vertical) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { cells() }
    else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { cells() }
}

@Composable
private fun PreviewDialog(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DotDialog(
        onDismissRequest = dismiss, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content)
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Close") } }
    )
}

@Composable
private fun PreviewAmount(habit: DemoHabit, dismiss: () -> Unit, submit: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val amount = text.toIntOrNull()
    PreviewDialog(habit.title, dismiss) {
        DotField(text, { text = it.filter(Char::isDigit).take(4) }, label = { Text("Add ${habit.unit}") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        Text(if (habit == demoHabits[0]) "Shared with The Sunday Club" else "Only you", color = Ash)
        DotButton(enabled = amount != null && amount > 0, onClick = { amount?.let(submit) }) {
            Text("Save check-in")
        }
    }
}

@Composable
internal fun InviteCard(groupName: String, code: String, link: String, demo: Boolean = false) {
    val context = LocalContext.current
    val matrix = remember(link) { QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0) }
    var copied by remember { mutableStateOf(false) }
    DotCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PreviewTitle("Invite to $groupName")
        Canvas(Modifier.size(220.dp).align(Alignment.CenterHorizontally).semantics {
            contentDescription = "QR code for the group invite link"
        }) {
            drawRect(Color.White)
            val cell = size.width / matrix.width
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, y]) drawRect(Color.Black,
                        Offset(x * cell, y * cell), Size(cell + 0.2f, cell + 0.2f))
                }
            }
        }
        Text(link, color = Ash, fontSize = 13.sp)
        DotButton(modifier = Modifier.fillMaxWidth(),
            onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Habit Maker invite", link))
                copied = true
            }) { Text(if (copied) "Copied" else "Copy link") }
            DotOutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Join $groupName on Habit Maker.\n$link\nInvite code: $code")
                }
                context.startActivity(Intent.createChooser(intent, "Share group invite"))
            }) { Text("Share link") }
        Text(if (demo) "Demo invite code" else "Invite code", color = Ash)
        Text(code, color = Ash, fontSize = 14.sp)
        }
    }
}

@Composable
private fun VoiceInbox(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    val player = remember { MediaPlayer.create(context, R.raw.demo_nudge) }
    DisposableEffect(player) {
        player?.setOnCompletionListener { playing = false }
        onDispose { player?.release() }
    }
    LaunchedEffect(exportStatus) {
        exportStatus?.let { snackbar.showSnackbar(it); exportStatus = null }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) {
            exportStatus = runCatching {
                val out = checkNotNull(context.contentResolver.openOutputStream(uri))
                out.use { context.resources.openRawResource(R.raw.demo_nudge).use { input -> input.copyTo(it) } }
                "Voice message saved"
            }.getOrElse { "Could not save the voice message" }
        }
    }
    Panel {
        MemberRow("Mira", "Reading encouragement")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DotButton(enabled = player != null, onClick = {
                if (playing) player?.pause() else player?.start()
                playing = !playing
            }) { Text(if (playing) "Pause" else "Play") }
            Text("▁▃▅▂▆▃▇▅▂▅▃", color = Accent)
        }
        Text("Sample clip · Expires in 1 day", color = Ash)
        TextButton(onClick = { export.launch("mira-voice-nudge.wav") }) { Text("Save to device") }
    }
}

@Composable
private fun NudgePreview(recipient: String) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    Panel {
        PreviewTitle("Voice nudge to $recipient")
        Text(if (step == 2) "Demo nudge sent" else "Try sending a sample voice nudge.", color = Ash)
        when (step) {
            0 -> DotButton(onClick = { step = 1 }) { Text("Use sample clip") }
            1 -> {
                Text("▁▃▅▂▆▃▇▅▂▅▃", color = Accent)
                DotButton(onClick = { step = 2 }) { Text("Send demo nudge") }
            }
        }
    }
}


@Composable
internal fun PreviewPage(label: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().ambientGradient(isSystemInDarkTheme()).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = back) { Text("‹ Back") }
        Text(label, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun HabitHistory(habit: DemoHabit, total: Int, log: () -> Unit) {
    val history = listOf(
        listOf(Day.Done, Day.Rest, Day.Missed, Day.Done, Day.Rest, Day.Done, Day.Done),
        listOf(Day.Partial, Day.Done, Day.Rest, Day.Done, Day.Missed, Day.Rest, Day.Done),
        listOf(Day.Rest, Day.Done, Day.Partial, Day.Done, Day.Missed, Day.Rest, Day.Missed),
        currentWeek(habit, total)
    )
    Panel {
        PreviewTitle(habit.title)
        Text("${habit.streak}-day streak", color = Accent, fontWeight = FontWeight.Bold)
        Text("$total / ${habit.target} ${habit.unit}", color = Ash)
        DotProgress(progress = { (total.toFloat() / habit.target).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth())
        DotDivider(color = Border)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (index in 0..6) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(listOf("M", "T", "W", "T", "F", "S", "S")[index], color = Ash)
                    DayStrip(history.map { it[index] }, vertical = true)
                }
            }
        }
        Text("Done · Partial · Missed · Rest", color = Ash)
    }
    if (total < habit.target) DotButton(onClick = log, modifier = Modifier.fillMaxWidth()) { Text("Check in") }
}

@Composable
private fun DayCompletePreview() {
    var lit by remember { mutableIntStateOf(if (ValueAnimator.areAnimatorsEnabled()) 0 else 3) }
    LaunchedEffect(Unit) {
        if (ValueAnimator.areAnimatorsEnabled()) repeat(3) { delay(130); lit++ }
    }
    Panel {
        PreviewTitle("All done today")
        Text("3 of 3 complete", color = Ash)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("Read", "Plank", "Walk").forEachIndexed { i, name ->
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val colors = MaterialTheme.colorScheme
                    val active = i < lit
                    Box(
                        Modifier.size(40.dp)
                            .background(if (active) colors.primary else colors.surfaceVariant, CircleShape)
                            .dottedOutline(if (active) colors.onPrimary else colors.outline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✓", color = if (active) colors.onPrimary else colors.onSurfaceVariant)
                    }
                    Text(name)
                }
            }
        }
    }
}
