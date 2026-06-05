package com.oxinur.kintouch

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.canhub.cropper.CropImageContract
import com.canhub.cropper.CropImageContractOptions
import com.canhub.cropper.CropImageOptions
import com.oxinur.kintouch.data.ContactHit
import com.oxinur.kintouch.data.Contacts
import com.oxinur.kintouch.data.ImageStore
import com.oxinur.kintouch.data.Person
import com.oxinur.kintouch.data.Repository
import com.oxinur.kintouch.data.Section
import com.oxinur.kintouch.logic.Scheduler
import com.oxinur.kintouch.notify.AlarmScheduler
import com.oxinur.kintouch.notify.Notifier
import com.oxinur.kintouch.ui.KinTouchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private val requestNotifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) Notifier.showForToday(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Notifier.ensureChannel(this)
        AlarmScheduler.schedule(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED) {
                Notifier.showForToday(this)   // permission already granted from a previous session
            } else {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            Notifier.showForToday(this)   // Android < 13: no runtime permission needed
        }

        setContent { KinTouchTheme { App() } }
    }
}

private enum class Tab(val label: String) { TODAY("Today"), PEOPLE("People"), SECTIONS("Time cycle"), SETTINGS("Settings") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App() {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    var tab by remember { mutableStateOf(Tab.TODAY) }
    // Bumping this forces the screens to re-read the repository after any change.
    var tick by remember { mutableIntStateOf(0) }
    val refresh: () -> Unit = { tick++ }
    var showGuide by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Favorite, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("KinTouch", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = { showGuide = true }) {
                        Icon(Icons.Default.HelpOutline, "How to use this app")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.TODAY -> Icons.Default.Today
                                    Tab.PEOPLE -> Icons.Default.People
                                    Tab.SECTIONS -> Icons.Default.Folder
                                    Tab.SETTINGS -> Icons.Default.Settings
                                }, contentDescription = t.label
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            key(tick) {
                when (tab) {
                    Tab.TODAY -> TodayScreen(repo, refresh, onShowGuide = { showGuide = true })
                    Tab.PEOPLE -> PeopleScreen(repo, refresh)
                    Tab.SECTIONS -> SectionsScreen(repo, refresh)
                    Tab.SETTINGS -> SettingsScreen(repo, refresh)
                }
            }
            if (showGuide) GettingStartedDialog(onDismiss = { showGuide = false })
        }
    }
}

// ------------------------------------------------------------------ Today
@Composable
private fun TodayScreen(repo: Repository, refresh: () -> Unit, onShowGuide: () -> Unit) {
    val context = LocalContext.current
    // Ensure today's plan is computed and stored (fast no-op if already up to date).
    remember(Unit) { Notifier.planForToday(context) }
    // Read reactively: repo.currentPlan is mutableStateOf, so any change (e.g. from the
    // notification "Called" button) automatically recomposes this screen.
    val plan = repo.currentPlan ?: return
    val people = plan.personIds.mapNotNull { id -> repo.people.firstOrNull { it.id == id } }
    // Days-left per person (for the urgency badge); done people aren't "due".
    val daysLeft = remember {
        Scheduler.dueList(repo.people, repo.sections, repo.calls, Repository.today())
            .associate { it.person.id to it.daysLeft }
    }

    if (people.isEmpty()) {
        EmptyToday(onShowGuide)
        return
    }

    val done = people.count { it.id in plan.doneIds }
    val total = people.size
    val allDone = done == total

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Today", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(
                    if (allDone) "All done — nicely kept up! 🎉"
                    else "Reach out to ${total - done} ${if (total - done == 1) "person" else "people"}",
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text("$done of $total done", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        items(people, key = { it.id }) { person ->
            val isDone = person.id in plan.doneIds
            val sec = repo.sections.firstOrNull { it.id == person.sectionId }
            ElevatedCard(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(person.name, person.photoPath, size = 54.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(person.name, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            if (isDone) {
                                Text("Called today ✓", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary)
                            } else {
                                UrgencyBadge(daysLeft[person.id])
                            }
                        }
                        if (isDone) {
                            Icon(Icons.Default.CheckCircle, "Done",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp))
                        }
                    }
                    if (!isDone) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!person.phone.isNullOrBlank()) {
                                FilledTonalButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${person.phone}"))
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Icon(Icons.Default.Call, null); Spacer(Modifier.width(6.dp)); Text("Call") }
                            }
                            Button(
                                onClick = {
                                    repo.markCalled(person.id)
                                    Notifier.showForToday(context)
                                    refresh()
                                },
                                modifier = Modifier.weight(1f),
                            ) { Icon(Icons.Default.Check, null); Spacer(Modifier.width(6.dp)); Text("Done") }
                        }
                    }
                }
            }
        }
    }
}

