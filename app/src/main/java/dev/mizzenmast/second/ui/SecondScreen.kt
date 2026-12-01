@file:OptIn(ExperimentalMaterial3Api::class)

package dev.mizzenmast.second.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardAlt
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.mizzenmast.second.data.AccountStorage
import dev.mizzenmast.second.data.OtpAuthParser
import dev.mizzenmast.second.data.Settings
import dev.mizzenmast.second.data.TotpAccount
import dev.mizzenmast.second.totp.TotpGenerator
import dev.mizzenmast.second.ui.components.TotpCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Search only earns its place once the list is longer than about a screen. */
private const val SEARCH_MIN_ACCOUNTS = 5

@Composable
fun SecondScreen(
    settings: Settings,
    foreground: Boolean,
    incomingUri: String?,
    onIncomingHandled: () -> Unit,
    onExternalFlow: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storage = remember { AccountStorage(context) }
    val snackbars = remember { SnackbarHostState() }

    // null = still reading from disk. Starting from an empty list made every
    // launch flash the "Add your first account" screen before the real list
    // arrived, which looked like the accounts had been lost.
    var accounts by remember { mutableStateOf<List<TotpAccount>?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    suspend fun reload() { accounts = storage.getAccounts() }

    LaunchedEffect(Unit) { reload() }

    // Tick on the second boundary, and only while visible. A plain
    // delay(1000) drifted, so a new code could show up to a second late, and
    // the loop kept running with the screen off.
    LaunchedEffect(foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) {
            val t = System.currentTimeMillis()
            now = t
            delay(1000L - t % 1000L)
        }
    }

    // A link has to land on the list, not behind Settings.
    LaunchedEffect(incomingUri) { if (incomingUri != null) showSettings = false }

    // System back from Settings goes to the list; before, it closed the app.
    BackHandler(enabled = showSettings) { showSettings = false }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbars) }
    ) { padding ->
        AnimatedContent(
            targetState = showSettings,
            transitionSpec = {
                if (targetState) {
                    (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 6 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 3 } + fadeOut())
                }
            },
            label = "screen"
        ) { settingsOpen ->
            if (settingsOpen) {
                SettingsScreen(
                    modifier = Modifier.padding(padding),
                    settings = settings,
                    storage = storage,
                    snackbars = snackbars,
                    onExternalFlow = onExternalFlow,
                    onChanged = {
                        onSettingsChanged()
                        scope.launch { reload() }
                    },
                    onBack = { showSettings = false }
                )
            } else {
                AccountList(
                    modifier = Modifier.padding(padding),
                    storage = storage,
                    accounts = accounts,
                    now = now,
                    snackbars = snackbars,
                    incomingUri = incomingUri,
                    onIncomingHandled = onIncomingHandled,
                    onExternalFlow = onExternalFlow,
                    onReload = { scope.launch { reload() } },
                    onOpenSettings = { showSettings = true }
                )
            }
        }
    }
}

