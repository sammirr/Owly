package com.owly.kids

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

val OwlyTeal = Color(0xFF14B8A6)
val OwlyAmber = Color(0xFFF59E0B)
val OwlyBg = Color(0xFF0B0F12)
val OwlySurface = Color(0xFF12181C)
val OwlyMut = Color(0xFF8CA0A0)

fun scheduleSync(ctx: android.content.Context) {
    val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
    WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
        "owly-sync", ExistingPeriodicWorkPolicy.KEEP, periodic
    )
    WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<SyncWorker>().build())
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = OwlyTeal, background = OwlyBg, surface = OwlySurface)) {
                Surface(Modifier.fillMaxSize(), color = OwlyBg) { HomeScreen() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // App-open lock: when a PIN is set, opening Owly C requires the parent PIN
        // (unless within the grace window granted by a recent correct PIN).
        val p = getSharedPreferences("owly", MODE_PRIVATE)
        val protect = p.getBoolean("protect_on", false) && !p.getString("protect_pin", "").isNullOrEmpty()
        val inGrace = p.getLong("protect_grace_until", 0L) > System.currentTimeMillis()
        if (protect && !inGrace) {
            startActivity(Intent(this, PinLockActivity::class.java))
        }
    }
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    var hasAccess by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf<List<AppUsage>>(emptyList()) }
    var bound by remember { mutableStateOf(ChildApi.isBound(context)) }

    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ChildApi.isBound(context)) scheduleSync(context)
    }
    val allPerms = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    LaunchedEffect(refresh) {
        hasAccess = UsageRepository.hasUsageAccess(context)
        usage = if (hasAccess) UsageRepository.todayUsage(context) else emptyList()
    }
    LaunchedEffect(Unit) {
        val latest = withContext(Dispatchers.IO) { Updater.fetchLatest() }
        if (latest != null && Updater.isNewer(latest)) update = latest
        if (ChildApi.isBound(context)) { scheduleSync(context); OwlySyncService.start(context) }
    }

    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        Text("Owly C", color = OwlyTeal, fontSize = 30.sp, fontWeight = FontWeight.Medium)
        Text("Ekran vaxtı · məkan · v${BuildConfig.VERSION_NAME}", color = OwlyMut, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))

        update?.let { rel ->
            UpdateCard(rel, updateStatus) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(context)) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.packageName))); return@UpdateCard
                }
                scope.launch {
                    updateStatus = "Endirilir..."
                    val f = withContext(Dispatchers.IO) { Updater.downloadApk(context, rel.apkUrl) }
                    if (f != null) { updateStatus = "Quraşdırılır..."; Updater.installApk(context, f) }
                    else updateStatus = "Alınmadı"
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Pairing (connect to parent)
        ConnectionCard(
            bound = bound,
            onBound = {
                bound = true
                perms.launch(allPerms)
                scheduleSync(context)
                OwlySyncService.start(context)
            },
            onUnbind = { ChildApi.unbind(context); bound = false }
        )
        Spacer(Modifier.height(16.dp))

        if (bound) {
            ProtectionCard(onPerms = { perms.launch(allPerms) })
            Spacer(Modifier.height(16.dp))
        }

        if (!hasAccess) {
            PermissionCard(
                onOpenSettings = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                onRefresh = { refresh++ }
            )
        } else {
            TotalCard(UsageRepository.totalScreenMillis(usage))
            Spacer(Modifier.height(14.dp))
            Button(onClick = { refresh++ }) { Text("Yenilə") }
            Spacer(Modifier.height(14.dp))
            if (usage.isEmpty()) {
                Text("Bu gün üçün istifadə məlumatı yoxdur.", color = OwlyMut)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 400.dp)) {
                    items(usage) { app -> UsageRow(app) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsCard()
    }
}

@Composable
fun SettingsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }

    fun checkUpdate() {
        status = "Yoxlanılır..."
        scope.launch {
            val rel = withContext(Dispatchers.IO) { Updater.fetchLatest() }
            if (rel != null && Updater.isNewer(rel)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(context)) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
                    status = "Naməlum mənbə icazəsini ver, sonra yenidən yoxla"
                    return@launch
                }
                status = "Yeni versiya (${rel.name}) endirilir..."
                val f = withContext(Dispatchers.IO) { Updater.downloadApk(context, rel.apkUrl) }
                if (f != null) { status = "Quraşdırılır..."; Updater.installApk(context, f) } else status = "Endirmə alınmadı"
            } else status = "Ən son versiyadasınız ✓"
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("Ayarlar", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text("Owly C v${BuildConfig.VERSION_NAME}", color = OwlyMut, fontSize = 13.sp)
            status?.let { Spacer(Modifier.height(6.dp)); Text(it, color = OwlyAmber, fontSize = 13.sp) }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { checkUpdate() }, modifier = Modifier.fillMaxWidth()) { Text("Yeniləmələri yoxla") }
        }
    }
}

