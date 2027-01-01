package com.owly.kids

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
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
val OwlyBg = Color(0xFF17231F)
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
    // App-open lock state. The gate is rendered OVER the home content inside this
    // same activity (not a separate task), so there is no underlying resumed
    // activity the child can swipe back to, and Home/Recents can't dismiss it to
    // reveal the guarded screen.
    private var locked by mutableStateOf(false)

    private fun shouldLock(): Boolean {
        val p = getSharedPreferences("owly", MODE_PRIVATE)
        val protect = p.getBoolean("protect_on", false) && !p.getString("protect_pin", "").isNullOrEmpty()
        val inGrace = p.getLong("protect_grace_until", 0L) > System.currentTimeMillis()
        return protect && !inGrace
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locked = shouldLock()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = OwlyTeal, background = OwlyBg, surface = OwlySurface)) {
                OwlBackground {
                    HomeScreen()
                    if (locked) {
                        // FLAG_SECURE while the PIN is on screen: keep it out of
                        // screenshots and the Recents preview. Cleared on dismiss.
                        DisposableEffect(Unit) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
                        }
                        AppOpenPinGate(
                            storedPin = getSharedPreferences("owly", MODE_PRIVATE)
                                .getString("protect_pin", "") ?: "",
                            onSuccess = {
                                // 2-minute grace to use the app, then the lock resumes.
                                getSharedPreferences("owly", MODE_PRIVATE).edit()
                                    .putLong("protect_grace_until", System.currentTimeMillis() + 120_000).apply()
                                locked = false
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Re-evaluate on every foregrounding: gate again once the grace window has
        // expired, and lift the gate if a grace is currently active.
        locked = shouldLock()
    }
}

/**
 * App-open PIN gate drawn over the home content. Full-screen and opaque, it
 * swallows touches to the content behind it so the guarded screen stays hidden.
 * Fail-closed: a blank stored PIN can never match (the empty input is rejected).
 */
@Composable
private fun AppOpenPinGate(storedPin: String, onSuccess: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1511), Color(0xFF040B08))))
            .clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("🔒", fontSize = 48.sp)
            Spacer(Modifier.height(14.dp))
            Text("Owly PIN-i", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Owly C-ni açmaq üçün PIN-i daxil et.", color = OwlyMut, fontSize = 14.sp)
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(32); error = false },
                singleLine = true,
                isError = error,
                label = { Text("PIN / parol") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            if (error) {
                Spacer(Modifier.height(8.dp))
                Text("PIN yanlışdır", color = Color(0xFFF87171), fontSize = 13.sp)
            }
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = { if (input.isNotEmpty() && input == storedPin) onSuccess() else error = true },
                enabled = input.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Təsdiq et", fontWeight = FontWeight.Bold) }
        }
    }
}

/** App-wide background: dark teal-green with the owl centered behind content. */
@Composable
fun OwlBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1511), Color(0xFF040B08))))
    ) {
        Image(
            painterResource(R.drawable.owl), null,
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.95f).alpha(0.14f),
            contentScale = ContentScale.FillWidth
        )
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x77040806), Color(0xBB040806), Color(0xF0030605))))
        )
        content()
    }
}

