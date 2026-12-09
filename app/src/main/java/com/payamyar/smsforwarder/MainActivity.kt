package com.payamyar.smsforwarder

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.payamyar.smsforwarder.data.RuleStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    private val defaultSmsRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = RuleStorage(this)

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = lightColorScheme(
                        primary = Color(0xFF0B57D0),
                        background = Color(0xFFF6F8FA),
                        surface = Color.White
                    )
                ) {
                    PayamYarAndroidApp(
                        storage = storage,
                        isDefaultSms = { Telephony.Sms.getDefaultSmsPackage(this) == packageName },
                        onRequestPermissions = { requestSmsPermissions() },
                        onRequestDefaultSmsRole = { requestDefaultSmsHandler() }
                    )
                }
            }
        }
    }

    private fun requestSmsPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_PHONE_STATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionsLauncher.launch(perms.toTypedArray())
    }

    private fun requestDefaultSmsHandler() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager.isRoleAvailable(RoleManager.ROLE_SMS) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_SMS)
            ) {
                defaultSmsRoleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS))
            }
        } else {
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
            }
            defaultSmsRoleLauncher.launch(intent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayamYarAndroidApp(
    storage: RuleStorage,
    isDefaultSms: () -> Boolean,
    onRequestPermissions: () -> Unit,
    onRequestDefaultSmsRole: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var rules by remember { mutableStateOf(storage.getRules()) }
    var templates by remember { mutableStateOf(storage.getTemplates()) }
    var logs by remember { mutableStateOf(storage.getLogs()) }
    val defaultSmsActive = isDefaultSms()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("پیام‌یار | فورواردینگ اندروید", fontWeight = FontWeight.Bold) }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = {},
                    label = { Text("قوانین") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {},
                    label = { Text("قالب‌ها") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = {
                        logs = storage.getLogs()
                        selectedTab = 2
                    },
                    icon = {},
                    label = { Text("گزارش‌ها") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // نوار فعال‌سازی مجوزهای حیاتی اندروید
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (defaultSmsActive) "مجوز حذف فوری پیامک (Default SMS) فعال است"
                        else "برای حذف فوری پیامک از گوشی، برنامه را پیش‌فرض پیامک کنید",
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRequestPermissions) { Text("مجوزهای پیامک") }
                        if (!defaultSmsActive) {
                            OutlinedButton(onClick = onRequestDefaultSmsRole) { Text("تنظیم پیش‌فرض SMS") }
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(rules, key = { it.id }) { rule ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rule.name, fontWeight = FontWeight.SemiBold)
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { checked ->
                                            rules = rules.map { if (it.id == rule.id) it.copy(enabled = checked) else it }
                                            storage.saveRules(rules)
                                        }
                                    )
                                }
                                Text("مبدا: ${rule.sourceSim} · مقصد: ${rule.destinations.joinToString("، ")}")
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("حذف فوری از خط اصلی")
                                    Switch(
                                        checked = rule.autoDelete,
                                        onCheckedChange = { checked ->
                                            rules = rules.map { if (it.id == rule.id) it.copy(autoDelete = checked) else it }
                                            storage.saveRules(rules)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                1 -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(templates, key = { it.id }) { tpl ->
                        var text by remember(tpl.id) { mutableStateOf(tpl.body) }
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(tpl.name, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = text,
                                    onValueChange = { text = it },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(onClick = {
                                    templates = templates.map { if (it.id == tpl.id) it.copy(body = text) else it }
                                    storage.saveTemplates(templates)
                                }) {
                                    Text("ذخیره قالب")
                                }
                            }
                        }
                    }
                }
                2 -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(logs, key = { it.id }) { log ->
                        val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestamp))
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${log.status} · سیم‌کارت ${log.sourceSimSlot} · $timeText", fontWeight = FontWeight.Bold)
                                Text("از ${log.sender} به ${log.destination}")
                                Text("وضعیت حذف: ${log.deleteOutcome}")
                                if (log.errorReason != null) {
                                    Text("علت خطا: ${log.errorReason}", color = Color(0xFFC81E1E))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