@Composable
fun ConnectionCard(bound: Boolean, onBound: () -> Unit, onUnbind: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            if (bound) {
                Text("✓ Valideyn tətbiqinə qoşulub", color = Color(0xFF22C55E), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("Ekran vaxtı və məkan avtomatik göndərilir.", color = OwlyMut, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onUnbind) { Text("Ayır") }
            } else {
                Text("Valideyn tətbiqinə qoşul", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("Owly P-də \"Uşaq əlavə et\" ilə çıxan 6 rəqəmli kodu yaz.", color = OwlyMut, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(code, { if (it.length <= 6) code = it.filter { c -> c.isDigit() } },
                    label = { Text("Pairing kodu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                status?.let { Spacer(Modifier.height(8.dp)); Text(it, color = OwlyAmber, fontSize = 13.sp) }
                Spacer(Modifier.height(10.dp))
                Button(enabled = !busy && code.length == 6, onClick = {
                    busy = true; status = "Qoşulur..."
                    scope.launch {
                        val err = withContext(Dispatchers.IO) {
                            try { ChildApi.bind(context, code, android.os.Build.MODEL ?: "Uşağın telefonu"); null }
                            catch (e: ChildApi.ApiException) { e.msgText }
                            catch (e: Exception) { "Serverə qoşulmaq alınmadı" }
                        }
                        busy = false
                        if (err == null) { status = null; onBound() } else status = err
                    }
                }) { Text(if (busy) "..." else "Qoşul") }
            }
        }
    }
}

@Composable
fun ProtectionCard(onPerms: () -> Unit) {
    val context = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("Qoruma və icazələr", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text("Zəng, mesaj və məkan üçün icazələri ver; tətbiq bloklama və silmə qoruması üçün aşağıdakıları aktiv et.",
                color = Color(0xFFB8C4C4), fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onPerms, modifier = Modifier.fillMaxWidth()) { Text("İcazələri ver (zəng, mesaj, məkan)") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                // MIUI/Redmi fallback: open the app's own permission settings
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.packageName))
                context.startActivity(i)
            }, modifier = Modifier.fillMaxWidth()) { Text("Dialoq açılmırsa: Tətbiq ayarlarından ver") }

            Spacer(Modifier.height(10.dp))
            // Restricted-permission note (Android 13+ blocks SMS/Call for sideloaded apps)
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2A2012))
                    .padding(12.dp)
            ) {
                Text("⚠️ SMS və zəng görünmür?", color = Color(0xFFFBBF24), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Android kənardan yüklənmiş tətbiqlərə SMS/zəng icazəsini məhdudlaşdırır. Açmaq üçün:\n" +
                    "1. “Tətbiq ayarları”nı aç (aşağıdakı düymə)\n" +
                    "2. Yuxarı sağdakı ⋮ menyusu → “Allow restricted settings / Məhdud ayarlara icazə ver”\n" +
                    "3. İcazələr → SMS və Zəng qeydləri → İcazə ver",
                    color = Color(0xFFCBB890), fontSize = 12.sp, lineHeight = 17.sp
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + context.packageName))
                    context.startActivity(i)
                }, modifier = Modifier.fillMaxWidth()) { Text("Tətbiq ayarlarını aç") }
            }

            Spacer(Modifier.height(10.dp))
            Button(onClick = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }, modifier = Modifier.fillMaxWidth()) { Text("Bloklama icazəsini aç (Accessibility)") }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, OwlyAdminReceiver.component(context))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Owly C-nin təsadüfən silinməməsi üçün cihaz administratoru kimi aktiv et.")
                context.startActivity(intent)
            }, modifier = Modifier.fillMaxWidth()) { Text("Silmə qorumasını aktiv et (Device Admin)") }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                // Overlay permission: lets the PIN lock pop up from the background.
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                try { context.startActivity(i) } catch (e: Exception) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("PIN kilidi icazəsi (üstdə göstər)") }
        }
    }
}

@Composable
fun UpdateCard(release: Updater.Release, status: String?, onUpdate: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251F))) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("Yeni versiya var", color = OwlyTeal, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(release.name, color = Color(0xFFB8C4C4), fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onUpdate) { Text("İndi yenilə") }
            status?.let { Spacer(Modifier.height(8.dp)); Text(it, color = OwlyAmber, fontSize = 13.sp) }
        }
    }
}

@Composable
fun PermissionCard(onOpenSettings: () -> Unit, onRefresh: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Column(Modifier.padding(18.dp)) {
            Text("İcazə lazımdır", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Text("Ekran vaxtı hesabatı üçün \"Usage access\" icazəsini ver. Siyahıdan Owly C-ni seç.",
                color = Color(0xFFB8C4C4), fontSize = 14.sp)
            Spacer(Modifier.height(14.dp))
            Button(onClick = onOpenSettings) { Text("Ayarları aç") }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onRefresh) { Text("İcazəni verdim, yoxla") }
        }
    }
}

@Composable
fun TotalCard(totalMillis: Long) {
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("Bu gün ümumi ekran vaxtı", color = OwlyMut, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Text(formatDuration(totalMillis), color = OwlyTeal, fontSize = 26.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun UsageRow(app: AppUsage) {
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(app.label, color = Color.White, fontSize = 15.sp)
            Text(formatDuration(app.foregroundMillis), color = OwlyTeal, fontSize = 15.sp)
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalMin = ms / 60000
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        totalMin < 1 -> "1 dəqiqədən az"
        h > 0 -> "$h saat $m dəq"
        else -> "$m dəq"
    }
}