/** Coloured "due in X days" pill that turns red/amber as the deadline nears. */
@Composable
private fun UrgencyBadge(daysLeft: Long?) {
    val (label, bg, fg) = when {
        daysLeft == null -> Triple("Suggested", MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer)
        daysLeft <= 0L -> Triple("Due today", MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer)
        daysLeft <= 7L -> Triple("$daysLeft days left", MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer)
        else -> Triple("$daysLeft days left", MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EmptyToday(onShowGuide: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Celebration, null, modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(16.dp))
        Text("Nothing due today", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "You're all caught up. New here? Tap below to see how to set up the app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onShowGuide) {
            Icon(Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text("How to get started")
        }
    }
}

/** Step-by-step guide shown the first time / whenever the user taps the help icon. */
@Composable
private fun GettingStartedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
        icon = { Icon(Icons.Default.Lightbulb, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("How to use KinTouch") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GuideStep("1", "Make a Time cycle",
                    "Open the Time cycle tab and add one, e.g. \"Close family\" every 2 months. " +
                        "It sets how often the people in it should be called.")
                GuideStep("2", "Add your relatives",
                    "In the People tab, add relatives into a Time cycle. Start typing a name to " +
                        "pull it from your phone's contacts, or add a photo and number yourself.")
                GuideStep("3", "Set your reminder",
                    "In Settings, choose the daily reminder time and allow notifications and " +
                        "exact alarms so the reminder fires on time.")
                GuideStep("4", "Call one a day",
                    "Each day you'll get a notification with who to call. Tap Call to dial, then " +
                        "Done to clear it. Miss a day and it rolls over automatically.")
            }
        },
    )
}