// ---- Setup-state helpers ----
fun coreGranted(ctx: android.content.Context): Boolean {
    fun g(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    return g(Manifest.permission.ACCESS_FINE_LOCATION) && g(Manifest.permission.READ_CALL_LOG) && g(Manifest.permission.READ_SMS)
}
fun isAccessibilityOn(ctx: android.content.Context): Boolean {
    val expected = ctx.packageName + "/" + BlockerService::class.java.name
    val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return s.split(':').any { it.equals(expected, true) }
}
fun isAdminOn(ctx: android.content.Context): Boolean = try {
    (ctx.getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager)
        .isAdminActive(OwlyAdminReceiver.component(ctx))
} catch (e: Exception) { false }

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var manualStatus by remember { mutableStateOf<String?>(null) }
    var showAdvanced by remember { mutableStateOf(false) }

    fun checkNow() {
        manualStatus = "Yoxlanılır..."
        scope.launch {
            val rel = withContext(Dispatchers.IO) { Updater.fetchLatest() }
            if (rel != null && Updater.isNewer(rel)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(context)) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
                    manualStatus = "Naməlum mənbə icazəsini ver, sonra yenidən yoxla"; return@launch
                }
                manualStatus = "Yeni versiya (${rel.name}) endirilir..."
                val f = withContext(Dispatchers.IO) { Updater.downloadApk(context, rel.apkUrl) }
                if (f != null) { manualStatus = "Quraşdırılır..."; Updater.installApk(context, f) } else manualStatus = "Endirmə alınmadı"
            } else manualStatus = "Ən son versiyadasınız ✓"
        }
    }

    // Re-check permission state every time the screen resumes (after Settings).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
        if (ChildApi.isBound(context)) scheduleSync(context)
    }
    val allPerms = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    LaunchedEffect(Unit) {
        val latest = withContext(Dispatchers.IO) { Updater.fetchLatest() }
        if (latest != null && Updater.isNewer(latest)) update = latest
        if (ChildApi.isBound(context)) { scheduleSync(context); OwlySyncService.start(context) }
    }

    val bound = remember(refresh) { ChildApi.isBound(context) }
    val usageOk = remember(refresh) { UsageRepository.hasUsageAccess(context) }
    val coreOk = remember(refresh) { coreGranted(context) }
    val accOk = remember(refresh) { isAccessibilityOn(context) }
    val adminOk = remember(refresh) { isAdminOn(context) }

    val step = when {
        !bound -> 0
        !coreOk || !usageOk -> 1
        !accOk || !adminOk -> 2
        else -> 3
    }

    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.owl), "Owly",
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("Owly C", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Nəzarət · v${BuildConfig.VERSION_NAME}", color = OwlyMut, fontSize = 12.sp)
            }
            if (step < 3) Text("Addım ${step + 1} / 4", color = OwlyMut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            else Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { showAdvanced = !showAdvanced }.padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.Settings, "Ayarlar", tint = Color.White, modifier = Modifier.size(24.dp))
                Text("Ayarlar", color = OwlyMut, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        if (step < 3) {
            WizProgress((step + 1) / 4f)
            Spacer(Modifier.height(24.dp))
        } else Spacer(Modifier.height(6.dp))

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

        when (step) {
            0 -> {
                StepHeader("🔗", "Owly-yə qoşul", "Owly telefonundakı 6 rəqəmli kodu daxil et ki, cihaz qoşulsun.")
                Spacer(Modifier.height(20.dp))
                ConnectionCard(
                    bound = false,
                    onBound = { perms.launch(allPerms); scheduleSync(context); OwlySyncService.start(context); refresh++ },
                    onUnbind = { }
                )
            }
            1 -> {
                StepHeader("📍", "Əsas icazələr", "Məkan, zəng və mesajların Owly-yə getməsi üçün bir toxunuşla ver.")
                Spacer(Modifier.height(16.dp))
                WizCheck("Məkan, zəng, mesaj", coreOk)
                WizCheck("Ekran vaxtı (Usage access)", usageOk)
                Spacer(Modifier.height(18.dp))
                Button(onClick = { perms.launch(allPerms) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(15.dp)) {
                    Text("Məkan/zəng/mesaj ver", fontWeight = FontWeight.Bold)
                }
                if (!usageOk) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(15.dp)) {
                        Text("Ekran vaxtı icazəsini aç")
                    }
                }
            }
            2 -> {
                StepHeader("🛡️", "Qoruma", "Tətbiq bloklama və silmə qoruması üçün aktiv et.")
                Spacer(Modifier.height(16.dp))
                WizCheck("Bloklama (Accessibility)", accOk)
                WizCheck("Silmə qoruması (Device admin)", adminOk)
                Spacer(Modifier.height(16.dp))
                ProtectionCard(onPerms = { perms.launch(allPerms) })
            }
            else -> {
                val pinOn = remember(refresh) {
                    val p = context.getSharedPreferences("owly", android.content.Context.MODE_PRIVATE)
                    p.getBoolean("protect_on", false) && !p.getString("protect_pin", "").isNullOrEmpty()
                }
                Spacer(Modifier.height(18.dp))
                Image(
                    painterResource(R.drawable.owl), "Owly",
                    modifier = Modifier.fillMaxWidth(0.74f).align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(34.dp))

                // Status pill — wraps its text, centered
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Row(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(Color(0x3310211B))
                            .border(1.dp, if (pinOn) Color(0x5534D399) else Color(0x55FBBF24), RoundedCornerShape(999.dp))
                            .padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (pinOn) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
                            tint = if (pinOn) Color(0xFF34D399) else OwlyAmber, modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            if (pinOn) "Nəzarət rejimi aktivdir" else "Qoruma sönülü — Owly-də PIN təyin et",
                            color = if (pinOn) Color(0xFFCDEFE4) else OwlyAmber, fontWeight = FontWeight.Medium, fontSize = 14.sp
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))

                // Primary: check updates
                Button(onClick = { checkNow() }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(15.dp)) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(9.dp))
                    Text("Yeniləmələri yoxla", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                manualStatus?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = OwlyAmber, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
                Spacer(Modifier.height(11.dp))

                // Setup wizard: detects the phone's OEM and guides each permission.
                Button(
                    onClick = { context.startActivity(Intent(context, SetupWizardActivity::class.java)) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E2A26)),
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(15.dp)
                ) {
                    Text("🛠  Quraşdırma sihirbazı", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = OwlyTeal)
                }
                Spacer(Modifier.height(11.dp))

                // Secondary: permissions & protection
                OutlinedButton(onClick = { showAdvanced = !showAdvanced }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(15.dp)) {
                    Text(if (showAdvanced) "İcazələri gizlət" else "İcazələr və qoruma", fontSize = 15.sp)
                }
                if (showAdvanced) {
                    Spacer(Modifier.height(12.dp))
                    ProtectionCard(onPerms = { perms.launch(allPerms) })
                }
                Spacer(Modifier.height(18.dp))
                Text("Versiya: v${BuildConfig.VERSION_NAME}", color = OwlyMut, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun WizProgress(frac: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1B2836))) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(4.dp)).background(OwlyTeal))
    }
}

