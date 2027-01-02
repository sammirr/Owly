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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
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

// Palette matching the approved prototype.
private val WTeal = Color(0xFF17C4AC)
private val WTeal2 = Color(0xFF0E9B88)
private val WGreen = Color(0xFF34D399)
private val WCard = Color(0xFF121C19)
private val WLine = Color(0xFF1C2B27)
private val WMut = Color(0xFF79908B)
private val WTx = Color(0xFFEAF4F2)

private fun stepIcon(key: String): String = when (key) {
    "core" -> "🔑"; "overlay" -> "🪟"; "usage" -> "⏱️"; "acc" -> "🛡️"
    "notif" -> "💬"; "battery" -> "🔋"; "autostart" -> "🔄"; "admin" -> "🔒"; "bgloc" -> "📍"
    else -> "•"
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
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, s("Owly-nin uşaq telefonundan silinməsinin qarşısını alır.", "Prevents Owly from being removed from the child's phone."))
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
    // POST_NOTIFICATIONS is NOT required for the core step: Owly's own
    // notifications are IMPORTANCE_MIN (hidden) and the foreground service runs
    // without it, so a denied notification permission must not keep the core
    // step stuck in "to-do". Core is complete once location + call log + SMS are
    // granted. requestCore() still asks for POST_NOTIFICATIONS opportunistically.
    val coreOk = tick.let { coreGranted(ctx) }

    // Per-sub-permission diagnostics for the core step, so the core card never
    // lingers "not done" with no explanation of which permission is still missing.
    fun permGranted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val coreMissing = tick.let {
        buildList {
            if (!permGranted(Manifest.permission.ACCESS_FINE_LOCATION)) add(s("Məkan", "Location"))
            if (!permGranted(Manifest.permission.READ_CALL_LOG)) add(s("Zəng qeydləri", "Call log"))
            if (!permGranted(Manifest.permission.READ_SMS)) add(s("Mesajlar", "Messages"))
        }
    }
    val coreSteps = buildList {
        add(s("Açılan pəncərədə hamısına «İcazə ver» bas.", "Tap «Allow» on every prompt that appears."))
        if (coreMissing.isNotEmpty()) add(s("Hələ çatışmayan: ", "Still missing: ") + coreMissing.joinToString(", ") + ".")
        // Samsung marks SMS/Call-log "restricted" for sideloaded apps, so the grant
        // silently fails until restricted settings are allowed — tell the user how.
        if (oem == OemGuide.Oem.SAMSUNG) add(
            s("Samsung: «Mesajlar»/«Zəng qeydləri» boz qalırsa — Ayarlar → Proqramlar → Owly → ⋮ → «Allow restricted settings» → təsdiqlə, sonra «İcazə ver» bas.", "Samsung: if «Messages»/«Call log» stay greyed out — Settings → Apps → Owly → ⋮ → «Allow restricted settings» → confirm, then tap «Allow».")
        )
    }

    val accSteps = when (oem) {
        OemGuide.Oem.SAMSUNG -> listOf(
            s("Ayarlar → Əlçatımlılıq → Quraşdırılmış proqramlar → Owly — açmağa çalış; «Məhdudlaşdırılmış parametr» çıxsın, OK bas.", "Settings → Accessibility → Installed apps → Owly — try to turn it on; if «Restricted setting» appears, tap OK."),
            s("Ayarlar → Proqramlar → Owly → yuxarı sağda ⋮ (One UI 6-da səhifənin altında) → «Allow restricted settings» → PIN/barmaq izi ilə təsdiqlə.", "Settings → Apps → Owly → ⋮ top-right (bottom of page on One UI 6) → «Allow restricted settings» → confirm with PIN/fingerprint."),
            s("Geri → Əlçatımlılıq → Owly → aç → «İcazə ver».", "Back → Accessibility → Owly → turn on → «Allow»."),
            s("Hələ qoymursa: Ayarlar → Təhlükəsizlik və məxfilik → Auto Blocker → söndür, sonra təkrar et.", "If it still won't allow: Settings → Security & privacy → Auto Blocker → turn off, then retry.")
        )
        OemGuide.Oem.XIAOMI -> listOf(
            s("Ayarlar → Əlavə ayarlar → Əlçatımlılıq → Owly → aç.", "Settings → Additional settings → Accessibility → Owly → turn on."),
            s("«Məhdudlaşdırılmış parametr» çıxsa: Ayarlar → Proqramlar → Owly → ⋮ (və ya aşağı) → «Allow restricted settings» → təsdiqlə, sonra yenidən aç.", "If «Restricted setting» appears: Settings → Apps → Owly → ⋮ (or bottom) → «Allow restricted settings» → confirm, then turn it on again.")
        )
        OemGuide.Oem.OPPO, OemGuide.Oem.REALME, OemGuide.Oem.ONEPLUS -> listOf(
            s("Ayarlar → Əlavə ayarlar → Əlçatımlılıq → Yüklənmiş proqramlar → Owly → aç.", "Settings → Additional settings → Accessibility → Installed apps → Owly → turn on."),
            s("Məhdudlaşdırılsa: Ayarlar → Proqramlar → Owly → «Allow restricted settings» → təsdiqlə, sonra yenidən aç.", "If restricted: Settings → Apps → Owly → «Allow restricted settings» → confirm, then turn it on again.")
        )
        OemGuide.Oem.VIVO -> listOf(
            s("Ayarlar → Digər ayarlar → Əlçatımlılıq → Owly → aç.", "Settings → Other settings → Accessibility → Owly → turn on."),
            s("Məhdudlaşdırılsa: App info səhifəsindən «Allow restricted settings» → təsdiqlə.", "If restricted: from the App info page → «Allow restricted settings» → confirm.")
        )
        OemGuide.Oem.HUAWEI, OemGuide.Oem.HONOR -> listOf(
            s("Ayarlar → Əlçatımlılıq → Owly → aç.", "Settings → Accessibility → Owly → turn on."),
            s("Məhdudlaşdırılsa: App info səhifəsindən «Allow restricted settings» → təsdiqlə.", "If restricted: from the App info page → «Allow restricted settings» → confirm.")
        )
        else -> listOf(
            s("Ayarlar → Əlçatımlılıq → Owly → aç.", "Settings → Accessibility → Owly → turn on."),
            s("«Məhdudlaşdırılmış parametr» çıxsa: Ayarlar → Proqramlar → Owly → ⋮ → «Allow restricted settings» → təsdiqlə, sonra yenidən aç.", "If «Restricted setting» appears: Settings → Apps → Owly → ⋮ → «Allow restricted settings» → confirm, then turn it on again.")
        )
    }

    val overlaySteps = if (oem == OemGuide.Oem.XIAOMI) listOf(
        s("Açılan siyahıda Owly üçün «Üstdə göstər» icazəsini aç.", "In the list, turn on «Display over other apps» for Owly."),
        s("XİAOMİ ƏLAVƏ (vacib): Ayarlar → Proqramlar → Owly → Digər icazələr → «Arxa fonda işləyərkən pop-up göstər» aç — bu olmadan kilid/limit bəzən işləmir.", "XIAOMI EXTRA (important): Settings → Apps → Owly → Other permissions → turn on «Show pop-up while running in background» — without it lock/limit sometimes don't work.")
    ) else listOf(s("Açılan siyahıda Owly üçün «Üstdə göstər» / «Üstdə görün» icazəsini aç.", "In the list, turn on «Display over other apps» / «Appear on top» for Owly."))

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
        add(WizStep("core", s("Əsas icazələr", "Core permissions"), s("Məkan, zəng, mesaj", "Location, calls, SMS") + if (Build.VERSION.SDK_INT >= 33) s(", bildiriş", ", notifications") else "",
            coreOk, coreSteps, emptyList(), s("İcazə ver", "Allow")) { requestCore() })
        // Overlay (display-over-apps) goes EARLY: it is a simple single switch, and once
        // it is on the floating guide works for every later step (incl. accessibility),
        // and auto-grant works for notification/battery after accessibility is on.
        // Skipped on Android Go, where the permission can't be granted.
        if (!isGo) add(WizStep("overlay", s("Üstdə göstərmə", "Display over apps"), s("Kilid ekranı, xəbərdarlıqlar və sihirbaz bələdçisi üçün", "For the lock screen, alerts and the wizard guide"),
            OemGuide.canOverlay(ctx), overlaySteps,
            listOf(s("Üstdə göstər", "Display over apps"), s("Owly-ni tap", "Find Owly"), s("Açarı aç", "Turn on the switch")), s("Aç", "Open")) { go("overlay", listOf(s("Üstdə göstər", "Display over apps"), s("Owly-ni tap", "Find Owly"), s("Açarı aç", "Turn on the switch"))) { OemGuide.openOverlay(ctx) } })
        add(WizStep("usage", s("Ekran vaxtı (Usage access)", "Screen time (Usage access)"), s("Tətbiq istifadə vaxtını görmək üçün", "To see app usage time"),
            UsageRepository.hasUsageAccess(ctx), listOf(s("Siyahıda Owly-ni tap → «İcazə ver» aç.", "Find Owly in the list → turn on «Allow».")),
            listOf(s("Usage access siyahısı", "Usage access list"), s("Owly-ni tap", "Find Owly"), s("İcazəni aç", "Turn on the permission")), s("Aç", "Open")) { go("usage", listOf(s("Usage access siyahısı", "Usage access list"), s("Owly-ni tap", "Find Owly"), s("İcazəni aç", "Turn on the permission"))) { OemGuide.openUsage(ctx) } })
        add(WizStep("acc", s("Bloklama (Accessibility)", "Blocking (Accessibility)"), s("Tətbiq bloklama, limit və qoruma üçün — ƏN VACİB", "For app blocking, limits and protection — MOST IMPORTANT"),
            isAccessibilityOn(ctx), accSteps,
            listOf("Accessibility", s("Owly-ni tap", "Find Owly"), s("Açarı aç", "Turn on the switch")), s("Aç", "Open")) { go("acc", listOf("Accessibility", s("Owly-ni tap", "Find Owly"), s("Açarı aç", "Turn on the switch"))) { OemGuide.openAccessibility(ctx) } })
        add(WizStep("notif", s("Bildiriş icazəsi", "Notification access"), s("Kim yazır (WhatsApp, Instagram və s.) görmək üçün", "To see who messages (WhatsApp, Instagram, etc.)"),
            OemGuide.notifAccessOn(ctx), listOf(s("Siyahıda Owly-ni aç → «İcazə ver» təsdiqlə.", "Open Owly in the list → confirm «Allow».")),
            listOf(s("Bildiriş icazəsi", "Notification access"), s("Owly-ni tap", "Find Owly"), s("Aç + təsdiqlə", "Open + confirm")), s("Aç", "Open")) { go("notif", listOf(s("Bildiriş icazəsi", "Notification access"), s("Owly-ni tap", "Find Owly"), s("Aç + təsdiqlə", "Open + confirm"))) { OemGuide.openNotifAccess(ctx) } })
        add(WizStep("battery", s("Batareya məhdudiyyətsiz", "Battery unrestricted"), s("Arxa planda dayanmadan işləməsi üçün", "So it keeps running in the background"),
            OemGuide.batteryUnrestricted(ctx), listOf(s("Owly üçün «Məhdudiyyət yoxdur» / «Optimallaşdırma» söndür seç.", "For Owly choose «Unrestricted» / turn off «Optimize».")),
            listOf(s("Batareya", "Battery"), "Owly", s("Məhdudiyyət yoxdur", "Unrestricted")), s("Aç", "Open")) { go("battery", listOf(s("Batareya", "Battery"), "Owly", s("Məhdudiyyət yoxdur", "Unrestricted"))) { OemGuide.openBattery(ctx) } })
        if (OemGuide.hasAutostart()) add(WizStep("autostart", s("Avto-başlanğıc (Autostart)", "Auto-start (Autostart)"), s("Telefon yenidən açılanda özü işə düşsün", "So it starts by itself when the phone reboots"),
            null, listOf(s("Açılan siyahıda Owly-ni aktiv et.", "Enable Owly in the list that appears."), s("Açılmasa: Ayarlar → Proqramlar → Owly içindən tap.", "If it doesn't open: find it via Settings → Apps → Owly.")),
            listOf(s("Autostart siyahısı", "Autostart list"), s("Owly-ni tap", "Find Owly"), s("Aktiv et", "Activate")), s("Aç", "Open")) { go("autostart", listOf(s("Autostart siyahısı", "Autostart list"), s("Owly-ni tap", "Find Owly"), s("Aktiv et", "Activate"))) { OemGuide.openAutostart(ctx) } })
        add(WizStep("admin", s("Silmə qoruması (Device admin)", "Delete protection (Device admin)"), s("Uşaq Owly-ni silə bilməsin", "So the child can't delete Owly"),
            isAdminOn(ctx), listOf(s("Açılan ekranda «Aktiv et» bas.", "Tap «Activate» on the screen that appears.")), emptyList(), s("Aktiv et", "Activate")) { addAdmin() })
        add(WizStep("bgloc", s("Arxa planda məkan", "Background location"), s("Tətbiq bağlı olanda da yeri göstərsin", "Shows location even when the app is closed"),
            OemGuide.hasBackgroundLocation(ctx), listOf(s("Owly → İcazələr → Məkan → «Həmişə icazə ver» seç.", "Owly → Permissions → Location → choose «Allow all the time»."), s("Əvvəlcə adi məkan icazəsi verilmiş olmalıdır.", "Regular location permission must be granted first.")),
            listOf(s("İcazələr → Məkan", "Permissions → Location"), s("Həmişə icazə ver", "Allow all the time")), s("Aç", "Open")) { go("bgloc", listOf(s("İcazələr → Məkan", "Permissions → Location"), s("Həmişə icazə ver", "Allow all the time"))) { OemGuide.openLocation(ctx) } })
    }

    // battery / background-location detection is unreliable on some OEMs (Samsung
    // "Unrestricted" and "Allow all the time" don't flip the flag we can read), so
    // they — like autostart — fold into "done" once the user has opened them, even
    // if we can't confirm the grant. A step is "effectively done" if detected true
    // OR it is a soft step the user already opened (acknowledged).
    val softKeys = setOf("battery", "bgloc", "autostart")
    fun effDone(s: WizStep) = s.status == true || (s.key in softKeys && isAcked(s.key))
    fun ackSoft(s: WizStep) { if (s.key in softKeys) prefs.edit().putBoolean("ack_${s.key}", true).apply() }

    // ⚡ "Do everything": open each remaining step in turn. When the user grants one
    // and returns, we advance to the next automatically (guarded so it never loops:
    // returning WITHOUT granting stops the flow).
    var autoMode by remember { mutableStateOf(false) }
    var autoWatch by remember { mutableStateOf("") }
    val autoPassed = remember { mutableStateListOf<String>() }

    fun nextNeeded(): WizStep? = steps.firstOrNull { !effDone(it) && it.key !in autoPassed }
    fun advanceAuto() {
        val n = nextNeeded()
        if (n == null) {
            autoMode = false; autoWatch = ""
            android.widget.Toast.makeText(ctx, s("✓ Quraşdırma tamamlandı", "✓ Setup complete"), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        autoWatch = n.key
        // Opening a soft / undetectable step during the auto run counts as
        // acknowledging it, so it folds into the done area instead of lingering.
        ackSoft(n)
        n.onAction()
    }

    LaunchedEffect(tick) {
        OverlayGuide.stop(ctx)   // back in the wizard → hide the floating hint
        if (autoMode && autoWatch.isNotEmpty()) {
            // Soft steps (battery/bgloc/autostart) can't be detected reliably, so we
            // pass them after opening once; detectable ones need a real grant.
            if (autoWatch in softKeys || OverlayGuide.granted(ctx, autoWatch)) {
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

    // ONE consistent model drives the whole screen via effDone(), so the buckets,
    // the header count, the auto button and the "all done" card can never disagree:
    //   done          → collapsed s("✓ N icazə verilib", "✓ N granted") line (detected OR soft+acked)
    //   todo          → numbered to-do cards (detectable, not done)
    //   manualPending → s("Əl ilə yoxla", "Check manually") section (autostart not yet acked)
    val doneList = steps.filter { effDone(it) }
    val todo = steps.filter { !effDone(it) && it.status != null }
    val manualPending = steps.filter { !effDone(it) && it.status == null }

    val doneCount = doneList.size
    val total = steps.size
    val allReady = todo.isEmpty() && manualPending.isEmpty()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            Text(s("Bağla", "Close"), color = WMut, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClose() }.padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Spacer(Modifier.height(4.dp))

        // Header: owl logo + s("Quraşdırma", "Setup") + device, with the progress ring.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0E1714)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.owl), "Owly", modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(s("Quraşdırma", "Setup"), color = WTx, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(OemGuide.deviceLabel(), color = WMut, fontSize = 12.sp)
            }
            ProgressRing(doneCount, total)
        }
        Spacer(Modifier.height(18.dp))

        // ⚡ auto button — shows exactly while a detectable step is still to grant.
        if (todo.isNotEmpty()) {
            AutoButton(autoMode) { autoMode = true; autoPassed.clear(); advanceAuto() }
            Spacer(Modifier.height(4.dp))
        }

        if (oem == OemGuide.Oem.SAMSUNG && todo.any { it.key == "acc" }) {
            Spacer(Modifier.height(14.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF241A08)), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text(s("⚠ Samsung qeydi", "⚠ Samsung note"), color = OwlyAmber, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(s("Samsung sideload proqramlara accessibility-ni «məhdudlaşdırır». Əvvəlcə Owly-ni açmağa cəhd et (boz çıxar), sonra Proqramlar → Owly → ⋮ → «Allow restricted settings» ver. One UI 6.1.1+-da əvvəlcə «Auto Blocker»-i söndür.", "Samsung «restricts» accessibility for sideloaded apps. First try to turn Owly on (it greys out), then Apps → Owly → ⋮ → «Allow restricted settings». On One UI 6.1.1+ turn off «Auto Blocker» first."),
                        color = Color(0xFFE8D9B8), fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        if (allReady) {
            Spacer(Modifier.height(14.dp))
            FinishCard()
        } else {
            SectionLabel(s("Qalan addımlar", "Remaining steps"))
            todo.forEach { s ->
                // Soft steps (battery/bgloc) fold once opened, since their grant can't
                // be detected reliably — ack them when the user taps s("Aç", "Open").
                val shown = if (s.key in softKeys) s.copy(onAction = { ackSoft(s); s.onAction() }) else s
                key(s.key) { WizCard(shown) }
                Spacer(Modifier.height(11.dp))
            }
        }

        // Undetectable (manual) steps — their own section; opening one acks it so on
        // return it folds into s("Verilənlər", "Granted") and leaves the screen.
        if (manualPending.isNotEmpty()) {
            SectionLabel(s("Əl ilə yoxla", "Check manually"))
            manualPending.forEach { s ->
                key(s.key) {
                    WizCard(s.copy(onAction = {
                        prefs.edit().putBoolean("ack_${s.key}", true).apply()
                        s.onAction()
                        tick++
                    }))
                }
                Spacer(Modifier.height(11.dp))
            }
        }

        if (doneList.isNotEmpty()) {
            SectionLabel(s("Verilənlər", "Granted"))
            DoneCollapsed(doneList)
        }
        Spacer(Modifier.height(26.dp))
    }
}

@Composable
private fun ProgressRing(done: Int, total: Int) {
    val frac = if (total > 0) done.toFloat() / total else 0f
    Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(54.dp)) {
            val sw = 5.dp.toPx()
            val inset = sw / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(WLine, -90f, 360f, false, topLeft, arcSize, style = Stroke(sw))
            drawArc(WTeal, -90f, 360f * frac, false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Text("$done/$total", color = WTx, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun AutoButton(running: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(WTeal, WTeal2)))
            .clickable(enabled = !running) { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("⚡", fontSize = 22.sp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(if (running) s("Davam edir…", "In progress…") else s("Avtomatik qur", "Auto setup"), color = Color(0xFF05221D), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(s("Qalan icazələri ardıcıl özü açır", "Opens the remaining permissions one by one"), color = Color(0xCC05221D), fontSize = 12.sp)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), color = WMut, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 20.dp, bottom = 11.dp, start = 2.dp))
}

@Composable
private fun FinishCard() {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E241C)), shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1D4A3C))) {
        Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🎉", fontSize = 38.sp)
            Text(s("Hər şey hazırdır", "Everything is ready"), color = WGreen, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 8.dp))
            Text(s("Bütün icazələr verildi. Owly tam işləyir.", "All permissions granted. Owly works fully."), color = WMut, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp))
        }
    }
}

