package app.videotranscript

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private val CardShape = RoundedCornerShape(16.dp)
private val ControlShape = RoundedCornerShape(14.dp)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Accent,
    unfocusedBorderColor = Palette.Border,
    focusedContainerColor = Palette.Surface,
    unfocusedContainerColor = Palette.Surface,
    cursorColor = Palette.Accent,
    focusedPlaceholderColor = Palette.TextMuted,
    unfocusedPlaceholderColor = Palette.TextMuted,
)

// ---------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------

@Composable
fun HomeScreen(vm: AppViewModel) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }
    var showAiPicker by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val aiTargets = remember { AiTargets.available(context) }
    val aiTarget = aiTargets.firstOrNull { it.id == vm.aiId } ?: aiTargets.first()

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val state = vm.state

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Transcript",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { vm.screen = Screen.Manage }) { Text("Prefixes") }
        }

        OutlinedTextField(
            value = vm.link,
            onValueChange = { vm.link = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Paste a video link") },
            singleLine = true,
            shape = ControlShape,
            colors = fieldColors(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { vm.fetch() }),
        )

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { clipboard.getText()?.text?.let { vm.link = it.trim() } },
                modifier = Modifier.height(52.dp),
                shape = ControlShape,
                border = BorderStroke(1.dp, Palette.Border),
            ) {
                Text("Paste", color = Palette.TextPrimary)
            }
            Button(
                onClick = { vm.fetch() },
                enabled = vm.link.isNotBlank() && state !is UiState.Loading,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                shape = ControlShape,
            ) {
                Text("Get transcript")
            }
        }

        Spacer(Modifier.height(16.dp))

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (state) {
                UiState.Idle -> Centered {
                    Text(
                        "Paste a link, or share a video\nto this app.",
                        color = Palette.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }

                UiState.Loading -> Centered {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = Palette.Accent,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("Fetching transcript", color = Palette.TextMuted)
                }

                is UiState.Error -> Centered {
                    Text(
                        state.message,
                        color = Palette.Error,
                        textAlign = TextAlign.Center,
                    )
                }

                is UiState.Done -> ResultCard(state.result)
            }
        }

        if (state is UiState.Done) {
            Spacer(Modifier.height(12.dp))
            PrefixSelector(vm) { showPicker = true }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    vm.textToCopy()?.let {
                        clipboard.setText(AnnotatedString(it))
                        copied = true
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = ControlShape,
            ) {
                val name = vm.selectedPrefix?.name
                Text(
                    when {
                        copied -> "Copied"
                        name != null -> "Copy with “$name”"
                        else -> "Copy"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.textToCopy()?.let { AiTargets.open(context, aiTarget, it) } },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = ControlShape,
                    border = BorderStroke(1.dp, Palette.Border),
                ) {
                    Text(
                        if (aiTarget.packageName == null) aiTarget.name else "Open in ${aiTarget.name}",
                        color = Palette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { showAiPicker = true },
                    modifier = Modifier.height(54.dp),
                    shape = ControlShape,
                    border = BorderStroke(1.dp, Palette.Border),
                ) {
                    Text("Change", color = Palette.Accent)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showPicker) {
        PrefixPickerSheet(vm) { showPicker = false }
    }
    if (showAiPicker) {
        AiPickerSheet(aiTargets, aiTarget.id, onSelect = { vm.selectAi(it) }) { showAiPicker = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiPickerSheet(
    targets: List<AiTarget>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        contentColor = Palette.TextPrimary,
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Open in", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            targets.forEach { t ->
                PickerRow(
                    title = t.name,
                    subtitle = if (t.packageName == null) "Pick any installed app" else "",
                    selected = t.id == selectedId,
                    isDefault = false,
                ) {
                    onSelect(t.id)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun ResultCard(result: TranscriptResult) {
    Column(
        Modifier
            .fillMaxSize()
            .clip(CardShape)
            .background(Palette.Surface)
            .border(1.dp, Palette.Border, CardShape)
            .padding(18.dp)
    ) {
        Text(
            result.title.ifBlank { "Untitled video" },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${result.language}  ·  ${"%,d".format(result.text.length)} characters",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextMuted,
        )
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = Palette.Border)
        Spacer(Modifier.height(14.dp))
        SelectionContainer(Modifier.weight(1f)) {
            Text(
                result.text,
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextPrimary.copy(alpha = 0.92f),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun PrefixSelector(vm: AppViewModel, onClick: () -> Unit) {
    val selected = vm.selectedPrefix
    Row(
        Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(Palette.Surface)
            .border(1.dp, Palette.Border, ControlShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Prefix", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            Text(
                when {
                    selected == null -> "None"
                    selected.id == vm.defaultId -> "${selected.name}  ·  default"
                    else -> selected.name
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("Change", style = MaterialTheme.typography.labelLarge, color = Palette.Accent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrefixPickerSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        contentColor = Palette.TextPrimary,
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Copy with prefix", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))

            PickerRow(
                title = "None",
                subtitle = "Copy the transcript only",
                selected = vm.selectedId == null,
                isDefault = false,
            ) {
                vm.selectedId = null
                onDismiss()
            }
            vm.prefixes.forEach { p ->
                PickerRow(
                    title = p.name,
                    subtitle = p.text.lineSequence().firstOrNull().orEmpty(),
                    selected = vm.selectedId == p.id,
                    isDefault = vm.defaultId == p.id,
                ) {
                    vm.selectedId = p.id
                    onDismiss()
                }
            }

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                onDismiss()
                vm.screen = Screen.Manage
            }) {
                Text("Manage prefixes")
            }
        }
    }
}

@Composable
private fun PickerRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    isDefault: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(if (selected) Palette.SurfaceHigh else Palette.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isDefault) {
                    Text(
                        "  default",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Accent,
                    )
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Text("✓", color = Palette.Accent, style = MaterialTheme.typography.titleMedium)
        }
    }
}

// ---------------------------------------------------------------------------
// Prefix management
// ---------------------------------------------------------------------------

@Composable
fun ManageScreen(vm: AppViewModel) {
    var editing by remember { mutableStateOf<Prefix?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Prefix?>(null) }

    BackHandler { vm.screen = Screen.Home }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { vm.screen = Screen.Home }) { Text("Back") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { creating = true }) { Text("Add prefix") }
        }

        Text("Prefixes", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Text that is placed before the transcript when you copy it. " +
                "The default one is selected every time.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextMuted,
        )
        Spacer(Modifier.height(18.dp))

        if (vm.prefixes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No prefixes yet.",
                    color = Palette.TextMuted,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(vm.prefixes, key = { it.id }) { p ->
                    PrefixCard(
                        prefix = p,
                        isDefault = vm.defaultId == p.id,
                        onToggleDefault = { vm.toggleDefault(p.id) },
                        onEdit = { editing = p },
                        onDelete = { deleting = p },
                    )
                }
            }
        }
    }

    if (creating) {
        PrefixEditorDialog(
            initial = null,
            onDismiss = { creating = false },
            onSave = { name, text ->
                vm.savePrefix(null, name, text)
                creating = false
            },
        )
    }

    editing?.let { current ->
        PrefixEditorDialog(
            initial = current,
            onDismiss = { editing = null },
            onSave = { name, text ->
                vm.savePrefix(current.id, name, text)
                editing = null
            },
        )
    }

    deleting?.let { current ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Palette.SurfaceHigh,
            title = { Text("Delete prefix?") },
            text = { Text("“${current.name}” will be removed.", color = Palette.TextMuted) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePrefix(current.id)
                    deleting = null
                }) {
                    Text("Delete", color = Palette.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancel", color = Palette.TextMuted) }
            },
        )
    }
}

@Composable
private fun PrefixCard(
    prefix: Prefix,
    isDefault: Boolean,
    onToggleDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Palette.Surface)
            .border(1.dp, if (isDefault) Palette.Accent.copy(alpha = 0.55f) else Palette.Border, CardShape)
            .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 6.dp)
    ) {
        Text(
            prefix.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 10.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            prefix.text,
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextMuted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 10.dp),
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onToggleDefault) {
                Text(
                    if (isDefault) "Default" else "Set as default",
                    color = if (isDefault) Palette.Accent else Palette.TextMuted,
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onEdit) { Text("Edit") }
            TextButton(onClick = onDelete) { Text("Delete", color = Palette.Error) }
        }
    }
}

@Composable
private fun PrefixEditorDialog(
    initial: Prefix?,
    onDismiss: () -> Unit,
    onSave: (name: String, text: String) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var text by remember { mutableStateOf(initial?.text.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.SurfaceHigh,
        title = { Text(if (initial == null) "New prefix" else "Edit prefix") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = ControlShape,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Text before the transcript") },
                    minLines = 4,
                    maxLines = 10,
                    shape = ControlShape,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, text) },
                enabled = name.isNotBlank() && text.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.TextMuted) }
        },
    )
}