@Composable
fun StepHeader(emoji: String, title: String, desc: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 58.sp)
        Spacer(Modifier.height(14.dp))
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(desc, color = OwlyMut, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
    }
}

@Composable
fun WizCheck(label: String, done: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(50))
                .background(if (done) OwlyTeal else Color(0xFF1B2836)),
            contentAlignment = Alignment.Center
        ) { if (done) Text("✓", color = Color(0xFF05221D), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Text(label, color = if (done) Color.White else OwlyMut, fontSize = 15.sp)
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
                Text("✓ Owly tətbiqinə qoşulub", color = Color(0xFF22C55E), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("Ekran vaxtı və məkan avtomatik göndərilir.", color = OwlyMut, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onUnbind) { Text("Ayır") }
            } else {
                Text("Owly tətbiqinə qoşul", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("Owly P-də \"Cihaz əlavə et\" ilə çıxan 6 rəqəmli kodu yaz.", color = OwlyMut, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(code, { if (it.length <= 6) code = it.filter { c -> c.isDigit() } },
                    label = { Text("Pairing kodu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                status?.let { Spacer(Modifier.height(8.dp)); Text(it, color = OwlyAmber, fontSize = 13.sp) }
                Spacer(Modifier.height(10.dp))
                Button(enabled = !busy && code.length == 6, onClick = {
                    busy = true; status = "Qoşulur..."
                    scope.launch {
                        val err = withContext(Dispatchers.IO) {
                            try { ChildApi.bind(context, code, android.os.Build.MODEL ?: "Cihaz"); null }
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
            // Background location ("Allow all the time"): on Android 10+ this can't be
            // granted from the in-app prompt, so open the app's location/details page
            // where the child device can pick it. Without it, background/boot location
            // fixes return null.
            Button(onClick = {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.packageName))
                try { context.startActivity(i) } catch (e: Exception) {}
            }, modifier = Modifier.fillMaxWidth()) { Text("Arxa planda məkan: «Həmişə icazə ver» seç") }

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
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                // Notification access: lets Owly capture who is messaging the child.
                try { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                catch (e: Exception) { context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Bildiriş icazəsi aç (kim yazır)") }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                // One-time screen-capture consent for the live screen.
                context.startActivity(Intent(context, ScreenConsentActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, modifier = Modifier.fillMaxWidth()) { Text("Canlı ekran icazəsi ver (bir dəfə)") }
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