@Composable
private fun AccountList(
    modifier: Modifier,
    storage: AccountStorage,
    accounts: List<TotpAccount>?,
    now: Long,
    snackbars: SnackbarHostState,
    incomingUri: String?,
    onIncomingHandled: () -> Unit,
    onExternalFlow: () -> Unit,
    onReload: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var copiedId by remember { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TotpAccount?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<TotpAccount?>(null) }
    var pendingImport by remember { mutableStateOf<TotpAccount?>(null) }

    val loaded = accounts != null
    val list = accounts.orEmpty()
    val canSearch = list.size >= SEARCH_MIN_ACCOUNTS
    val searchOpen = searching && canSearch
    val filtering = searchOpen && query.isNotBlank()

    fun closeSearch() {
        searching = false
        query = ""
    }

    // System back closes the search before it does anything else.
    BackHandler(enabled = searchOpen) { closeSearch() }

    LaunchedEffect(copiedId) {
        if (copiedId != null) {
            delay(1200)
            copiedId = null
        }
    }

    fun toast(message: String) {
        scope.launch {
            // Replace, don't queue: three quick actions shouldn't mean a
            // snackbar parade.
            snackbars.currentSnackbarData?.dismiss()
            snackbars.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    fun add(account: TotpAccount) {
        scope.launch {
            val duplicate = storage.getAccounts()
                .any { it.secret.equals(account.secret, ignoreCase = true) }

            if (duplicate) {
                toast("${account.issuer} is already in Second")
            } else {
                storage.addAccount(account)
                onReload()
                toast("${account.issuer} added")
            }
        }
    }

    fun remove(account: TotpAccount) {
        scope.launch {
            val index = storage.getAccounts().indexOfFirst { it.id == account.id }
            storage.deleteAccount(account.id)
            onReload()
            snackbars.currentSnackbarData?.dismiss()
            val result = snackbars.showSnackbar(
                message = "Removed ${account.issuer}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                // Back where it was, not at the bottom of the list.
                storage.insertAt(index, account)
                onReload()
            }
        }
    }

    fun scan() {
        // Tells MainActivity this hand-off is ours, so app lock doesn't
        // slam shut while the scanner is open.
        onExternalFlow()

        GmsBarcodeScanning.getClient(context)
            .startScan()
            .addOnSuccessListener { barcode: Barcode ->
                val account = barcode.rawValue?.let(OtpAuthParser::parse)
                if (account == null) toast("That isn't a TOTP QR code") else add(account)
            }
            .addOnFailureListener { toast("Couldn't scan that code") }
    }

    // An otpauth:// link from another app. Always confirmed first: a link
    // shouldn't be able to put a code in your list without you seeing it.
    LaunchedEffect(incomingUri) {
        val uri = incomingUri ?: return@LaunchedEffect
        onIncomingHandled()
        val parsed = OtpAuthParser.parse(uri)
        if (parsed == null) toast("That link isn't a valid TOTP setup") else pendingImport = parsed
    }

    val visible = remember(accounts, query, searchOpen) {
        if (!searchOpen || query.isBlank()) {
            list
        } else {
            list.filter {
                it.issuer.contains(query, ignoreCase = true) ||
                    it.accountName.contains(query, ignoreCase = true)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header(
                accountCount = accounts?.size,
                searching = searchOpen,
                query = query,
                onQueryChange = { query = it },
                onOpenSearch = { searching = true },
                onCloseSearch = ::closeSearch,
                onOpenSettings = onOpenSettings,
                canSearch = canSearch
            )

            when {
                !loaded -> Box(modifier = Modifier.fillMaxSize())

                list.isEmpty() -> EmptyState(onAdd = { showAddSheet = true })

                visible.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = "Nothing matches \u201C$query\u201D",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 48.dp)
                    )
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    // Room for the FAB (56) + its margins (16 + 16).
                    contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(items = visible, key = { it.id }) { account ->
                        val index = list.indexOfFirst { it.id == account.id }
                        TotpCard(
                            modifier = Modifier.animateItem(),
                            account = account,
                            code = TotpGenerator.generate(account, now),
                            secondsRemaining = TotpGenerator.secondsRemaining(account, now),
                            progress = TotpGenerator.progress(account, now),
                            copied = copiedId == account.id,
                            // Moving inside a filtered view would reorder the
                            // full list in ways you can't see, so it's off.
                            canMoveUp = !filtering && index > 0,
                            canMoveDown = !filtering && index in 0 until list.lastIndex,
                            onCopy = {
                                copyToClipboard(context, TotpGenerator.generate(account, now))
                                copiedId = account.id
                            },
                            onEdit = { editing = account },
                            onDelete = { pendingDelete = account },
                            onMoveUp = { scope.launch { storage.move(account.id, up = true); onReload() } },
                            onMoveDown = { scope.launch { storage.move(account.id, up = false); onReload() } }
                        )
                    }
                }
            }
        }

        // One add affordance, and only when the empty state isn't already offering one.
        AnimatedVisibility(
            visible = loaded && list.isNotEmpty(),
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            FloatingActionButton(
                onClick = { showAddSheet = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.medium
            ) {
                Icon(imageVector = Icons.Outlined.Add, contentDescription = "Add account")
            }
        }
    }

    if (showAddSheet) {
        AddAccountSheet(
            onDismiss = { showAddSheet = false },
            onScan = { showAddSheet = false; scan() },
            onManual = { showAddSheet = false; creating = true }
        )
    }

    if (creating) {
        AccountSheet(
            existing = null,
            onDismiss = { creating = false },
            onSave = { creating = false; add(it) }
        )
    }

    editing?.let { account ->
        AccountSheet(
            existing = account,
            onDismiss = { editing = null },
            onSave = { updated ->
                editing = null
                scope.launch {
                    storage.updateAccount(updated)
                    onReload()
                    toast("Saved")
                }
            }
        )
    }

    pendingDelete?.let { account ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove ${account.issuer}?") },
            text = {
                Text(
                    "You'll stop being able to sign in to this account unless you have " +
                        "its recovery codes or a backup."
                )
            },
            confirmButton = {
                TextButton(onClick = { pendingDelete = null; remove(account) }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    pendingImport?.let { account ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Add ${account.issuer}?") },
            text = {
                Text(
                    "${account.accountName}\n\nOnly add codes for accounts you set up " +
                        "yourself. A link from someone else could be a trick."
                )
            },
            confirmButton = {
                TextButton(onClick = { pendingImport = null; add(account) }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun Header(
    accountCount: Int?,
    searching: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    canSearch: Boolean
) {
    // Same outer padding in both states so nothing jumps when search opens.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (searching) {
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                onClose = onCloseSearch,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "Second",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .padding(bottom = 7.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }

                if (accountCount != null) {
                    Text(
                        text = when (accountCount) {
                            0 -> "Authenticator"
                            1 -> "1 account"
                            else -> "$accountCount accounts"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Plain 48dp icon buttons: the standard target size and no
            // decoration competing with the title.
            if (canSearch) {
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search accounts",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

/**
 * A pill-shaped field that takes over the header: back arrow on the left
 * closes it, an X clears the text, the keyboard's search key dismisses the
 * keyboard, and system back closes the whole thing.
 */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        placeholder = { Text("Search accounts") },
        leadingIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Close search"
                )
            }
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(imageVector = Icons.Outlined.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
    )
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    // The Scaffold already pads for the system bars; adding
    // navigationBarsPadding() on top of it double-counted the inset.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "2",
                fontSize = 44.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Your codes.\nOne place.",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Scan a QR code from any site's two-factor setup, or type the secret in by hand.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onAdd,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
        ) {
            Icon(imageVector = Icons.Outlined.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Add your first account", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AddAccountSheet(
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            Text(
                text = "Add an account",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(20.dp))

            AddOption(
                icon = Icons.Outlined.QrCodeScanner,
                title = "Scan a QR code",
                subtitle = "The usual way — point at the setup code",
                onClick = onScan
            )

            Spacer(modifier = Modifier.height(12.dp))

            AddOption(
                icon = Icons.Outlined.KeyboardAlt,
                title = "Enter a setup key",
                subtitle = "Type the secret if there's no QR code",
                onClick = onManual
            )
        }
    }
}

@Composable
private fun AddOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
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

/**
 * Add and edit share one sheet. When editing, the secret is left alone —
 * changing it would silently make a different account, which is never what
 * someone fixing a typo in an issuer name meant.
 *
 * The keyboard's last key is Done and submits, and the sheet lifts above the
 * keyboard (edge-to-edge no longer resizes the window for us).
 */
@Composable
private fun AccountSheet(
    existing: TotpAccount?,
    onDismiss: () -> Unit,
    onSave: (TotpAccount) -> Unit
) {
    var issuer by remember { mutableStateOf(existing?.issuer.orEmpty()) }
    var accountName by remember { mutableStateOf(existing?.accountName.orEmpty()) }
    var secret by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val firstField = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstField.requestFocus() }

    fun submit() {
        val cleanSecret = secret.replace(" ", "").replace("-", "").uppercase()
        when {
            issuer.isBlank() -> error = "Give it a name so you can find it later."
            accountName.isBlank() -> error = "Which account is this for?"
            existing == null && !TotpGenerator.isValidSecret(cleanSecret) ->
                error = "That doesn't look like a valid setup key."

            else -> onSave(
                existing?.copy(
                    issuer = issuer.trim(),
                    accountName = accountName.trim()
                ) ?: TotpAccount(
                    issuer = issuer.trim(),
                    accountName = accountName.trim(),
                    secret = cleanSecret
                )
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Open straight to full height: it holds a keyboard-driven form.
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            Text(
                text = if (existing == null) "Enter a setup key" else "Edit ${existing.issuer}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(18.dp))

            SheetField(
                value = issuer,
                onValueChange = { issuer = it; error = null },
                label = "Service",
                placeholder = "GitHub",
                modifier = Modifier.focusRequester(firstField)
            )

            Spacer(modifier = Modifier.height(12.dp))

            SheetField(
                value = accountName,
                onValueChange = { accountName = it; error = null },
                label = "Account",
                placeholder = "you@example.com",
                imeAction = if (existing == null) ImeAction.Next else ImeAction.Done,
                onDone = ::submit
            )

            if (existing == null) {
                Spacer(modifier = Modifier.height(12.dp))

                SheetField(
                    value = secret,
                    onValueChange = { secret = it; error = null },
                    label = "Setup key",
                    placeholder = "JBSWY3DPEHPK3PXP",
                    uppercase = true,
                    imeAction = ImeAction.Done,
                    onDone = ::submit
                )
            }

            error?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 15.dp)
            ) {
                Text(
                    text = if (existing == null) "Add account" else "Save changes",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    uppercase: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(
            capitalization = if (uppercase) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth()
    )
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("Verification code", text)
    // Marks the clip sensitive so Android 13+ doesn't show the code in the
    // clipboard preview toast.
    clip.description.extras = android.os.PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    clipboard.setPrimaryClip(clip)
}
