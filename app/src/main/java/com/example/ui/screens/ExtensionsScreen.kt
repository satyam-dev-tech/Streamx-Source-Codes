@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.StreamXApp
import com.example.model.CloudStreamPluginManifest
import com.example.model.ExtensionCompatibility
import com.example.model.ExtensionPlugin
import com.example.model.ExtensionRepo
import com.example.model.RepoValidationResult
import com.example.model.isExecutable
import com.example.extension.ProviderState
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXPink
import com.example.ui.theme.StreamXPurple
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ExtensionsScreen(
    onBackClick: () -> Unit
) {
    val app = StreamXApp.instance
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Installed Extensions", "Repositories", "Add CloudStream Repo")

    val installedPlugins by app.extensionManager.installedPlugins.collectAsState(initial = emptyList())
    val installedIds = remember(installedPlugins) { installedPlugins.map { it.id }.toSet() }
    val availableRepos by app.extensionManager.availableRepos.collectAsState(initial = emptyList())
    val validationResult by app.extensionManager.lastValidationResult.collectAsState(initial = RepoValidationResult.Idle)
    val providerStatuses by app.extensionManager.providerStatuses.collectAsState(initial = emptyMap())
    val autoInstall by app.preferences.autoInstallExtensions.collectAsState(initial = false)
    var isHealthRunning by remember { mutableStateOf(false) }
    var lastHealthMessage by remember { mutableStateOf<String?>(null) }

    // Manual extension picker state (never auto-downloads everything unless user opts in!)
    var pluginSearchQuery by remember { mutableStateOf("") }
    var installingPluginIds by remember { mutableStateOf(setOf<String>()) }
    var browsingRepo by remember { mutableStateOf<ExtensionRepo?>(null) }
    var browsingRepoPlugins by remember { mutableStateOf<List<CloudStreamPluginManifest>>(emptyList()) }
    var isLoadingRepoPlugins by remember { mutableStateOf(false) }

    val registeredCount = providerStatuses.values.count { it.state == ProviderState.REGISTERED }
    val failedCount = providerStatuses.values.count {
        it.state == ProviderState.FAILED || it.state == ProviderState.UNSUPPORTED
    }

    // Repo input state
    var repoUrlInput by remember { mutableStateOf("") }
    var isAutoValidating by remember { mutableStateOf(false) }

    // Auto-validate whenever user pastes/changes repo URL (debounced)
    LaunchedEffect(repoUrlInput) {
        val trimmed = repoUrlInput.trim()
        if (trimmed.length > 8 && (trimmed.startsWith("http://") || trimmed.startsWith("https://") ||
                trimmed.startsWith("cloudstreamrepo://") || trimmed.contains("github.com") || trimmed.contains("gitlab.com"))
        ) {
            isAutoValidating = true
            delay(600) // Debounce
            app.extensionManager.validateRepositoryUrl(trimmed)
            isAutoValidating = false
        } else if (trimmed.isEmpty()) {
            app.extensionManager.resetValidation()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
    ) {
        // Top iOS Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.IosBackButton(onClick = onBackClick)

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Extensions",
                    color = StreamXTextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                Text(
                    text = "$registeredCount active · $failedCount unavailable",
                    color = StreamXTextSecondary,
                    fontSize = 12.sp
                )
            }

            com.example.ui.components.IosCircularGlassButton(
                icon = Icons.Default.Refresh,
                contentDescription = "Refresh",
                iconTint = StreamXCyan,
                onClick = {
                    coroutineScope.launch {
                        app.extensionManager.loadPluginsAndRepos()
                        Toast.makeText(context, "Repositories synchronized", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        // Authentic iOS Sliding Segmented Control
        com.example.ui.components.IosSegmentedControl(
            items = listOf("Installed", "Repos", "Add Repo"),
            selectedIndex = selectedTabIndex,
            onItemSelected = { selectedTabIndex = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        when (selectedTabIndex) {
            0 -> {
                // Tab 0: Installed Extensions
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Surface(
                            color = StreamXSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.VerifiedUser,
                                        contentDescription = null,
                                        tint = StreamXCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Provider health",
                                        color = StreamXTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    TextButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                isHealthRunning = true
                                                val results = app.extensionManager.runHealthChecks()
                                                isHealthRunning = false
                                                lastHealthMessage =
                                                    "${results.count { it.state == ProviderState.REGISTERED }} of ${results.size} provider(s) responded."
                                            }
                                        },
                                        enabled = !isHealthRunning
                                    ) {
                                        if (isHealthRunning) {
                                            CircularProgressIndicator(
                                                color = StreamXCyan,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Text("Run check", color = StreamXCyan, fontSize = 12.sp)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "$registeredCount registered search provider(s) • $failedCount unavailable",
                                    color = if (registeredCount > 0) StreamXGreen else StreamXAmber,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Text(
                                    text = "Installed is not the same as working. A provider is counted as a search " +
                                        "provider only after it was initialized and registered.",
                                    color = StreamXTextMuted,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )

                                lastHealthMessage?.let { message ->
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(message, color = StreamXTextSecondary, fontSize = 11.sp)
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Auto-install compatible extensions",
                                            color = StreamXTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Install every executable extension when its repository is added",
                                            color = StreamXTextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    com.example.ui.components.IosToggleSwitch(
                                        checked = autoInstall,
                                        onCheckedChange = { enabled ->
                                            coroutineScope.launch {
                                                app.preferences.setAutoInstallExtensions(enabled)
                                            }
                                        }
                                    )
                                }

                                providerStatuses.values.firstOrNull {
                                    it.state == ProviderState.FAILED || it.state == ProviderState.UNSUPPORTED
                                }?.let { failed ->
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "${failed.name}: ${failed.message}",
                                        color = StreamXAmber,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                        }
                    }

                    if (installedPlugins.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Default.Extension,
                                        contentDescription = null,
                                        tint = StreamXTextMuted,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "No extensions installed",
                                        color = StreamXTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Switch to 'Add CloudStream Repo' tab to paste a repository URL.",
                                        color = StreamXTextMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(installedPlugins, key = { it.id }) { plugin ->
                            ExtensionPluginCard(
                                plugin = plugin,
                                onToggle = { enabled ->
                                    coroutineScope.launch {
                                        app.extensionManager.togglePlugin(plugin.id, enabled)
                                    }
                                },
                                onUninstall = {
                                    coroutineScope.launch {
                                        app.extensionManager.uninstallPlugin(plugin.id)
                                        Toast.makeText(context, "Extension '${plugin.name}' uninstalled", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                // Tab 1: Repositories List & Management
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Button(
                            onClick = { selectedTabIndex = 2 },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StreamXCyan,
                                contentColor = StreamXDarkBg
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("open_add_repo_tab_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Add CloudStream Repository",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    items(availableRepos, key = { it.id }) { repo ->
                        RepositoryCard(
                            repo = repo,
                            onBrowse = {
                                browsingRepo = repo
                                browsingRepoPlugins = emptyList()
                                isLoadingRepoPlugins = true
                                coroutineScope.launch {
                                    browsingRepoPlugins = app.extensionManager.getPluginsForSavedRepo(repo.id)
                                    isLoadingRepoPlugins = false
                                }
                            },
                            onToggle = { enabled ->
                                coroutineScope.launch {
                                    app.extensionManager.toggleRepo(repo.id, enabled)
                                }
                            },
                            onRefresh = {
                                coroutineScope.launch {
                                    val res = app.extensionManager.refreshRepository(repo.id)
                                    res.onSuccess {
                                        Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                                    }.onFailure {
                                        Toast.makeText(context, "Refresh failed: ${it.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onDelete = {
                                coroutineScope.launch {
                                    app.extensionManager.deleteRepository(repo.id)
                                    Toast.makeText(context, "Repository removed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }

            2 -> {
                // Tab 2: Automatic Repository Integration Engine
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Text(
                            text = "Automatic Repository Integration",
                            color = StreamXTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "Paste any CloudStream-compatible repository or GitHub URL. StreamX automatically validates, connects, parses manifests, and registers extensions.",
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }

                    // URL Input Box
                    item {
                        Surface(
                            color = StreamXSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                OutlinedTextField(
                                    value = repoUrlInput,
                                    onValueChange = { repoUrlInput = it },
                                    label = { Text("CloudStream Repository URL") },
                                    placeholder = { Text("https://raw.githubusercontent.com/.../repo.json") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = null,
                                            tint = StreamXCyan
                                        )
                                    },
                                    trailingIcon = {
                                        if (repoUrlInput.isNotEmpty()) {
                                            IconButton(onClick = {
                                                repoUrlInput = ""
                                                app.extensionManager.resetValidation()
                                            }) {
                                                Icon(
                                                    imageVector = Icons.Default.Clear,
                                                    contentDescription = "Clear",
                                                    tint = StreamXTextMuted
                                                )
                                            }
                                        }
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = StreamXCyan,
                                        unfocusedBorderColor = StreamXBorder,
                                        focusedTextColor = StreamXTextPrimary,
                                        unfocusedTextColor = StreamXTextPrimary
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("repo_url_input")
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = "Supports GitHub, raw JSON, GitLab, Codeberg, and cloudstreamrepo:// URLs. Adding a repo will NOT auto-download all extensions — pick only the ones you want.",
                                    color = StreamXTextMuted,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            repoUrlInput = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/refs/heads/builds/repo.json"
                                            coroutineScope.launch {
                                                app.extensionManager.validateRepositoryUrl(repoUrlInput)
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Text("Phisher (builds)", fontSize = 11.sp, color = StreamXPink, fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            repoUrlInput = "https://raw.githubusercontent.com/streamx-app/extensions/main/repo.json"
                                            coroutineScope.launch {
                                                app.extensionManager.validateRepositoryUrl(repoUrlInput)
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Text("StreamX example", fontSize = 11.sp, color = StreamXCyan)
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            val result = app.extensionManager.validateRepositoryUrl(repoUrlInput)
                                            if (result is RepoValidationResult.Success) {
                                                if (autoInstall) {
                                                    app.extensionManager.installRepositoryWithPlugins(
                                                        manifest = result.repoManifest,
                                                        plugins = result.detectedPlugins,
                                                        installAllCompatible = true
                                                    ).onSuccess { summary ->
                                                        Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                                    }
                                                } else {
                                                    app.extensionManager.addRepositoryOnly(
                                                        manifest = result.repoManifest,
                                                        plugins = result.detectedPlugins
                                                    ).onSuccess { summary ->
                                                        Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    enabled = repoUrlInput.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StreamXCyan,
                                        contentColor = StreamXDarkBg
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("validate_connect_button")
                                ) {
                                    if (validationResult is RepoValidationResult.Validating || isAutoValidating) {
                                        CircularProgressIndicator(
                                            color = StreamXDarkBg,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Connecting & Validating...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Validate & Connect", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Validation Result Feedback
                    when (val res = validationResult) {
                        is RepoValidationResult.Idle -> {
                            item {
                                Surface(
                                    color = StreamXSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Public,
                                            contentDescription = null,
                                            tint = StreamXTextMuted,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "Ready to connect",
                                            color = StreamXTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = "Paste a CloudStream repository URL to automatically inspect extensions.",
                                            color = StreamXTextMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        is RepoValidationResult.Validating -> {
                            item {
                                Surface(
                                    color = StreamXSurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXCyan.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(
                                            color = StreamXCyan,
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column {
                                            Text(
                                                text = "Connecting to repository...",
                                                color = StreamXCyan,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = "Fetching manifest & detecting extensions",
                                                color = StreamXTextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        is RepoValidationResult.Error -> {
                            item {
                                Surface(
                                    color = StreamXRed.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXRed),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = "Error",
                                            tint = StreamXRed,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Repository Connection Error",
                                                    color = StreamXRed,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                                if (res.httpCode != null) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        color = StreamXRed.copy(alpha = 0.25f),
                                                        shape = RoundedCornerShape(4.dp)
                                                    ) {
                                                        Text(
                                                            text = "HTTP ${res.httpCode}",
                                                            color = StreamXRed,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = res.message,
                                                color = StreamXTextPrimary,
                                                fontSize = 12.sp
                                            )
                                            if (res.detailedError != null) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = res.detailedError,
                                                    color = StreamXTextMuted,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is RepoValidationResult.Success -> {
                            val repo = res.repoManifest
                            item {
                                Surface(
                                    color = StreamXSurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXCyan),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = StreamXGreen,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = repo.name,
                                                    color = StreamXTextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 16.sp
                                                )
                                            }

                                            Surface(
                                                color = StreamXCyan.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = "v${repo.manifestVersion}.0",
                                                    color = StreamXCyan,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = repo.description,
                                            color = StreamXTextSecondary,
                                            fontSize = 12.sp
                                        )

                                        Spacer(modifier = Modifier.height(10.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${res.detectedPlugins.size} extension(s) detected",
                                                color = StreamXCyan,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = "${res.compatibleCount} compatible",
                                                color = StreamXGreen,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(14.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        val r = app.extensionManager.addRepositoryOnly(
                                                            manifest = repo,
                                                            plugins = res.detectedPlugins
                                                        )
                                                        r.onSuccess {
                                                            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                                            selectedTabIndex = 1
                                                        }.onFailure {
                                                            Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_LONG).show()
                                                        }
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = StreamXCyan,
                                                    contentColor = StreamXDarkBg
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(42.dp)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Save Repo Only", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        val r = app.extensionManager.installRepositoryWithPlugins(
                                                            manifest = repo,
                                                            plugins = res.detectedPlugins,
                                                            installAllCompatible = true
                                                        )
                                                        r.onSuccess {
                                                            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                                                            selectedTabIndex = 0
                                                        }.onFailure {
                                                            Toast.makeText(context, "Install failed: ${it.message}", Toast.LENGTH_LONG).show()
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .height(42.dp)
                                                    .testTag("install_all_button")
                                            ) {
                                                Text("Install All (${res.compatibleCount})", fontSize = 11.5.sp, color = StreamXTextPrimary)
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Detected Extensions (${res.detectedPlugins.size})",
                                        color = StreamXTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                    OutlinedTextField(
                                        value = pluginSearchQuery,
                                        onValueChange = { pluginSearchQuery = it },
                                        placeholder = { Text("Search extensions…", fontSize = 12.sp) },
                                        leadingIcon = {
                                            Icon(Icons.Default.Search, contentDescription = null, tint = StreamXTextMuted, modifier = Modifier.size(18.dp))
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = StreamXCyan,
                                            unfocusedBorderColor = StreamXBorder,
                                            focusedTextColor = StreamXTextPrimary,
                                            unfocusedTextColor = StreamXTextPrimary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            val filteredDetected = res.detectedPlugins.filter { p ->
                                pluginSearchQuery.isBlank() ||
                                    p.name.contains(pluginSearchQuery, ignoreCase = true) ||
                                    p.description.contains(pluginSearchQuery, ignoreCase = true) ||
                                    p.language.contains(pluginSearchQuery, ignoreCase = true)
                            }
                            items(filteredDetected, key = { it.id }) { plugin ->
                                val isInstalled = installedIds.contains(plugin.internalName)
                                val isInstalling = installingPluginIds.contains(plugin.internalName)
                                DetectedPluginCard(
                                    plugin = plugin,
                                    isInstalled = isInstalled,
                                    isInstalling = isInstalling,
                                    onInstall = {
                                        if (isInstalling) return@DetectedPluginCard
                                        installingPluginIds = installingPluginIds + plugin.internalName
                                        coroutineScope.launch {
                                            try {
                                                // Make sure the parent repository is saved too
                                                app.extensionManager.addRepositoryOnly(repo, res.detectedPlugins)
                                                app.extensionManager.installSinglePlugin(plugin)
                                                Toast.makeText(context, "Installed ${plugin.name}", Toast.LENGTH_SHORT).show()
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
                                            } finally {
                                                installingPluginIds = installingPluginIds - plugin.internalName
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Saved repository extension browser sheet (install only the extensions you want!)
    val repoToBrowse = browsingRepo
    if (repoToBrowse != null) {
        ModalBottomSheet(
            onDismissRequest = { browsingRepo = null },
            containerColor = StreamXSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = repoToBrowse.name,
                    color = StreamXTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isLoadingRepoPlugins) "Loading extensions…" else "${browsingRepoPlugins.size} extensions — tap Install on any you want",
                    color = StreamXTextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (isLoadingRepoPlugins) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = StreamXCyan, strokeWidth = 2.5.dp)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                    ) {
                        items(browsingRepoPlugins, key = { it.internalName }) { plugin ->
                            val isInstalled = installedIds.contains(plugin.internalName)
                            val isInstalling = installingPluginIds.contains(plugin.internalName)
                            DetectedPluginCard(
                                plugin = plugin,
                                isInstalled = isInstalled,
                                isInstalling = isInstalling,
                                onInstall = {
                                    if (isInstalling) return@DetectedPluginCard
                                    installingPluginIds = installingPluginIds + plugin.internalName
                                    coroutineScope.launch {
                                        try {
                                            app.extensionManager.installSinglePlugin(plugin.copy(repoId = repoToBrowse.id))
                                            Toast.makeText(context, "Installed ${plugin.name}", Toast.LENGTH_SHORT).show()
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
                                        } finally {
                                            installingPluginIds = installingPluginIds - plugin.internalName
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DetectedPluginCard(
    plugin: CloudStreamPluginManifest,
    isInstalled: Boolean = false,
    isInstalling: Boolean = false,
    onInstall: () -> Unit
) {
    Surface(
        color = StreamXSurface,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(StreamXSurfaceElevated)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(plugin.iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plugin.name,
                        color = StreamXTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "v${plugin.version} • by ${plugin.authors.joinToString(", ")} • [${plugin.language}]",
                        color = StreamXTextMuted,
                        fontSize = 11.sp
                    )
                }

                Button(
                    onClick = onInstall,
                    enabled = plugin.compatibility.isExecutable() && !isInstalled && !isInstalling,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isInstalled) StreamXGreen.copy(alpha = 0.2f) else StreamXCyan,
                        contentColor = if (isInstalled) StreamXGreen else StreamXDarkBg,
                        disabledContainerColor = if (isInstalled) StreamXGreen.copy(alpha = 0.2f) else StreamXSurfaceVariant,
                        disabledContentColor = if (isInstalled) StreamXGreen else StreamXTextMuted
                    ),
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = when {
                            isInstalled -> "Installed"
                            isInstalling -> "Installing…"
                            plugin.compatibility.isExecutable() -> "Install"
                            else -> "Unavailable"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = plugin.description,
                color = StreamXTextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Compatibility Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = when (plugin.compatibility) {
                        ExtensionCompatibility.COMPATIBLE -> StreamXGreen.copy(alpha = 0.15f)
                        ExtensionCompatibility.COMPATIBLE_WITH_ADAPTER -> StreamXCyan.copy(alpha = 0.15f)
                        ExtensionCompatibility.BYTECODE_RESTRICTED -> StreamXAmber.copy(alpha = 0.15f)
                        ExtensionCompatibility.UNSUPPORTED -> StreamXRed.copy(alpha = 0.15f)
                    },
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = plugin.compatibilityReason,
                        color = when (plugin.compatibility) {
                            ExtensionCompatibility.COMPATIBLE -> StreamXGreen
                            ExtensionCompatibility.COMPATIBLE_WITH_ADAPTER -> StreamXCyan
                            ExtensionCompatibility.BYTECODE_RESTRICTED -> StreamXAmber
                            ExtensionCompatibility.UNSUPPORTED -> StreamXRed
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    plugin.tvTypes.forEach { type ->
                        Surface(
                            color = StreamXPurple.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(3.dp)
                        ) {
                            Text(
                                text = type,
                                color = StreamXPurple,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExtensionPluginCard(
    plugin: ExtensionPlugin,
    onToggle: (Boolean) -> Unit,
    onUninstall: () -> Unit
) {
    Surface(
        color = StreamXSurface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Plugin Icon
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StreamXSurfaceElevated)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(plugin.iconUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = plugin.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = plugin.name,
                            color = StreamXTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = StreamXCyan.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "v${plugin.version}",
                                color = StreamXCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }

                    Text(
                        text = "by ${plugin.author}",
                        color = StreamXTextMuted,
                        fontSize = 11.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = when (plugin.state) {
                                ProviderState.REGISTERED.name -> StreamXGreen.copy(alpha = 0.15f)
                                ProviderState.INSTALLED.name,
                                ProviderState.INITIALIZED.name -> StreamXAmber.copy(alpha = 0.15f)
                                ProviderState.DISABLED.name -> StreamXSurfaceVariant
                                else -> StreamXRed.copy(alpha = 0.15f)
                            },
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = if (plugin.isSearchable) {
                                    "SEARCHABLE"
                                } else {
                                    plugin.state
                                },
                                color = when (plugin.state) {
                                    ProviderState.REGISTERED.name -> StreamXGreen
                                    ProviderState.INSTALLED.name,
                                    ProviderState.INITIALIZED.name -> StreamXAmber
                                    ProviderState.DISABLED.name -> StreamXTextMuted
                                    else -> StreamXRed
                                },
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }

                        if (plugin.statusMessage.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = plugin.statusMessage,
                                color = StreamXTextMuted,
                                fontSize = 10.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                com.example.ui.components.IosToggleSwitch(
                    checked = plugin.isEnabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = plugin.description,
                color = StreamXTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    plugin.supportedTypes.forEach { type ->
                        Surface(
                            color = StreamXPurple.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = type.label,
                                color = StreamXPurple,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onUninstall,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Uninstall",
                        tint = StreamXRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun RepositoryCard(
    repo: ExtensionRepo,
    onBrowse: () -> Unit = {},
    onToggle: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        onClick = onBrowse,
        color = StreamXSurface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(StreamXSurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (repo.isOfficial) Icons.Default.VerifiedUser else Icons.Default.Public,
                        contentDescription = null,
                        tint = if (repo.isOfficial) StreamXCyan else StreamXPurple,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = repo.name,
                            color = StreamXTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (repo.isOfficial) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Official",
                                tint = StreamXCyan,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = repo.url,
                        color = StreamXTextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                com.example.ui.components.IosToggleSwitch(
                    checked = repo.isEnabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = repo.description,
                color = StreamXTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${repo.pluginCount} available",
                        color = StreamXCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    TextButton(
                        onClick = onBrowse,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Browse Extensions", fontSize = 11.sp, color = StreamXGreen, fontWeight = FontWeight.Bold)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh repo",
                            tint = StreamXCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (!repo.isOfficial) {
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete repo",
                                tint = StreamXRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
