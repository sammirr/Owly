package com.owly.kids

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.Intent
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
    val title: String,
    val why: String,
    val status: Boolean?,      // true = done, false = not yet, null = can't detect (manual)
    val steps: List<String>,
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

    // Reading `tick` here makes the whole screen recompose on resume, so every
    // status function below re-runs and the checkmarks update live.
    val coreOk = tick.let { coreGranted(ctx) && OemGuide.postNotifGranted(ctx) }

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

    val steps = buildList {
        add(WizStep("Əsas icazələr", "Məkan, zəng, mesaj" + if (Build.VERSION.SDK_INT >= 33) ", bildiriş" else "",
            coreOk, listOf("Açılan pəncərədə hamısına «İcazə ver» bas."), "İcazə ver") { requestCore() })
        add(WizStep("Ekran vaxtı (Usage access)", "Tətbiq istifadə vaxtını görmək üçün",
            UsageRepository.hasUsageAccess(ctx), listOf("Siyahıda Owly-ni tap → «İcazə ver» aç."), "Aç") { OemGuide.openUsage(ctx) })
        add(WizStep("Bloklama (Accessibility)", "Tətbiq bloklama, limit və qoruma üçün — ƏN VACİB",
            isAccessibilityOn(ctx), accSteps, "Aç") { OemGuide.openAccessibility(ctx) })
        add(WizStep("Üstdə göstərmə", "Kilid ekranı və xəbərdarlıqlar üçün",
            OemGuide.canOverlay(ctx), overlaySteps, "Aç") { OemGuide.openOverlay(ctx) })
        add(WizStep("Bildiriş icazəsi", "Kim yazır (WhatsApp, Instagram və s.) görmək üçün",
            OemGuide.notifAccessOn(ctx), listOf("Siyahıda Owly-ni aç → «İcazə ver» təsdiqlə."), "Aç") { OemGuide.openNotifAccess(ctx) })
        add(WizStep("Batareya məhdudiyyətsiz", "Arxa planda dayanmadan işləməsi üçün",
            OemGuide.batteryUnrestricted(ctx), listOf("Owly üçün «Məhdudiyyət yoxdur» / «Optimallaşdırma» söndür seç."), "Aç") { OemGuide.openBattery(ctx) })
        if (OemGuide.hasAutostart()) add(WizStep("Avto-başlanğıc (Autostart)", "Telefon yenidən açılanda özü işə düşsün",
            null, listOf("Açılan siyahıda Owly-ni aktiv et.", "Açılmasa: Ayarlar → Proqramlar → Owly içindən tap."), "Aç") { OemGuide.openAutostart(ctx) })
        add(WizStep("Silmə qoruması (Device admin)", "Uşaq Owly-ni silə bilməsin",
            isAdminOn(ctx), listOf("Açılan ekranda «Aktiv et» bas."), "Aktiv et") { addAdmin() })
        add(WizStep("Arxa planda məkan", "Tətbiq bağlı olanda da yeri göstərsin",
            OemGuide.hasBackgroundLocation(ctx), listOf("Owly → İcazələr → Məkan → «Həmişə icazə ver» seç.", "Əvvəlcə adi məkan icazəsi verilmiş olmalıdır."), "Aç") { OemGuide.openLocation(ctx) })
    }

    val doneCount = steps.count { it.status == true }
    val totalDetectable = steps.count { it.status != null }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🛠 Quraşdırma sihirbazı", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Bağla", color = OwlyMut) }
        }
        Text(OemGuide.deviceLabel(), color = OwlyTeal, fontSize = 13.sp)
        Text("Hazır: $doneCount / $totalDetectable", color = OwlyMut, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))

        if (oem == OemGuide.Oem.SAMSUNG) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1E0A)), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("⚠ Samsung qeydi", color = OwlyAmber, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Samsung sideload proqramlar üçün accessibility-ni «məhdudlaşdırır». Əvvəlcə Owly-ni açmağa cəhd et (boz çıxacaq), sonra Proqramlar → Owly → ⋮ → «Allow restricted settings» ver. One UI 6.1.1+-da əvvəlcə «Auto Blocker»-i söndür.",
                        color = Color(0xFFE8D9B8), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        steps.forEachIndexed { i, s -> WizCard(i + 1, s); Spacer(Modifier.height(10.dp)) }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun WizCard(index: Int, s: WizStep) {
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
                    Text("$index. ${s.title}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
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
