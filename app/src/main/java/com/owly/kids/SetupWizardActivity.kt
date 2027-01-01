package com.owly.kids

import android.Manifest
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Universal setup wizard: detects the OEM and walks the parent through enabling
 * every permission Owly needs, with device-specific steps (Samsung "restricted
 * settings", Xiaomi extra overlay toggle, per-OEM autostart, etc.). It can only
 * deep-link to each screen and re-check state on resume — toggles are manual.
 */
class SetupWizardActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = OwlyTeal, background = OwlyBg, surface = OwlySurface)) {
                OwlBackground { SetupWizardScreen(onClose = { finish() }) }
            }
        }
    }
}

private data class WizStep(
    val key: String,           // watch key for the floating guide + auto-flow
    val title: String,
    val why: String,
    val status: Boolean?,      // true = done, false = not yet, null = can't detect (manual)
    val steps: List<String>,   // detailed instructions (expandable)
    val guide: List<String>,   // short numbered steps shown in the floating bubble
    val actionLabel: String,
    val onAction: () -> Unit
)

@Composable
fun SetupWizardScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val oem = remember { OemGuide.oem() }

    // Re-check every permission when the user returns from a Settings screen.
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    fun requestCore() {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_SMS
        )
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        permLauncher.launch(list.toTypedArray())
    }

    fun addAdmin() {
        try {
            ctx.startActivity(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, OwlyAdminReceiver.component(ctx))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Owly-nin uşaq telefonundan silinməsinin qarşısını alır.")
            )
        } catch (e: Exception) { OemGuide.openAppDetails(ctx) }
    }

    // SharedPreferences used to persist "acknowledged" flags for undetectable
    // (status == null) manual steps, so once the user has opened such a step it
    // moves into the collapsed/done area and leaves the to-do screen.
    val prefs = remember { ctx.getSharedPreferences("owly", Context.MODE_PRIVATE) }
    // Read through `tick` so ack state is re-evaluated on every resume/recompose.
    fun isAcked(key: String): Boolean = prefs.getBoolean("ack_$key", false)

    // Reading `tick` here makes the whole screen recompose on resume, so every
    // status function below re-runs and the checkmarks update live.
    val coreOk = tick.let { coreGranted(ctx) && OemGuide.postNotifGranted(ctx) }

    // Per-sub-permission diagnostics for the core step, so the core card never
    // lingers "not done" with no explanation of which permission is still missing.
    fun permGranted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val coreMissing = tick.let {
        buildList {
            if (!permGranted(Manifest.permission.ACCESS_FINE_LOCATION)) add("Məkan")
            if (!permGranted(Manifest.permission.READ_CALL_LOG)) add("Zəng qeydləri")
            if (!permGranted(Manifest.permission.READ_SMS)) add("Mesajlar")
            if (Build.VERSION.SDK_INT >= 33 && !OemGuide.postNotifGranted(ctx)) add("Bildiriş")
        }
    }
    val coreSteps = buildList {
        add("Açılan pəncərədə hamısına «İcazə ver» bas.")
        if (coreMissing.isNotEmpty()) add("Hələ çatışmayan: " + coreMissing.joinToString(", ") + ".")
        // Samsung marks SMS/Call-log "restricted" for sideloaded apps, so the grant
        // silently fails until restricted settings are allowed — tell the user how.
        if (oem == OemGuide.Oem.SAMSUNG) add(
            "Samsung: «Mesajlar»/«Zəng qeydləri» boz qalırsa — Ayarlar → Proqramlar → Owly → ⋮ → «Allow restricted settings» → təsdiqlə, sonra «İcazə ver» bas."
        )
    }

    val accSteps = when (oem) {
        OemGuide.Oem.SAMSUNG -> listOf(
            "Ayarlar → Əlçatımlılıq → Quraşdırılmış proqramlar → Owly — açmağa çalış; «Məhdudlaşdırılmış parametr» çıxsın, OK bas.",
            "Ayarlar → Proqramlar → Owly → yuxarı sağda ⋮ (One UI 6-da səhifənin altında) → «Allow restricted settings» → PIN/barmaq izi ilə təsdiqlə.",
            "Geri → Əlçatımlılıq → Owly → aç → «İcazə ver».",
            "Hələ qoymursa: Ayarlar → Təhlükəsizlik və məxfilik → Auto Blocker → söndür, sonra təkrar et."
        )
        OemGuide.Oem.XIAOMI -> listOf(
            "Ayarlar → Əlavə ayarlar → Əlçatımlılıq → Owly → aç.",
            "«Məhdudlaşdırılmış parametr» çıxsa: Ayarlar → Proqramlar → Owly → ⋮ (və ya aşağı) → «Allow restricted settings» → təsdiqlə, sonra yenidən aç."
        )
        OemGuide.Oem.OPPO, OemGuide.Oem.REALME, OemGuide.Oem.ONEPLUS -> listOf(
            "Ayarlar → Əlavə ayarlar → Əlçatımlılıq → Yüklənmiş proqramlar → Owly → aç.",
            "Məhdudlaşdırılsa: Ayarlar → Proqramlar → Owly → «Allow restricted settings» → təsdiqlə, sonra yenidən aç."
        )
        OemGuide.Oem.VIVO -> listOf(
            "Ayarlar → Digər ayarlar → Əlçatımlılıq → Owly → aç.",
            "Məhdudlaşdırılsa: App info səhifəsindən «Allow restricted settings» → təsdiqlə."
        )
        OemGuide.Oem.HUAWEI, OemGuide.Oem.HONOR -> listOf(
            "Ayarlar → Əlçatımlılıq → Owly → aç.",
            "Məhdudlaşdırılsa: App info səhifəsindən «Allow restricted settings» → təsdiqlə."
        )
        else -> listOf(
            "Ayarlar → Əlçatımlılıq → Owly → aç.",
            "«Məhdudlaşdırılmış parametr» çıxsa: Ayarlar → Proqramlar → Owly → ⋮ → «Allow restricted settings» → təsdiqlə, sonra yenidən aç."
        )
    }

    val overlaySteps = if (oem == OemGuide.Oem.XIAOMI) listOf(
        "Açılan siyahıda Owly üçün «Üstdə göstər» icazəsini aç.",
        "XİAOMİ ƏLAVƏ (vacib): Ayarlar → Proqramlar → Owly → Digər icazələr → «Arxa fonda işləyərkən pop-up göstər» aç — bu olmadan kilid/limit bəzən işləmir."
    ) else listOf("Açılan siyahıda Owly üçün «Üstdə göstər» / «Üstdə görün» icazəsini aç.")

    // Open the settings screen AND float the step-by-step guide over it (except for
    // the two that use a system dialog rather than a Settings list).
    fun go(key: String, guide: List<String>, open: () -> Unit) {
        // For single-switch / confirm-dialog toggles, once accessibility is ON let
        // BlockerService flip Owly's own switch automatically when the page opens.
        if (key in listOf("overlay", "notif", "battery") && isAccessibilityOn(ctx)) {
            ctx.getSharedPreferences("owly", Context.MODE_PRIVATE)
                .edit()
                .putLong("autograntUntil", System.currentTimeMillis() + 12000L)
                .putString("autograntKey", key)   // lets BlockerService close the window once granted
                .apply()
        }
        open()
        if (key != "core" && key != "admin" && OverlayGuide.canDraw(ctx)) {
            OverlayGuide.start(ctx, null, null, key, guide.toTypedArray())
        }
    }

    // Android Go (low-RAM) devices often can't grant "display over other apps" at
    // all, so asking for it would leave the wizard permanently unfinished. Detect
    // Go and skip the overlay step entirely (port2port does the same in DeviceScan).
    val isGo = remember {
        Build.VERSION.SDK_INT >= 29 &&
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }

    val steps = buildList {
        add(WizStep("core", "Əsas icazələr", "Məkan, zəng, mesaj" + if (Build.VERSION.SDK_INT >= 33) ", bildiriş" else "",
            coreOk, coreSteps, emptyList(), "İcazə ver") { requestCore() })
        // Overlay (display-over-apps) goes EARLY: it is a simple single switch, and once
        // it is on the floating guide works for every later step (incl. accessibility),
        // and auto-grant works for notification/battery after accessibility is on.
        // Skipped on Android Go, where the permission can't be granted.
        if (!isGo) add(WizStep("overlay", "Üstdə göstərmə", "Kilid ekranı, xəbərdarlıqlar və sihirbaz bələdçisi üçün",
            OemGuide.canOverlay(ctx), overlaySteps,
            listOf("Üstdə göstər", "Owly-ni tap", "Açarı aç"), "Aç") { go("overlay", listOf("Üstdə göstər", "Owly-ni tap", "Açarı aç")) { OemGuide.openOverlay(ctx) } })
        add(WizStep("usage", "Ekran vaxtı (Usage access)", "Tətbiq istifadə vaxtını görmək üçün",
            UsageRepository.hasUsageAccess(ctx), listOf("Siyahıda Owly-ni tap → «İcazə ver» aç."),
            listOf("Usage access siyahısı", "Owly-ni tap", "İcazəni aç"), "Aç") { go("usage", listOf("Usage access siyahısı", "Owly-ni tap", "İcazəni aç")) { OemGuide.openUsage(ctx) } })
        add(WizStep("acc", "Bloklama (Accessibility)", "Tətbiq bloklama, limit və qoruma üçün — ƏN VACİB",
            isAccessibilityOn(ctx), accSteps,
            listOf("Accessibility", "Owly-ni tap", "Açarı aç"), "Aç") { go("acc", listOf("Accessibility", "Owly-ni tap", "Açarı aç")) { OemGuide.openAccessibility(ctx) } })
        add(WizStep("notif", "Bildiriş icazəsi", "Kim yazır (WhatsApp, Instagram və s.) görmək üçün",
            OemGuide.notifAccessOn(ctx), listOf("Siyahıda Owly-ni aç → «İcazə ver» təsdiqlə."),
            listOf("Bildiriş icazəsi", "Owly-ni tap", "Aç + təsdiqlə"), "Aç") { go("notif", listOf("Bildiriş icazəsi", "Owly-ni tap", "Aç + təsdiqlə")) { OemGuide.openNotifAccess(ctx) } })
        add(WizStep("battery", "Batareya məhdudiyyətsiz", "Arxa planda dayanmadan işləməsi üçün",
            OemGuide.batteryUnrestricted(ctx), listOf("Owly üçün «Məhdudiyyət yoxdur» / «Optimallaşdırma» söndür seç."),
            listOf("Batareya", "Owly", "Məhdudiyyət yoxdur"), "Aç") { go("battery", listOf("Batareya", "Owly", "Məhdudiyyət yoxdur")) { OemGuide.openBattery(ctx) } })
        if (OemGuide.hasAutostart()) add(WizStep("autostart", "Avto-başlanğıc (Autostart)", "Telefon yenidən açılanda özü işə düşsün",
            null, listOf("Açılan siyahıda Owly-ni aktiv et.", "Açılmasa: Ayarlar → Proqramlar → Owly içindən tap."),
            listOf("Autostart siyahısı", "Owly-ni tap", "Aktiv et"), "Aç") { go("autostart", listOf("Autostart siyahısı", "Owly-ni tap", "Aktiv et")) { OemGuide.openAutostart(ctx) } })
        add(WizStep("admin", "Silmə qoruması (Device admin)", "Uşaq Owly-ni silə bilməsin",
            isAdminOn(ctx), listOf("Açılan ekranda «Aktiv et» bas."), emptyList(), "Aktiv et") { addAdmin() })
        add(WizStep("bgloc", "Arxa planda məkan", "Tətbiq bağlı olanda da yeri göstərsin",
            OemGuide.hasBackgroundLocation(ctx), listOf("Owly → İcazələr → Məkan → «Həmişə icazə ver» seç.", "Əvvəlcə adi məkan icazəsi verilmiş olmalıdır."),
            listOf("İcazələr → Məkan", "Həmişə icazə ver"), "Aç") { go("bgloc", listOf("İcazələr → Məkan", "Həmişə icazə ver")) { OemGuide.openLocation(ctx) } })
    }

    // ⚡ "Do everything": open each remaining step in turn. When the user grants one
    // and returns, we advance to the next automatically (guarded so it never loops:
    // returning WITHOUT granting stops the flow).
    var autoMode by remember { mutableStateOf(false) }
    var autoWatch by remember { mutableStateOf("") }
    val autoPassed = remember { mutableStateListOf<String>() }

    fun nextNeeded(): WizStep? = steps.firstOrNull { it.status != true && it.key !in autoPassed }
    fun advanceAuto() {
        val n = nextNeeded()
        if (n == null) {
            autoMode = false; autoWatch = ""
            android.widget.Toast.makeText(ctx, "✓ Quraşdırma tamamlandı", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        autoWatch = n.key
        // Opening an undetectable (manual) step during the auto run counts as
        // acknowledging it, so it folds into the done area instead of lingering.
        if (n.status == null) prefs.edit().putBoolean("ack_${n.key}", true).apply()
        n.onAction()
    }

    LaunchedEffect(tick) {
        OverlayGuide.stop(ctx)   // back in the wizard → hide the floating hint
        if (autoMode && autoWatch.isNotEmpty()) {
            // autostart can't be detected, so we pass it after opening it once.
            if (autoWatch == "autostart" || OverlayGuide.granted(ctx, autoWatch)) {
                if (autoWatch !in autoPassed) autoPassed.add(autoWatch)
                kotlinx.coroutines.delay(400)
                advanceAuto()
            } else {
                // Permission state can lag a frame after ON_RESUME (the Settings
                // write hasn't propagated yet), so don't abort on a single failed
                // re-check — wait briefly and re-test before stopping the flow.
                kotlinx.coroutines.delay(700)
                if (OverlayGuide.granted(ctx, autoWatch)) {
                    if (autoWatch !in autoPassed) autoPassed.add(autoWatch)
                    kotlinx.coroutines.delay(300)
                    advanceAuto()
                } else {
                    autoMode = false; autoWatch = ""
                }
            }
        }
    }

    // ONE consistent model drives the whole screen, so the three buckets, the
    // header count, the auto button and the "all done" card can never disagree:
    //   granted  (status == true)        → collapsed "✓ N icazə verilib" line
    //   todo     (status == false)       → numbered to-do cards
    //   manual   (status == null)        → "Əl ilə yoxla" section until acked,
    //                                       then folded into the collapsed area.
    val granted = steps.filter { it.status == true }
    val todo = steps.filter { it.status == false }
    val manual = steps.filter { it.status == null }
    val manualPending = manual.filter { !isAcked(it.key) }
    val manualAcked = manual.filter { isAcked(it.key) }
    val doneList = granted + manualAcked

    val doneCount = doneList.size
    val total = steps.size
    // "Everything ready" only when nothing is left to do AND no manual step is
    // still waiting to be acknowledged.
    val allReady = todo.isEmpty() && manualPending.isEmpty()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🛠 Quraşdırma sihirbazı", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Bağla", color = OwlyMut) }
        }
        Text(OemGuide.deviceLabel(), color = OwlyTeal, fontSize = 13.sp)
        Text("Hazır: $doneCount / $total", color = OwlyMut, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))

        // The auto button is driven by the same `todo` bucket, so it shows exactly
        // while there is a detectable step still to grant.
        if (todo.isNotEmpty()) {
            Button(
                onClick = { autoMode = true; autoPassed.clear(); advanceAuto() },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)
            ) { Text(if (autoMode) "⚡ Davam edir…" else "⚡ Hamısını hazırla", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            Text("Hər addımı sıra ilə açır; ayarlarda üzən bələdçi nə edəcəyini göstərir, sən verib qayıdanda növbətiyə keçir.",
                color = OwlyMut, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(14.dp))
        }

        if (oem == OemGuide.Oem.SAMSUNG) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1E0A)), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("⚠ Samsung qeydi", color = OwlyAmber, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Samsung sideload proqramlar üçün accessibility-ni «məhdudlaşdırır». Əvvəlcə Owly-ni açmağa cəhd et (boz çıxacaq), sonra Proqramlar → Owly → ⋮ → «Allow restricted settings» ver. One UI 6.1.1+-da əvvəlcə «Auto Blocker»-i söndür.",
                        color = Color(0xFFE8D9B8), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        // To-do list: numbered cards for detectable, not-yet-granted steps only.
        // `key(s.key)` ties each card's expand/collapse state to the item identity,
        // so removing one granted step doesn't shift another's open/closed state.
        if (allReady) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E241C)), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✓ Hər şey hazırdır", color = OwlyTeal, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Bütün icazələr verilib. Owly tam işləyir.", color = OwlyMut, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        } else {
            todo.forEachIndexed { i, s ->
                key(s.key) { WizCard(i + 1, s) }
                Spacer(Modifier.height(10.dp))
            }
        }

        // Undetectable (manual) steps live in their own small section. Opening one
        // sets its ack flag so on return it folds into the collapsed/done area and
        // leaves the screen — "icazə verilən şeylər ekrandan itir".
        if (manualPending.isNotEmpty()) {
            Text("Əl ilə yoxla", color = OwlyMut, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            manualPending.forEach { s ->
                key(s.key) {
                    WizCard(null, s.copy(onAction = {
                        prefs.edit().putBoolean("ack_${s.key}", true).apply()
                        s.onAction()
                        tick++   // fold it into the done area immediately
                    }))
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        if (doneList.isNotEmpty()) {
            DoneCollapsed(doneList)
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun DoneCollapsed(done: List<WizStep>) {
    var open by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✓", color = OwlyTeal, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                Text("${done.size} icazə verilib", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(if (open) "▲" else "▼", color = OwlyMut, fontSize = 12.sp)
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                done.forEach { d ->
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("✓  ", color = OwlyTeal, fontSize = 13.sp)
                        Text(d.title, color = Color(0xFFCAD6D6), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun WizCard(index: Int?, s: WizStep) {
    var open by remember { mutableStateOf(false) }
    val (mark, markColor) = when (s.status) {
        true -> "✓" to OwlyTeal
        false -> "✗" to Color(0xFFF87171)
        null -> "•" to OwlyMut
    }
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(mark, color = markColor, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (index != null) "$index. ${s.title}" else s.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(s.why, color = OwlyMut, fontSize = 12.sp)
                }
                Text(if (open) "▲" else "▼", color = OwlyMut, fontSize = 12.sp)
            }
            if (open) {
                Spacer(Modifier.height(10.dp))
                s.steps.forEach { line ->
                    Row(Modifier.padding(bottom = 6.dp)) {
                        Text("•  ", color = OwlyTeal, fontSize = 13.sp)
                        Text(line, color = Color(0xFFCAD6D6), fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = s.onAction, modifier = Modifier.fillMaxWidth()) { Text(s.actionLabel, fontWeight = FontWeight.Bold) }
        }
    }
}