@Composable
private fun GuideStep(number: String, title: String, body: String) {
    Row(Modifier.padding(vertical = 8.dp)) {
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Returns a lambda that opens the gallery, then a crop/resize/rotate screen so
 * the user can adjust the picture however they like before it's saved. The saved
 * file path (already downscaled) is handed back via [onCropped].
 */
@Composable
private fun rememberPhotoCropper(onCropped: (String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(CropImageContract()) { result ->
        if (result.isSuccessful) {
            result.uriContent?.let { uri -> onCropped(ImageStore.savePhoto(context, uri)) }
        }
    }
    return {
        launcher.launch(
            CropImageContractOptions(
                uri = null,
                cropImageOptions = CropImageOptions(
                    imageSourceIncludeCamera = false,
                    imageSourceIncludeGallery = true,
                    fixAspectRatio = true,
                    aspectRatioX = 1,
                    aspectRatioY = 1,
                    cropMenuCropButtonTitle = "Save",
                ),
            )
        )
    }
}

/** Rounded cover image for a time cycle; falls back to a group icon. */
@Composable
private fun SectionPhoto(photoPath: String?, size: Dp = 48.dp) {
    val hasPhoto = !photoPath.isNullOrBlank() && remember(photoPath) { File(photoPath!!).exists() }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (hasPhoto) {
            AsyncImage(File(photoPath!!), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Default.Group, null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(size * 0.6f))
        }
    }
}

/** Small rounded label chip used for sections etc. */
@Composable
private fun Pill(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Friendly inline placeholder for an empty list. */
@Composable
private fun EmptyHint(icon: ImageVector, title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------ People
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeopleScreen(repo: Repository, refresh: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Person?>(null) }
    var query by remember { mutableStateOf("") }

    // Alphabetical (A–Z), then filtered by the search text (name or number).
    val visible = repo.people
        .sortedBy { it.name.lowercase() }
        .filter {
            val q = query.trim()
            q.isEmpty() || it.name.contains(q, ignoreCase = true) ||
                (it.phone?.contains(q, ignoreCase = true) == true)
        }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("People", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { showAdd = true }, enabled = repo.sections.isNotEmpty()) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Add")
            }
        }

        // Search bar
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search people…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )

        if (repo.sections.isEmpty()) {
            EmptyHint(Icons.Default.PersonAddAlt1, "Add a Time cycle first",
                "Go to the Time cycle tab and create one, then come back to add people.")
        } else if (repo.people.isEmpty()) {
            EmptyHint(Icons.Default.PersonAddAlt1, "No people yet",
                "Tap Add to create your first one. Start typing a name to pull it from your contacts.")
        } else if (visible.isEmpty()) {
            EmptyHint(Icons.Default.SearchOff, "No matches", "No one matches \"$query\".")
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(visible, key = { it.id }) { p ->
                val sec = repo.sections.firstOrNull { it.id == p.sectionId }
                ElevatedCard(
                    onClick = { editing = p },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name, p.photoPath, size = 52.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Text(
                                p.phone?.ifBlank { null } ?: "No number",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                            Pill(sec?.name ?: "No time cycle")
                        }
                        Icon(Icons.Default.ChevronRight, "Edit",
                            tint = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddPersonDialog(
            sections = repo.sections,
            onDismiss = { showAdd = false },
            onAdd = { name, phone, sectionId, photoPath ->
                repo.addPerson(name, phone, sectionId, photoPath)
                showAdd = false
                refresh()
            },
        )
    }

    editing?.let { person ->
        EditPersonDialog(
            person = person,
            sections = repo.sections,
            onDismiss = { editing = null },
            onSave = { name, phone, sectionId, photoPath ->
                repo.updatePerson(person.id, name, phone, sectionId, photoPath)
                editing = null
                refresh()
            },
            onDelete = {
                repo.deletePerson(person.id)
                editing = null
                refresh()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPersonDialog(
    sections: List<Section>,
    onDismiss: () -> Unit,
    onAdd: (String, String?, String, String?) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var sectionId by remember { mutableStateOf(sections.first().id) }
    var expanded by remember { mutableStateOf(false) }
    var photoPath by remember { mutableStateOf<String?>(null) }

    // --- Contact suggestions (reads the phone's contacts when allowed) ---
    var hasContacts by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var suggestions by remember { mutableStateOf<List<ContactHit>>(emptyList()) }
    var showSuggestions by remember { mutableStateOf(true) }
    val contactsPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasContacts = granted }

    // Re-query contacts whenever the typed name changes (off the main thread).
    LaunchedEffect(name, hasContacts, showSuggestions) {
        suggestions = if (hasContacts && showSuggestions && name.trim().length >= 2) {
            withContext(Dispatchers.IO) { Contacts.search(context, name) }
        } else emptyList()
    }

    val pickAndCrop = rememberPhotoCropper { path ->
        if (path != null) { ImageStore.delete(photoPath); photoPath = path }
    }

    // If the dialog is cancelled after a photo was picked, clean up the orphan file.
    val dismissAndClean = { ImageStore.delete(photoPath); onDismiss() }

    AlertDialog(
        onDismissRequest = dismissAndClean,
        confirmButton = {
            TextButton(
                onClick = { onAdd(name, phone, sectionId, photoPath) },
                enabled = name.isNotBlank(),
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = dismissAndClean) { Text("Cancel") } },
        title = { Text("Add person") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name.ifBlank { "?" }, photoPath, size = 56.dp)
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = pickAndCrop) {
                        Text(if (photoPath == null) "Add photo" else "Change photo")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    name,
                    { name = it; showSuggestions = true },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Offer to read contacts, or show matching contacts as suggestions.
                if (!hasContacts) {
                    TextButton(onClick = { contactsPerm.launch(Manifest.permission.READ_CONTACTS) }) {
                        Icon(Icons.Default.Contacts, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Suggest from my contacts")
                    }
                } else if (suggestions.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth()) {
                        suggestions.forEach { hit ->
                            Surface(
                                onClick = {
                                    name = hit.name
                                    phone = hit.number
                                    if (photoPath == null && !hit.photoUri.isNullOrBlank()) {
                                        photoPath = ImageStore.savePhoto(context, Uri.parse(hit.photoUri))
                                    }
                                    showSuggestions = false   // hide the list after picking
                                },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            ) {
                                Row(
                                    Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Avatar(hit.name, null, size = 32.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(hit.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(hit.number, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    phone, { phone = it },
                    label = { Text("Phone (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
                Spacer(Modifier.height(8.dp))
                val selected = sections.firstOrNull { it.id == sectionId }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = selected?.name ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Time cycle") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor(),
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        sections.forEach { s ->
                            DropdownMenuItem(
                                text = { Text("${s.name} (${monthsLabel(s.periodDays)})") },
                                onClick = { sectionId = s.id; expanded = false },
                            )
                        }
                    }
                }
            }
        },
    )
}

/** Tap a person to edit name, phone, time cycle and photo — or delete them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditPersonDialog(
    person: Person,
    sections: List<Section>,
    onDismiss: () -> Unit,
    onSave: (String, String?, String, String?) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val originalPhoto = remember { person.photoPath }
    var name by remember { mutableStateOf(person.name) }
    var phone by remember { mutableStateOf(person.phone ?: "") }
    var sectionId by remember { mutableStateOf(person.sectionId) }
    var photoPath by remember { mutableStateOf(person.photoPath) }
    var expanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val pickAndCrop = rememberPhotoCropper { path ->
        if (path != null) {
            // delete a freshly-picked file we're replacing (but never the saved original yet)
            if (photoPath != originalPhoto) ImageStore.delete(photoPath)
            photoPath = path
        }
    }

    // On cancel, drop any newly-picked-but-unsaved photo file.
    val dismissAndClean = {
        if (photoPath != originalPhoto) ImageStore.delete(photoPath)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = dismissAndClean,
        confirmButton = {
            TextButton(
                onClick = { onSave(name, phone, sectionId, photoPath) },
                enabled = name.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = dismissAndClean) { Text("Cancel") } },
        title = { Text("Edit person") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name.ifBlank { "?" }, photoPath, size = 56.dp)
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = pickAndCrop) {
                        Text(if (photoPath == null) "Add photo" else "Change photo")
                    }
                    if (photoPath != null) {
                        TextButton(onClick = {
                            if (photoPath != originalPhoto) ImageStore.delete(photoPath)
                            photoPath = null
                        }) { Text("Remove") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    name, { name = it },
                    label = { Text("Name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    phone, { phone = it },
                    label = { Text("Phone (optional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
                Spacer(Modifier.height(8.dp))
                val selected = sections.firstOrNull { it.id == sectionId }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = selected?.name ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Time cycle") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        sections.forEach { s ->
                            DropdownMenuItem(
                                text = { Text("${s.name} (${monthsLabel(s.periodDays)})") },
                                onClick = { sectionId = s.id; expanded = false },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                ) {
                    Icon(Icons.Default.Delete, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete this person")
                }
            }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            title = { Text("Delete ${person.name}?") },
            text = { Text("This removes them and their call history. This can't be undone.") },
        )
    }
}

// ----------------------------------------------------------------- Sections
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionsScreen(repo: Repository, refresh: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Section?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Time cycle", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { showAdd = true }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Add")
            }
        }
        Text(
            "A Time cycle groups relatives by how often you want to reach them. " +
                "Everyone in it gets called once per cycle.",
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        if (repo.sections.isEmpty()) {
            EmptyHint(Icons.Default.CreateNewFolder, "No time cycles yet",
                "Add one like \"Close family\" set to every 2 months, then add relatives to it.")
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(repo.sections, key = { it.id }) { s ->
                val count = repo.people.count { it.sectionId == s.id }
                ElevatedCard(onClick = { editing = s }, shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionPhoto(s.photoPath)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Row {
                                Pill("Every ${monthsLabel(s.periodDays)}")
                                Spacer(Modifier.width(6.dp))
                                Pill("$count ${if (count == 1) "person" else "people"}")
                            }
                        }
                        Icon(Icons.Default.ChevronRight, "Edit",
                            tint = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddSectionDialog(
            onDismiss = { showAdd = false },
            onAdd = { name, days, photoPath ->
                repo.addSection(name, days, photoPath); showAdd = false; refresh()
            },
        )
    }

    editing?.let { section ->
        EditSectionDialog(
            section = section,
            repo = repo,
            onDismiss = { editing = null; refresh() },
            onSave = { name, days, photoPath ->
                repo.updateSection(section.id, name, days, photoPath); editing = null; refresh()
            },
            onDelete = { repo.deleteSection(section.id); editing = null; refresh() },
        )
    }
}

@Composable
private fun AddSectionDialog(onDismiss: () -> Unit, onAdd: (String, Int, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var months by remember { mutableStateOf("3") }
    var photoPath by remember { mutableStateOf<String?>(null) }

    val pickAndCrop = rememberPhotoCropper { path ->
        if (path != null) { ImageStore.delete(photoPath); photoPath = path }
    }
    val dismissAndClean = { ImageStore.delete(photoPath); onDismiss() }

    AlertDialog(
        onDismissRequest = dismissAndClean,
        confirmButton = {
            val m = months.toIntOrNull() ?: 0
            TextButton(
                onClick = { onAdd(name, m * 30, photoPath) },
                enabled = name.isNotBlank() && m > 0,
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = dismissAndClean) { Text("Cancel") } },
        title = { Text("Add time cycle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionPhoto(photoPath, size = 56.dp)
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = pickAndCrop) {
                        Text(if (photoPath == null) "Add photo" else "Change photo")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Name e.g. Close family") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    months, { months = it.filter(Char::isDigit) },
                    label = { Text("Call everyone once every … months") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { months = "2" }, label = { Text("2 months") })
                    AssistChip(onClick = { months = "3" }, label = { Text("3 months") })
                }
            }
        },
    )
}

/** Edit a time cycle's name and period later, view/remove its people, or delete it. */
@Composable
private fun EditSectionDialog(
    section: Section,
    repo: Repository,
    onDismiss: () -> Unit,
    onSave: (String, Int, String?) -> Unit,
    onDelete: () -> Unit,
) {
    val originalPhoto = remember { section.photoPath }
    var name by remember { mutableStateOf(section.name) }
    var months by remember { mutableStateOf((section.periodDays / 30).coerceAtLeast(1).toString()) }
    var photoPath by remember { mutableStateOf(section.photoPath) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    // Staged removals: people are only really deleted when the user taps Save,
    // so pressing Cancel restores everyone exactly as before.
    val originalMembers = remember { repo.people.filter { it.sectionId == section.id } }
    var removedIds by remember { mutableStateOf(setOf<String>()) }
    val visibleMembers = originalMembers.filterNot { it.id in removedIds }

    val pickAndCrop = rememberPhotoCropper { path ->
        if (path != null) {
            if (photoPath != originalPhoto) ImageStore.delete(photoPath)
            photoPath = path
        }
    }
    // On cancel: drop any new photo file and forget staged removals (nothing deleted).
    val dismissAndClean = {
        if (photoPath != originalPhoto) ImageStore.delete(photoPath)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = dismissAndClean,
        confirmButton = {
            val m = months.toIntOrNull() ?: 0
            TextButton(
                onClick = {
                    removedIds.forEach { repo.deletePerson(it) }   // commit removals now
                    onSave(name, m * 30, photoPath)
                },
                enabled = name.isNotBlank() && m > 0,
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = dismissAndClean) { Text("Cancel") } },
        title = { Text("Edit time cycle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionPhoto(photoPath, size = 56.dp)
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = pickAndCrop) {
                        Text(if (photoPath == null) "Add photo" else "Change photo")
                    }
                    if (photoPath != null) {
                        TextButton(onClick = {
                            if (photoPath != originalPhoto) ImageStore.delete(photoPath)
                            photoPath = null
                        }) { Text("Remove") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    months, { months = it.filter(Char::isDigit) },
                    label = { Text("Call everyone once every … months") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { months = "2" }, label = { Text("2 months") })
                    AssistChip(onClick = { months = "3" }, label = { Text("3 months") })
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showMembers = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.People, null)
                    Spacer(Modifier.width(8.dp))
                    Text("People in this cycle (${visibleMembers.size})")
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                ) {
                    Icon(Icons.Default.Delete, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete this time cycle")
                }
            }
        },
    )

    if (showMembers) {
        AlertDialog(
            onDismissRequest = { showMembers = false },
            confirmButton = { TextButton(onClick = { showMembers = false }) { Text("Done") } },
            title = { Text("People in ${section.name}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (visibleMembers.isEmpty()) {
                        Text("No one is in this time cycle yet.")
                    }
                    visibleMembers.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(p.name, p.photoPath, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyLarge)
                                if (!p.phone.isNullOrBlank()) {
                                    Text(p.phone, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { removedIds = removedIds + p.id }) {
                                Icon(Icons.Default.PersonRemove, "Remove ${p.name}",
                                    tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    // Let the user undo staged removals before saving.
                    if (removedIds.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${removedIds.size} marked for removal — they're deleted only when you tap Save.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { removedIds = emptySet() }) {
                            Icon(Icons.Default.Undo, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Undo removals")
                        }
                    }
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            title = { Text("Delete ${section.name}?") },
            text = {
                Text(
                    if (originalMembers.isNotEmpty())
                        "This also removes the ${originalMembers.size} ${if (originalMembers.size == 1) "person" else "people"} " +
                            "in it and their call history. This can't be undone."
                    else "This can't be undone."
                )
            },
        )
    }
}

// ----------------------------------------------------------------- Settings
@Composable
private fun SettingsScreen(repo: Repository, refresh: () -> Unit) {
    val context = LocalContext.current
    val s = repo.settings

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))

        Card {
            Column(Modifier.padding(16.dp)) {
                Text("Daily reminder time", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(timeLabel(s.hour, s.minute), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    TimePickerDialog(context, { _, h, m ->
                        repo.updateSettings(h, m)
                        AlarmScheduler.schedule(context)
                        refresh()
                    }, s.hour, s.minute, false).show()
                }) { Text("Change time") }
            }
        }

        Spacer(Modifier.height(16.dp))
        Card {
            Column(Modifier.padding(16.dp)) {
                Text("Permissions", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "For reminders to fire on time, allow notifications and exact alarms for KinTouch.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}"))
                    )
                }) { Text("Open app settings") }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                    }) { Text("Allow exact alarms") }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Card {
            Column(Modifier.padding(16.dp)) {
                Text("How it works", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "• One relative per day, chosen by urgency with a random twist.\n" +
                        "• If one-a-day can't beat everyone's deadline, some days jump to 2–3, " +
                        "scattered randomly — never all crammed at the end.\n" +
                        "• Miss a day? That person rolls to tomorrow and the load adjusts.\n" +
                        "• Finish a Time cycle early? It rests until the cycle ends, then repeats.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Max ${Scheduler.MAX_PER_DAY} relatives suggested on any single day.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ Avatar
/**
 * Circular profile picture. Shows the photo if one is set, otherwise a coloured
 * circle with the person's initials. Fixed [size] in dp keeps it crisp and
 * consistent on every screen density / device size.
 */
@Composable
private fun Avatar(
    name: String,
    photoPath: String?,
    size: Dp = 48.dp,
    onClick: (() -> Unit)? = null,
) {
    var mod = Modifier.size(size).clip(CircleShape)
        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape)
    if (onClick != null) mod = mod.clickable { onClick() }
    val hasPhoto = !photoPath.isNullOrBlank() && remember(photoPath) { File(photoPath!!).exists() }
    Box(
        mod.background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (hasPhoto) {
            AsyncImage(
                model = File(photoPath!!),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                initials(name),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun initials(name: String): String =
    name.trim().split(" ").filter { it.isNotBlank() }
        .take(2).joinToString("") { it.first().uppercase() }.ifBlank { "?" }

// ------------------------------------------------------------------ helpers
private fun monthsLabel(days: Int): String {
    val m = days / 30
    return if (m * 30 == days && m > 0) "$m month${if (m == 1) "" else "s"}" else "$days days"
}

private fun timeLabel(h: Int, m: Int): String {
    val ampm = if (h < 12) "AM" else "PM"
    val h12 = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
    return "%d:%02d %s".format(h12, m, ampm)
}