@Composable
private fun DoneCollapsed(done: List<WizStep>) {
    var open by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1714)), shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, WLine)) {
        Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0x2634D399)), contentAlignment = Alignment.Center) {
                    Text("✓", color = WGreen, fontSize = 15.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(11.dp))
                Text(s("İcazə verilib", "Granted"), color = WTx, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${done.size}", color = WMut, fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Text(if (open) "▲" else "▼", color = WMut, fontSize = 11.sp)
            }
            if (open) {
                Spacer(Modifier.height(10.dp))
                done.forEach { d ->
                    Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("✓  ", color = WGreen, fontSize = 13.sp)
                        Text(d.title, color = Color(0xFFCAD6D6), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun WizCard(s: WizStep) {
    var open by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = WCard), shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, WLine)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x2617C4AC)), contentAlignment = Alignment.Center) {
                    Text(stepIcon(s.key), fontSize = 19.sp)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { open = !open }) {
                    Text(s.title, color = WTx, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(s.why, color = WMut, fontSize = 12.sp)
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(11.dp)).background(Color(0x2917C4AC))
                        .clickable { s.onAction() }.padding(horizontal = 17.dp, vertical = 9.dp)
                ) { Text(s.actionLabel, color = WTeal, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold) }
            }
            if (open && s.steps.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                s.steps.forEach { line ->
                    Row(Modifier.padding(bottom = 6.dp)) {
                        Text("•  ", color = WTeal, fontSize = 13.sp)
                        Text(line, color = Color(0xFFCAD6D6), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
