package com.habitmaker.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.UUID

private val AvatarColors = listOf(
    Color(0xFFFFCAB7) to Color(0xFF4B2A24),
    Color(0xFFA7DDFF) to Color(0xFF253B49),
    Color(0xFFFFCB9D) to Color(0xFF4C3628),
    Color(0xFFE1C7FF) to Color(0xFF40324D)
)
private val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
private val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

class MainActivity : ComponentActivity() {
    private var previewInvite by mutableStateOf(false)
    private var liveInvite by mutableStateOf<String?>(null)

    private fun openInvite(intent: Intent) {
        val uri = intent.data
        previewInvite = uri?.scheme == "habitmaker" && uri.host == "preview" &&
            uri.path == "/join/SUN482"
        if (uri?.scheme == "habitmaker" && uri.host == "invite" && uri.pathSegments.size == 2 &&
            uri.pathSegments[0] == "join") {
            liveInvite = uri.pathSegments[1].takeIf { it.matches(Regex("[A-Fa-f0-9]{32}")) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("live_invite", liveInvite)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openInvite(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openInvite(intent)
        else liveInvite = savedInstanceState.getString("live_invite")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val dark = isSystemInDarkTheme()
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            DotTheme(dark) {
                var preview by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(liveInvite) { if (liveInvite != null) preview = false }
                if (liveInvite == null && (preview || previewInvite)) {
                    DesignPreview(
                        inviteOpened = previewInvite,
                        onInviteHandled = { previewInvite = false; preview = true },
                        onExit = { previewInvite = false; preview = false }
                    )
                } else {
                    HabitMaker(viewModel(), onPreview = { preview = true }, pendingInvite = liveInvite,
                        clearInvite = { liveInvite = null })
                }
            }
        }
    }
}

@Composable
private fun HabitMaker(
    model: HabitViewModel, onPreview: () -> Unit, pendingInvite: String?, clearInvite: () -> Unit
) {
    var groupsScreen by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var loggingId by rememberSaveable { mutableStateOf<String?>(null) }
    var voiceInbox by rememberSaveable { mutableStateOf(false) }
    var showSentVoice by rememberSaveable { mutableStateOf(false) }
    var nudgeGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var nudgeMemberId by rememberSaveable { mutableStateOf<String?>(null) }
    var voiceSent by rememberSaveable { mutableStateOf(false) }
    var historyId by rememberSaveable { mutableStateOf<String?>(null) }
    var inviteGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = model.data.groups.firstOrNull { it.id == model.selectedGroupId }
    val habitForHistory = model.data.habits.firstOrNull { it.id == historyId }
    val inviteGroup = model.data.groups.firstOrNull { it.id == inviteGroupId }
    val inviteCode = inviteGroup?.inviteCode
    val nudgeGroup = model.data.groups.firstOrNull { it.id == nudgeGroupId }
    val nudgeMember = nudgeGroup?.members?.firstOrNull { it.id == nudgeMemberId && it.id != model.accountId }
    val closeNudge = { nudgeGroupId = null; nudgeMemberId = null }
    BackHandler(model.signedIn && (groupsScreen || historyId != null || inviteGroupId != null ||
        voiceInbox || nudgeMemberId != null)) {
        when {
            historyId != null -> historyId = null
            inviteGroupId != null -> inviteGroupId = null
            nudgeMemberId != null -> closeNudge()
            voiceInbox -> { voiceInbox = false; voiceSent = false }
            else -> groupsScreen = false
        }
    }

    LaunchedEffect(pendingInvite, model.loaded) {
        if (pendingInvite != null && model.loaded) {
            historyId = null
            inviteGroupId = null
            closeNudge()
            voiceInbox = false
            groupsScreen = true
            form = "join"
        }
    }

    val logHabit: (Habit) -> Unit = { habit ->
        if (habit.unit == "done") model.log(habit, 1) else loggingId = habit.id
    }

    if (model.signedIn && !model.loaded && model.busy) {
        LoadingScreen("Loading your habits…")
        return
    }

    if (model.signedIn && nudgeGroup != null && nudgeMember != null) {
        PreviewPage("Voice nudge", closeNudge) {
            LiveVoiceComposer(model, nudgeGroup, nudgeMember) {
                closeNudge()
                voiceSent = true
                showSentVoice = true
                voiceInbox = true
            }
        }
        return
    }
    if (model.signedIn && voiceInbox) {
        PreviewPage("Voice inbox", { voiceInbox = false; voiceSent = false }) {
            LiveVoiceInbox(model, sent = showSentVoice, sentConfirmed = voiceSent,
                select = { showSentVoice = it; voiceSent = false })
        }
        return
    }
    if (inviteGroup != null && inviteCode != null) {
        PreviewPage("Invite", { inviteGroupId = null }) {
            InviteCard(inviteGroup.name, inviteCode, "habitmaker://invite/join/$inviteCode")
        }
        return
    }
    if (habitForHistory != null) {
        PreviewPage("Habit history", { historyId = null }) {
            LiveHabitHistory(habitForHistory, model.history[habitForHistory.id], model.historyMessage,
                model.busy, onRefresh = model::refresh, onLog = { logHabit(habitForHistory) })
        }
        if (loggingId == habitForHistory.id) {
            AmountForm(model, habitForHistory, dismiss = { loggingId = null })
        }
        return
    }

    Scaffold(
        modifier = Modifier.ambientGradient(isSystemInDarkTheme()),
        containerColor = Color.Transparent,
        bottomBar = {
            if (model.signedIn) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = !groupsScreen, onClick = { groupsScreen = false },
                        icon = { Text("◉") }, label = { Text("Today") }
                    )
                    NavigationBarItem(
                        selected = groupsScreen, onClick = { groupsScreen = true },
                        icon = { Text("⬢") }, label = { Text("Groups") }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Eyebrow("HABIT MAKER")
                if (model.signedIn) {
                    TextButton(enabled = !model.busy, onClick = {
                        model.signOut()
                        groupsScreen = false
                        form = null
                        loggingId = null
                        voiceInbox = false
                        closeNudge()
                    }) { Text("Sign out") }
                }
            }
            if (model.signedIn) {
                TextButton(onClick = { showSentVoice = false; voiceInbox = true }, enabled = !model.busy) {
                    Text(if (model.inbox.any { it.unread && it.deadline > android.os.SystemClock.elapsedRealtime() }) {
                        "Voice inbox •"
                    } else "Voice inbox")
                }
            } else {
                TextButton(onClick = onPreview, enabled = !model.busy && pendingInvite == null) {
                    Text("Open design preview")
                }
                if (pendingInvite != null) Text("Sign in to accept your group invite.", color = Muted)
            }
            if (model.busy && (!model.signedIn || model.loaded)) {
                DotProgress(Modifier.fillMaxWidth())
            }
            model.message?.let { message ->
                Surface(
                    modifier = Modifier.dottedOutline(MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.secondaryContainer, shape = PanelShape
                ) {
                    Text(message, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            when {
                !model.configured -> {
                    ConnectScreen(model)
                }
                !model.signedIn -> AuthScreen(model)
                !model.loaded -> {
                    Heading("Today")
                    DotButton(onClick = model::refresh) { Text("Retry loading") }
                }
                groupsScreen -> GroupScreen(
                    model, active, onCreate = { form = "create" }, onJoin = { form = "join" },
                    onInvite = { group -> inviteGroupId = group.id },
                    onNudge = { group, member ->
                        nudgeGroupId = group.id
                        nudgeMemberId = member.id
                    }
                )
                else -> TodayScreen(
                    model, active, onGroup = { groupsScreen = true }, onNew = { form = "habit" },
                    onLog = logHabit, onHistory = { historyId = it.id }
                )
            }
        }
    }

    when (form) {
        "create", "join" -> GroupForm(
            model, creating = form == "create", initialCode = pendingInvite.orEmpty(),
            dismiss = { form = null; clearInvite() }
        )
        "habit" -> HabitForm(model, dismiss = { form = null })
    }
    model.data.habits.firstOrNull { it.id == loggingId }?.let { habit ->
        AmountForm(model, habit, dismiss = { loggingId = null })
    }
}

@Composable
private fun Eyebrow(value: String) {
    Text(value, color = Accent, fontSize = 12.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
}

@Composable
private fun Heading(value: String) {
    Text(value, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
}

@Composable
private fun ConnectScreen(model: HabitViewModel) {
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    Heading("Connect Supabase")
    Text("Use the project URL and publishable key from the Supabase Connect dialog.")
    Input(url, { url = it }, "Project URL", KeyboardType.Uri)
    Input(key, { key = it }, "Publishable key")
    DotButton(
        onClick = { model.connect(url, key) },
        enabled = url.isNotBlank() && key.isNotBlank(),
        modifier = Modifier.fillMaxWidth()
    ) { Text("Continue") }
}

@Composable
private fun AuthScreen(model: HabitViewModel) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Heading(if (creating) "Create an account" else "Sign in")
    if (creating) Input(name, { name = it.take(40) }, "Display name")
    Input(email, { email = it }, "Email", KeyboardType.Email)
    DotField(
        value = password, onValueChange = { password = it }, label = { Text("Password") },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
    )
    DotButton(
        onClick = { model.authenticate(email, password, if (creating) name else null) },
        enabled = !model.busy && email.contains('@') &&
            (if (creating) name.isNotBlank() && password.length >= 6 else password.isNotEmpty()),
        modifier = Modifier.fillMaxWidth()
    ) { Text(if (creating) "Create account" else "Sign in") }
    TextButton(enabled = !model.busy, onClick = { creating = !creating }) {
        Text(if (creating) "Already have an account? Sign in" else "New here? Create an account")
    }
    if (BuildConfig.SUPABASE_URL.isBlank()) {
        TextButton(enabled = !model.busy, onClick = model::resetConnection) {
            Text("Change Supabase project")
        }
    }
}

@Composable
private fun TodayScreen(
    model: HabitViewModel, active: Group?, onGroup: () -> Unit,
    onNew: () -> Unit, onLog: (Habit) -> Unit, onHistory: (Habit) -> Unit
) {
    Heading("Today")
    val habits = model.data.habits
    val complete = habits.count { it.complete }
    if (habits.isNotEmpty()) {
        DotCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (complete == habits.size) "All done today" else "$complete of ${habits.size} complete",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (habits.size <= 12) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        repeat(habits.size) { index ->
                            DotTrack(if (index < complete) 1f else 0f, Modifier.weight(1f))
                        }
                    }
                } else {
                    DotProgress(
                        progress = { complete.toFloat() / habits.size },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text("Due today", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        TextButton(enabled = !model.busy, onClick = model::refresh) { Text("Refresh") }
    }
    if (habits.isEmpty()) Text("Add a daily habit to make your first check-in.", color = Muted)
    habits.sortedBy { it.complete }.forEach { habit ->
        val history = model.history[habit.id]
        val visibility = model.data.groups.firstOrNull { it.id == habit.groupId }?.name
        DotCard {
            Row(Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { onHistory(habit) },
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(habit.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val progress = if (habit.unit == "done") {
                        if (habit.complete) "Done today" else "Due today"
                    } else "${habit.total} / ${habit.target} ${habit.unit}"
                    Text("$progress · ${visibility ?: "Private"}",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                    history?.let {
                        Text(streakLabel(it.streak), color = Accent, style = MaterialTheme.typography.labelSmall)
                        LiveHistoryStrip(it.days.takeLast(7), habit.target)
                    }
                }
                if (!habit.complete) {
                    DotButton(enabled = !model.busy, onClick = { onLog(habit) }) {
                        Text(if (habit.unit == "done") "Mark done" else "Check in")
                    }
                } else {
                    Text("Done", color = Accent)
                }
            }
        }
    }
    if (active == null) {
        DotOutlinedButton(onClick = onGroup, modifier = Modifier.fillMaxWidth()) {
            Text("⬢   Create or join a group")
        }
    } else {
        TodayGroupPreview(active, onGroup)
    }
    DotButton(onClick = onNew, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
        Text("+ New habit")
    }
}

@Composable
private fun TodayGroupPreview(group: Group, onGroup: () -> Unit) {
    val activeCount = group.members.count { it.activity.isNotEmpty() }
    val preview = group.members.sortedByDescending { it.activity.isNotEmpty() }.take(3)
    DotCard(
        onClick = onGroup,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) {
                    Text("⬢", color = Accent)
                }
                Column(Modifier.weight(1f)) {
                    Text(group.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$activeCount of ${group.members.size} checked in", color = Muted,
                        style = MaterialTheme.typography.bodySmall)
                }
                Text("View group", color = Accent, style = MaterialTheme.typography.labelLarge)
            }
            DotDivider()
            preview.forEach { member -> MemberActivity(member, compact = true) }
            if (group.members.size > preview.size) {
                Text("+${group.members.size - preview.size} more", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MemberActivity(member: Member, compact: Boolean = false, onNudge: (() -> Unit)? = null) {
    val (foreground, background) = AvatarColors[Math.floorMod(member.id.hashCode(), AvatarColors.size)]
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(if (compact) 32.dp else 40.dp).background(background, CircleShape).dottedOutline(foreground.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center) {
            Text(member.name.take(1).uppercase(), color = foreground, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(member.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            val shown = if (compact) member.activity.take(1) else member.activity
            if (shown.isEmpty()) Text("No shared check-ins today", color = Muted,
                style = MaterialTheme.typography.bodySmall)
            shown.forEach { entry ->
                val amount = if (entry.unit == "done") "done" else "${entry.total} ${entry.unit}"
                Text("${entry.name} · $amount", color = Muted,
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (member.activity.size > shown.size) {
                Text("+${member.activity.size - shown.size} more", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (onNudge != null) {
            IconButton(onClick = onNudge, modifier = Modifier.semantics {
                contentDescription = "Send voice nudge to ${member.name}"
            }) { DotNudgeIcon() }
        }
    }
}

@Composable
private fun GroupScreen(
    model: HabitViewModel, active: Group?, onCreate: () -> Unit, onJoin: () -> Unit,
    onInvite: (Group) -> Unit, onNudge: (Group, Member) -> Unit
) {
    Heading("Groups")
    if (active == null) {
        Text("Start a private group or use an invite code from a friend.", color = Muted)
    } else {
        if (model.data.groups.size > 1) {
            ChoiceRow(model.data.groups.map { it.id to it.name }, active.id, model::selectGroup)
        }
        DotCard {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Eyebrow("GROUP TODAY")
                Text("⬢  ${active.name}", style = MaterialTheme.typography.headlineSmall)
                val count = active.members.count { it.activity.isNotEmpty() }
                Text("$count of ${active.members.size} members checked in", color = Muted)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("Member activity", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(enabled = !model.busy, onClick = model::refresh) { Text("Refresh") }
        }
        active.members.sortedByDescending { it.activity.isNotEmpty() }.forEach { member ->
            DotCard {
                Box(Modifier.fillMaxWidth().padding(14.dp)) {
                    val voiceAction: (() -> Unit)? = if (member.id != model.accountId && !model.busy) {
                        { onNudge(active, member) }
                    } else null
                    MemberActivity(member, onNudge = voiceAction)
                }
            }
        }
        DotDivider()
        if (active.inviteCode != null) {
            DotOutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { onInvite(active) }) {
                Text("▦  Invite")
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DotOutlinedButton(onClick = onCreate, enabled = !model.busy) { Text("Create group") }
        DotOutlinedButton(onClick = onJoin, enabled = !model.busy) { Text("Join with code") }
    }
}

@Composable
private fun GroupForm(model: HabitViewModel, creating: Boolean, initialCode: String, dismiss: () -> Unit) {
    var value by rememberSaveable(initialCode) { mutableStateOf(if (creating) "" else initialCode) }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    Form(
        title = if (creating) "Create a group" else "Join a group",
        action = if (creating) "Create group" else "Join group",
        model = model, dismiss = dismiss, valid = value.isNotBlank(),
        submit = {
            if (creating) model.createGroup(id, value.trim(), dismiss)
            else model.joinGroup(value.trim(), dismiss)
        }
    ) {
        if (creating) Text("Your device time zone defines the group's day.", color = Muted)
        Input(value, { value = it.take(60) }, if (creating) "Group name" else "Invite code")
    }
}

@Composable
private fun HabitForm(model: HabitViewModel, dismiss: () -> Unit) {
    val id = rememberSaveable { UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("done") }
    var targetText by rememberSaveable { mutableStateOf("") }
    var groupId by rememberSaveable { mutableStateOf("") }
    val target = if (unit == "done") 1 else targetText.toIntOrNull()
    Form(
        title = "New daily habit", action = "Add habit", model = model, dismiss = dismiss,
        valid = name.isNotBlank() && target != null && target in 1..10000,
        submit = {
            target?.let { model.createHabit(id, name.trim(), unit, it, groupId.ifEmpty { null }, dismiss) }
        }
    ) {
        Input(name, { name = it.take(60) }, "Habit name")
        Text("Measure in")
        ChoiceRow(listOf("done" to "Done", "pages" to "Pages", "minutes" to "Minutes",
            "reps" to "Reps", "times" to "Times"), unit) { unit = it }
        if (unit != "done") Input(targetText, { targetText = it.filter(Char::isDigit).take(5) },
            "Daily target (1–10,000)", KeyboardType.Number)
        Text("Who can see it?")
        ChoiceRow(listOf("" to "Only me") + model.data.groups.map { it.id to it.name }, groupId) { groupId = it }
    }
}

@Composable
private fun AmountForm(model: HabitViewModel, habit: Habit, dismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val amount = text.toIntOrNull()
    Form(
        title = habit.name, action = "Save check-in", model = model, dismiss = dismiss,
        valid = amount != null && amount in 1..10000,
        submit = { amount?.let { model.log(habit, it, id, dismiss) } }
    ) {
        Input(text, { text = it.filter(Char::isDigit).take(5) },
            "Add ${habit.unit} (1–10,000)", KeyboardType.Number)
    }
}

@Composable
private fun Form(
    title: String, action: String, model: HabitViewModel, dismiss: () -> Unit,
    valid: Boolean, submit: () -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    DotDialog(
        onDismissRequest = { if (!model.busy) dismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
                if (model.busy) DotProgress(Modifier.fillMaxWidth())
                model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { DotButton(onClick = submit, enabled = valid && !model.busy) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !model.busy) { Text("Cancel") } }
    )
}

@Composable
private fun ChoiceRow(choices: List<Pair<String, String>>, selected: String, choose: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        choices.forEach { (id, label) ->
            DotChip(selected = id == selected, onClick = { choose(id) }, label = { Text(label) })
        }
    }
}

@Composable
private fun Input(
    value: String, update: (String) -> Unit, label: String, type: KeyboardType = KeyboardType.Text
) {
    DotField(
        value = value, onValueChange = update, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type)
    )
}
