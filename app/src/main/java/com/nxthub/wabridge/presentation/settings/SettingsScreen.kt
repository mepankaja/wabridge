package com.nxthub.wabridge.presentation.settings

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.nxthub.wabridge.BuildConfig
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.domain.model.ThemePref
import com.nxthub.wabridge.domain.model.WhatsAppPref
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.utils.AuthManager
import com.nxthub.wabridge.utils.BackupUtils
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.utils.repoViewModel
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsViewModel(private val repo: Repository) : ViewModel() {
    val settings = repo.settings.asState(viewModelScope, AppSettings())
    val database get() = repo.database

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repo.updateSettings(transform) }
    }
}

private fun restartApp(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
    if (intent != null) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
    }
    Runtime.getRuntime().exit(0)
}

@Composable
fun SettingsScreen(nav: NavHostController, snackbar: SnackbarHostState, onLogout: () -> Unit) {
    val vm = repoViewModel { SettingsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showPrivacy by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val waInstalled = WhatsAppLauncher.isInstalled(context, WhatsAppLauncher.PKG_WHATSAPP)
    val bizInstalled = WhatsAppLauncher.isInstalled(context, WhatsAppLauncher.PKG_BUSINESS)

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            val ok = BackupUtils.export(context, vm.database, uri)
            snackbar.showSnackbar(if (ok) "Backup saved" else "Backup failed")
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreUri = uri
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Settings", onBack = { nav.popBackStack() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SettingsCard("WhatsApp application") {
                RadioRow("Automatic", "Use WhatsApp, or WhatsApp Business if it is the only one installed", settings.whatsappPref == WhatsAppPref.AUTO) {
                    vm.update { it.copy(whatsappPref = WhatsAppPref.AUTO) }
                }
                RadioRow("WhatsApp", if (waInstalled) "Installed" else "Not installed", settings.whatsappPref == WhatsAppPref.WHATSAPP) {
                    vm.update { it.copy(whatsappPref = WhatsAppPref.WHATSAPP) }
                }
                RadioRow("WhatsApp Business", if (bizInstalled) "Installed" else "Not installed", settings.whatsappPref == WhatsAppPref.BUSINESS) {
                    vm.update { it.copy(whatsappPref = WhatsAppPref.BUSINESS) }
                }
            }
            SettingsCard("Default country code") {
                OutlinedTextField(
                    value = settings.defaultCountryCode,
                    onValueChange = { value -> vm.update { it.copy(defaultCountryCode = value.filter { ch -> ch.isDigit() }.take(4)) } },
                    label = { Text("Country code") },
                    prefix = { Text("+") },
                    supportingText = { Text("Used for numbers typed or imported without a country code (91 = India, 1 = USA/Canada, 44 = UK).") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SettingsCard("Send as forwarded") {
                Text(
                    "WhatsApp shows the \"Forwarded\" label only on messages that are not your own. So WABridge sends the message from your other WhatsApp app to this one first, then forwards it. This needs both WhatsApp and WhatsApp Business installed, each with its own number.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                var metaAi by remember { mutableStateOf(com.nxthub.wabridge.autosend.ForwardPrefs.useMetaAi(context)) }
                SwitchRow(
                    "Use Meta AI (experimental)",
                    "No second WhatsApp needed. Meta AI repeats your message and that reply is forwarded. If its wording differs even slightly, nothing is forwarded.",
                    metaAi
                ) { v ->
                    metaAi = v
                    com.nxthub.wabridge.autosend.ForwardPrefs.setUseMetaAi(context, v)
                }
                if (!metaAi) {
                var main by remember { mutableStateOf(com.nxthub.wabridge.autosend.ForwardPrefs.mainRaw(context)) }
                OutlinedTextField(
                    value = main,
                    onValueChange = { value ->
                        main = value.filter { ch -> ch.isDigit() }.take(15)
                        com.nxthub.wabridge.autosend.ForwardPrefs.saveMain(context, main, settings.defaultCountryCode)
                    },
                    label = { Text("Number of the app selected above") },
                    supportingText = { Text("The number registered in the WhatsApp app chosen in \"WhatsApp application\". It forwards to everyone.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                var helper by remember { mutableStateOf(com.nxthub.wabridge.autosend.ForwardPrefs.helperRaw(context)) }
                OutlinedTextField(
                    value = helper,
                    onValueChange = { value ->
                        helper = value.filter { ch -> ch.isDigit() }.take(15)
                        com.nxthub.wabridge.autosend.ForwardPrefs.saveHelper(context, helper, settings.defaultCountryCode)
                    },
                    label = { Text("Number of the other WhatsApp app") },
                    supportingText = { Text("The number registered in the other app (e.g. WhatsApp Business). It sends the message first.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                }
            }
            SettingsCard("Theme") {
                RadioRow("Light", null, settings.themePref == ThemePref.LIGHT) { vm.update { it.copy(themePref = ThemePref.LIGHT) } }
                RadioRow("Dark", null, settings.themePref == ThemePref.DARK) { vm.update { it.copy(themePref = ThemePref.DARK) } }
                RadioRow("Follow system", null, settings.themePref == ThemePref.SYSTEM) { vm.update { it.copy(themePref = ThemePref.SYSTEM) } }
            }
            SettingsCard("Contact import") {
                SwitchRow("Apply default country code", "When an imported number has no country code", settings.importApplyDefaultCountryCode) { v ->
                    vm.update { it.copy(importApplyDefaultCountryCode = v) }
                }
                SwitchRow("Merge duplicates into existing contacts", "Add groups from the file to contacts that already exist", settings.importMergeDuplicates) { v ->
                    vm.update { it.copy(importMergeDuplicates = v) }
                }
                OutlinedButton(onClick = { nav.navigate(Routes.IMPORT) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.FileUpload, null)
                    Text("  Import or export contacts")
                }
            }
            SettingsCard("Message templates") {
                OutlinedButton(onClick = { nav.navigate(Routes.TEMPLATES) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Description, null)
                    Text("  Manage templates")
                }
            }
            SettingsCard("Backup and restore") {
                Text(
                    "A backup contains all contacts, groups, campaigns and templates. Attached files are not included. Keep backup files private.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { backupLauncher.launch("wabridge-backup-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.db") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Backup, null)
                    Text("  Export database (backup)")
                }
                OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Restore, null)
                    Text("  Restore from backup")
                }
            }
            SettingsCard("About") {
                OutlinedButton(onClick = { showPrivacy = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.PrivacyTip, null)
                    Text("  Privacy information")
                }
                OutlinedButton(onClick = { showAbout = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Info, null)
                    Text("  About WABridge")
                }
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SettingsCard("Account") {
                Text("Signed in as ${AuthManager.USER_ID}", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Logout, null)
                    Text("  Sign out")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text("Privacy") },
            text = {
                Text(
                    "• All contacts, groups, campaigns and templates are stored only on this device.\n" +
                        "• WABridge has no server, no analytics and no ads, and never uploads your contacts.\n" +
                        "• Contacts permission is requested only if you choose to import phone contacts, and can be revoked in Android settings.\n" +
                        "• Notification permission is only used for campaign reminders.\n" +
                        "• Attachments are shared with WhatsApp through secure content:// links, never file:// paths.\n" +
                        "• Messages are sent by you inside WhatsApp. WABridge cannot read your chats."
                )
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("Close") } }
        )
    }
    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("WABridge ${BuildConfig.VERSION_NAME}") },
            text = {
                Text(
                    "An offline-first contact and group manager that prepares WhatsApp broadcasts. " +
                        "It opens WhatsApp with each message ready and keeps a queue so you can work through a whole group, " +
                        "confirming every send yourself. It uses no WhatsApp Business API, no backend and no paid services."
                )
            },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } }
        )
    }
    if (confirmLogout) {
        ConfirmDialog(
            title = "Sign out?",
            text = "Your data stays on this device. You will need your user ID and password to sign in again.",
            confirmLabel = "Sign out",
            onConfirm = { confirmLogout = false; AuthManager.setSignedIn(context, false); onLogout() },
            onDismiss = { confirmLogout = false }
        )
    }
    restoreUri?.let { uri ->
        ConfirmDialog(
            title = "Restore this backup?",
            text = "This REPLACES all current contacts, groups, campaigns and templates with the backup. The app will restart.",
            confirmLabel = "Restore",
            destructive = true,
            onConfirm = {
                restoreUri = null
                scope.launch {
                    BackupUtils.restore(context, uri)
                        .onSuccess { restartApp(context) }
                        .onFailure { snackbar.showSnackbar(it.message ?: "Restore failed") }
                }
            },
            onDismiss = { restoreUri = null }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun RadioRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
