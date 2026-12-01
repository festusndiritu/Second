@file:OptIn(ExperimentalMaterial3Api::class)

package dev.mizzenmast.second.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.mizzenmast.second.data.AccountStorage
import dev.mizzenmast.second.data.BackupCrypto
import dev.mizzenmast.second.data.BackupKeyStore
import dev.mizzenmast.second.data.DriveBackupManager
import dev.mizzenmast.second.data.Settings
import dev.mizzenmast.second.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class DriveJob { BACKUP, RESTORE }

private enum class BackupJob { DRIVE_BACKUP, FILE_EXPORT }

/** Why the password dialog is open. */
private sealed interface PasswordRequest {
    /** Choose (or change) the backup password; [thenRun] is the backup that needed it. */
    class Create(val thenRun: BackupJob?) : PasswordRequest

    /** The backup in [payload] can't be opened without a typed password. */
    class Restore(val payload: String) : PasswordRequest
}

@Composable
fun SettingsScreen(
    modifier: Modifier,
    settings: Settings,
    storage: AccountStorage,
    snackbars: SnackbarHostState,
    onExternalFlow: () -> Unit,
    onChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drive = remember { DriveBackupManager(context) }
    val keyStore = remember { BackupKeyStore(context) }

    var themeMode by remember { mutableStateOf(settings.themeMode) }
    var dynamicColor by remember { mutableStateOf(settings.dynamicColor) }
    var appLock by remember { mutableStateOf(settings.appLockEnabled) }
    var blockScreenshots by remember { mutableStateOf(settings.blockScreenshots) }
    var lastBackup by remember { mutableStateOf(settings.lastDriveBackup) }
    var passwordSet by remember { mutableStateOf(keyStore.load() != null) }

    var busy by remember { mutableStateOf<String?>(null) }
    var passwordRequest by remember { mutableStateOf<PasswordRequest?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }

    // Held only while Google's consent screen is up.
    var heldDriveJob by remember { mutableStateOf<DriveJob?>(null) }
    var pendingFileExport by remember { mutableStateOf<String?>(null) }

    val biometricsAvailable = remember { canAuthenticate(context) }

    fun say(message: String) {
        scope.launch {
            snackbars.currentSnackbarData?.dismiss()
            snackbars.showSnackbar(message)
        }
    }

    // ---- restore -----------------------------------------------------------

    suspend fun applyRestore(json: String) {
        val incoming = BackupCrypto.jsonToAccounts(json)
        val (merged, added) = BackupCrypto.merge(storage.getAccounts(), incoming)
        storage.replaceAll(merged)
        onChanged()
        say(
            when (added) {
                0 -> "Everything in that backup was already here"
                1 -> "Restored 1 account"
                else -> "Restored $added accounts"
            }
        )
    }

    /**
     * Try the stored key first: a backup this phone made opens with no
     * password at all. Only if that doesn't fit (new phone, different
     * password) do we ask, and only now that we have the file in hand.
     */
    suspend fun beginRestore(payload: String) {
        val stored = keyStore.load()
        val salt = BackupCrypto.saltOf(payload)

        if (salt == null) {
            say("That doesn't look like a Second backup")
            return
        }

        if (stored != null && stored.salt.contentEquals(salt)) {
            val json = runCatching {
                withContext(Dispatchers.Default) { BackupCrypto.decrypt(payload, stored) }
            }.getOrNull()

            if (json != null) {
                runCatching { applyRestore(json) }.onFailure { say("That backup is damaged") }
                return
            }
        }

        passwordError = null
        passwordRequest = PasswordRequest.Restore(payload)
    }

    suspend fun restoreWithPassword(payload: String, password: CharArray) {
        busy = "Restoring\u2026"
        try {
            val salt = BackupCrypto.saltOf(payload) ?: throw BackupCrypto.WrongPasswordException()
            val key = withContext(Dispatchers.Default) { BackupCrypto.keyFromPassword(password, salt) }
            val json = withContext(Dispatchers.Default) { BackupCrypto.decrypt(payload, key) }

            // First time on this phone: the password just proved itself, so
            // keep its key and later backups need no typing.
            if (keyStore.load() == null) {
                keyStore.store(key)
                passwordSet = true
            }

            passwordRequest = null
            applyRestore(json)
        } catch (_: BackupCrypto.WrongPasswordException) {
            passwordError = "That password doesn't open this backup."
        } catch (_: Exception) {
            passwordRequest = null
            say("That backup is damaged")
        } finally {
            busy = null
        }
    }

    // ---- Drive -------------------------------------------------------------

    suspend fun runDrive(job: DriveJob, token: String?) {
        busy = if (job == DriveJob.BACKUP) "Backing up\u2026" else "Restoring\u2026"
        try {
            val accessToken = token ?: drive.accessToken()

            if (job == DriveJob.BACKUP) {
                val key = keyStore.load() ?: error("Choose a backup password first")
                val payload = withContext(Dispatchers.Default) {
                    BackupCrypto.encrypt(BackupCrypto.accountsToJson(storage.getAccounts()), key)
                }
                drive.upload(accessToken, payload)
                settings.lastDriveBackup = System.currentTimeMillis()
                lastBackup = settings.lastDriveBackup
                say("Backed up to Drive")
            } else {
                val payload = drive.download(accessToken)
                busy = null
                if (payload == null) say("No backup found in Drive yet") else beginRestore(payload)
            }
        } catch (consent: DriveBackupManager.ConsentRequired) {
            throw consent
        } catch (e: Exception) {
            say(e.message ?: "Couldn't reach Google Drive")
        } finally {
            busy = null
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val job = heldDriveJob
        heldDriveJob = null

        val token = drive.tokenFromConsentResult(result.data)
        if (job == null || token == null) {
            busy = null
            say("Drive access wasn't granted")
        } else {
            scope.launch { runDrive(job, token) }
        }
    }

    fun startDrive(job: DriveJob) {
        scope.launch {
            try {
                runDrive(job, null)
            } catch (consent: DriveBackupManager.ConsentRequired) {
                heldDriveJob = job
                busy = null
                onExternalFlow()
                consentLauncher.launch(IntentSenderRequest.Builder(consent.intentSender).build())
            }
        }
    }

    // ---- files -------------------------------------------------------------

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val payload = pendingFileExport
        pendingFileExport = null
        if (uri == null || payload == null) return@rememberLauncherForActivityResult

        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray()) }
                        ?: error("no stream")
                }
            }.onSuccess { say("Backup file saved") }
                .onFailure { say("Couldn't write that file") }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        scope.launch {
            val payload = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }
            }.getOrNull()

            if (payload == null) say("Couldn't read that file") else beginRestore(payload)
        }
    }

    // ---- backup entry points ----------------------------------------------

    fun startBackup(job: BackupJob) {
        when (job) {
            BackupJob.DRIVE_BACKUP -> startDrive(DriveJob.BACKUP)

            BackupJob.FILE_EXPORT -> scope.launch {
                val key = keyStore.load() ?: return@launch
                pendingFileExport = withContext(Dispatchers.Default) {
                    BackupCrypto.encrypt(BackupCrypto.accountsToJson(storage.getAccounts()), key)
                }
                onExternalFlow()
                exportLauncher.launch("second-backup-${LocalDate.now()}.enc")
            }
        }
    }

    /** First backup ever asks for a password; every one after that just runs. */
    fun requestBackup(job: BackupJob) {
        if (keyStore.load() != null) {
            startBackup(job)
        } else {
            passwordError = null
            passwordRequest = PasswordRequest.Create(thenRun = job)
        }
    }

    val working = busy != null

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 12.dp, end = 20.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
            }

            SectionLabel("Appearance")

            Group {
                ThemePicker(
                    selected = themeMode,
                    onSelect = {
                        themeMode = it
                        settings.themeMode = it
                        onChanged()
                    }
                )

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ToggleRow(
                        title = "Use wallpaper colours",
                        subtitle = "Swaps Second's lime for your system palette",
                        checked = dynamicColor,
                        onChange = {
                            dynamicColor = it
                            settings.dynamicColor = it
                            onChanged()
                        }
                    )
                }
            }

            SectionLabel("Security")

            Group {
                ToggleRow(
                    title = "Require unlock",
                    subtitle = if (biometricsAvailable) {
                        "Ask for your fingerprint or PIN whenever Second opens"
                    } else {
                        "Set up a screen lock on your phone first"
                    },
                    checked = appLock,
                    enabled = biometricsAvailable,
                    onChange = {
                        appLock = it
                        settings.appLockEnabled = it
                        onChanged()
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Block screenshots",
                    subtitle = "Also hides your codes in the app switcher",
                    checked = blockScreenshots,
                    onChange = {
                        blockScreenshots = it
                        settings.blockScreenshots = it
                        onChanged()
                    }
                )
            }

            SectionLabel("Backup")

            Text(
                text = "Backups are encrypted on this phone with a password only you know. " +
                    "You set it once; after that, backing up is one tap. Google stores the " +
                    "scrambled file and can't read it \u2014 which also means nobody can " +
                    "recover it if you forget the password.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Group {
                ActionRow(
                    icon = Icons.Outlined.CloudUpload,
                    title = "Back up to Google Drive",
                    subtitle = if (lastBackup == 0L) {
                        "Not backed up yet"
                    } else {
                        "Last backup " + DateUtils.getRelativeTimeSpanString(lastBackup)
                    },
                    enabled = !working,
                    onClick = { requestBackup(BackupJob.DRIVE_BACKUP) }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ActionRow(
                    icon = Icons.Outlined.CloudDownload,
                    title = "Restore from Google Drive",
                    subtitle = "Adds anything missing, keeps what's already here",
                    enabled = !working,
                    onClick = { startDrive(DriveJob.RESTORE) }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ActionRow(
                    icon = Icons.Outlined.FileDownload,
                    title = "Save a backup file",
                    subtitle = "Keep it wherever you like",
                    enabled = !working,
                    onClick = { requestBackup(BackupJob.FILE_EXPORT) }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ActionRow(
                    icon = Icons.Outlined.FileUpload,
                    title = "Restore from a file",
                    subtitle = "Pick a backup you saved earlier",
                    enabled = !working,
                    onClick = {
                        onExternalFlow()
                        importLauncher.launch(arrayOf("*/*"))
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ActionRow(
                    icon = Icons.Outlined.Key,
                    title = "Backup password",
                    subtitle = if (passwordSet) {
                        "Set \u2014 tap to change"
                    } else {
                        "Not set \u2014 you'll choose one with your first backup"
                    },
                    enabled = !working,
                    onClick = {
                        passwordError = null
                        passwordRequest = PasswordRequest.Create(thenRun = null)
                    }
                )
            }
        }

        busy?.let { message ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(24.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(text = message, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    passwordRequest?.let { request ->
        val creating = request is PasswordRequest.Create

        PasswordDialog(
            creating = creating,
            changing = creating && passwordSet,
            externalError = passwordError,
            onEdited = { passwordError = null },
            onDismiss = { passwordRequest = null },
            onConfirm = { password ->
                when (request) {
                    is PasswordRequest.Create -> {
                        passwordRequest = null
                        scope.launch {
                            busy = "Securing\u2026"
                            withContext(Dispatchers.Default) { keyStore.setPassword(password) }
                            busy = null
                            passwordSet = true
                            request.thenRun?.let(::startBackup) ?: say("Backup password saved")
                        }
                    }

                    is PasswordRequest.Restore ->
                        scope.launch { restoreWithPassword(request.payload, password) }
                }
            }
        )
    }
}

@Composable
private fun PasswordDialog(
    creating: Boolean,
    changing: Boolean,
    externalError: String?,
    onEdited: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit
) {
    // Secure text fields hold their text in a TextFieldState, which keeps it
    // as a CharSequence rather than copying it into Strings on every key.
    val password = rememberTextFieldState()
    val repeat = rememberTextFieldState()
    var visible by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    // Typing clears any error that was showing.
    LaunchedEffect(password, repeat) {
        snapshotFlow { password.text to repeat.text }.drop(1).collect {
            localError = null
            onEdited()
        }
    }

    val obfuscation = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden

    fun submit() {
        val typed = password.text
        when {
            typed.isEmpty() -> localError = "Enter your password."
            creating && typed.length < 8 -> localError = "Use at least 8 characters."
            creating && !typed.contentEquals(repeat.text) -> localError = "Those don't match."
            else -> onConfirm(CharArray(typed.length) { typed[it] })
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (creating) "Choose a backup password" else "Enter your backup password")
        },
        text = {
            Column {
                Text(
                    text = when {
                        changing -> "Used for backups from now on. Backups you already made " +
                            "still need the old password."

                        creating -> "You'll only enter this once. You'll need it again to " +
                            "restore on a new phone, and there's no reset."

                        else -> "This backup was made with a password this phone doesn't " +
                            "have saved."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedSecureTextField(
                    state = password,
                    label = { Text("Password") },
                    shape = MaterialTheme.shapes.small,
                    textObfuscationMode = obfuscation,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (creating) ImeAction.Next else ImeAction.Done
                    ),
                    // Next moves on to "Repeat"; Done on a single field submits.
                    onKeyboardAction = KeyboardActionHandler { performDefaultAction ->
                        if (creating) performDefaultAction() else submit()
                    },
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (visible) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                )

                if (creating) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedSecureTextField(
                        state = repeat,
                        label = { Text("Repeat password") },
                        shape = MaterialTheme.shapes.small,
                        textObfuscationMode = obfuscation,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        onKeyboardAction = KeyboardActionHandler { submit() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                (externalError ?: localError)?.let {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::submit) {
                Text(if (creating) "Save" else "Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 22.dp, top = 24.dp, bottom = 10.dp)
            .semantics { heading() }
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column { content() }
    }
}

/** The whole row toggles, not just the small switch at the end of it. */
@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onChange
            )
            .heightIn(min = 64.dp)
            .padding(start = 18.dp, top = 12.dp, end = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // The row handles the tap; the switch just displays state.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Three-up segmented control — one tap, no dropdown, no dialog. */
@Composable
private fun ThemePicker(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit
) {
    Column(modifier = Modifier.padding(18.dp)) {
        Text(
            text = "Theme",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ThemeMode.entries.forEach { mode ->
                val active = mode == selected
                Surface(
                    selected = active,
                    onClick = { onSelect(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.RadioButton },
                    shape = MaterialTheme.shapes.small,
                    color = if (active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    // 48dp tall: the minimum comfortable touch target.
                    Box(
                        modifier = Modifier.heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}
