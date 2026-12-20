package com.bytelog.app.ui.family

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bytelog.app.data.family.FamilyBadge
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.ui.screens.BarcodeScannerScreen
import com.bytelog.app.ui.screens.FastSearchScreen
import com.bytelog.app.ui.viewmodel.FamilyViewModel
import com.bytelog.app.ui.viewmodel.FastSearchViewModel
import kotlinx.coroutines.launch

internal val FamilyBadge.tint get() = Color(FamilyBadge.colors[color])

@Composable
internal fun BadgeEditor(owner: String, saved: FamilyBadge?, vm: FamilyViewModel) {
    var editing by remember(owner) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    ListItem(
        headlineContent = { Text("My family profile") },
        supportingContent = { Text("Avatar and color others see when logging for you") },
        leadingContent = { Avatar(FamilyMember(owner, "Me", null, emptyMap(), badge = saved)) },
        trailingContent = { Text("Edit", color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).clickable { editing = true }
    )
    if (!editing) return
    var draft by remember { mutableStateOf(saved ?: FamilyBadge()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (!busy) editing = false }, title = { Text("My family profile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Choose an avatar or use your initial.")
                FamilyBadge.avatars.chunked(4).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        group.forEach { emoji ->
                            Box(Modifier.size(48.dp).clip(CircleShape)
                                .background(if (draft.avatar == emoji) draft.tint else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { draft = draft.copy(avatar = emoji) }, contentAlignment = Alignment.Center) {
                                Text(emoji.ifBlank { "A" }, color = if (draft.avatar == emoji) Color.White else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                Text("Diary color")
                LazyRow {
                    items(FamilyBadge.colors.size) { i ->
                        Box(Modifier.size(48.dp).semantics { contentDescription = listOf("Pine","Blue","Plum","Berry","Clay","Olive")[i] }
                            .clickable { draft = draft.copy(color = i) }.padding(4.dp)
                            .background(Color(FamilyBadge.colors[i]), CircleShape), contentAlignment = Alignment.Center) {
                            if (draft.color == i) Text("✓", color = Color.White)
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    vm.saveBadge(owner, draft).onSuccess { editing = false }.onFailure { error = "Couldn't save your profile. Try again." }
                    busy = false
                }
            }) { Text(if (busy) "Saving…" else "Save") }
        }, dismissButton = { TextButton(enabled = !busy, onClick = { editing = false }) { Text("Cancel") } })
}

@Composable
internal fun RelationEditor(member: FamilyMember, vm: FamilyViewModel) {
    var editing by remember { mutableStateOf(false) }
    TextButton(onClick = { editing = true }) { Text(if (member.relation.isEmpty()) "+ Set relationship" else "My ${member.relation} · Edit") }
    if (!editing) return
    var label by remember { mutableStateOf(member.relation) }
    AlertDialog(onDismissRequest = { editing = false }, title = { Text("Who is ${member.displayName} to you?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(label, { label = it.take(32) }, label = { Text("Relationship") },
                    placeholder = { Text("Wife, son, dad…") }, singleLine = true)
                Text("Saved for your account on this device. Try “Log two eggs for my ${label.trim().ifBlank { "wife" }}.” Clear the field to remove.")
            }
        }, confirmButton = { Button(onClick = { vm.setRelation(member.userId, label); editing = false }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } })
}

@Composable
fun FamilyTheme(member: FamilyMember?, content: @Composable () -> Unit) {
    val tint = member?.badge?.tint
    MaterialTheme(
        colorScheme = if (tint == null) MaterialTheme.colorScheme else com.bytelog.app.ui.theme.byteColorScheme(MaterialTheme.colorScheme.surface.luminance() < 0.5f, false, seedColor = tint),
        content = content
    )
}

@Composable
fun FamilyLogScreen(vm: FastSearchViewModel, close: () -> Unit, logged: (String) -> Unit) {
    var scan by rememberSaveable { mutableStateOf(false) }
    val leave = { vm.sentDate?.let(logged) ?: close() }
    LoggingSession(vm) {
        if (scan) {
            BackHandler { scan = false }
            BarcodeScannerScreen(vm, onNavigateBack = { vm.sentDate?.let(logged) ?: run { scan = false } })
        } else FastSearchScreen(vm, onNavigateBack = leave, onNavigateToBarcode = { scan = true })
    }
}

/** The picker belongs to this tray only. Member diary launches stay locked to that member. */
@Composable
fun LoggingSession(vm: FastSearchViewModel, family: FamilyViewModel? = null, content: @Composable () -> Unit) {
    val member by vm.targetMember.collectAsState()
    val familyState = family?.state?.collectAsState()?.value
    val writable = familyState?.members.orEmpty().filter { it.canWriteDiary }
    val at by vm.eatenAt.collectAsState()
    val plans by vm.planDays.collectAsState()
    val sending by vm.sending.collectAsState()
    val error by vm.sendError.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    val current = member
    val picker = writable.isNotEmpty() && plans.isEmpty() && !vm.isPlanning
    FamilyTheme(current) {
        Column(Modifier.fillMaxSize()) {
            if (current != null || picker) {
                val cs = MaterialTheme.colorScheme
                val ink = if (current == null) cs.onSecondaryContainer else Color.White
                Row(Modifier.fillMaxWidth()
                    .background(if (current == null) cs.secondaryContainer else current.badge?.tint ?: Color(0xFF33675B))
                    .statusBarsPadding().clickable(enabled = picker) { choosing = true }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Avatar(current ?: FamilyMember("self", "Me", null, emptyMap(), badge = familyState?.badge), 36)
                    Column(Modifier.weight(1f)) {
                        Text("Logging for ${current?.displayName ?: "me"}", color = ink, style = MaterialTheme.typography.titleMedium)
                        if (current != null) Text(at.date.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")), color = ink, style = MaterialTheme.typography.labelMedium)
                    }
                    if (picker) Text("Switch ▾", color = ink, style = MaterialTheme.typography.labelLarge)
                    DropdownMenu(expanded = choosing && picker, onDismissRequest = { choosing = false }) {
                        DropdownMenuItem(text = { Text("My diary") }, onClick = { choosing = false; vm.switchDiary(null) })
                        writable.forEach { person ->
                            DropdownMenuItem(leadingIcon = { Avatar(person, 32) }, text = {
                                Column {
                                    Text(person.displayName)
                                    if (person.relation.isNotEmpty()) Text(person.relation, style = MaterialTheme.typography.bodySmall)
                                }
                            }, onClick = { choosing = false; vm.switchDiary(person) })
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
        if (sending) androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
            Surface(shape = MaterialTheme.shapes.extraLarge) {
                Text("Sending to ${current?.displayName}…", Modifier.padding(24.dp))
            }
        }
        error?.let {
            AlertDialog(onDismissRequest = vm::dismissSendError, title = { Text("Check ${current?.displayName}’s diary") },
                text = { Text(it) }, confirmButton = { TextButton(onClick = vm::dismissSendError) { Text("OK") } })
        }
    }
}
