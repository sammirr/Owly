package com.owly.parent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Palette (premium design)
// The accent colour is theme-driven: the parent picks one of a few palettes in
// Settings and the whole app recolours. `Accent`/`Accent2` are property getters
// that read Compose-observable state, so every existing reference recolours live.
data class OwlTheme(
    val key: String, val az: String, val en: String,
    val accent: Color, val accent2: Color,
    val heroA: Color, val heroB: Color, val glow: Color,
)

object ThemeState {
    val themes = listOf(
        OwlTheme("teal", "Teal", "Teal", Color(0xFF2DD4BF), Color(0xFF22D3EE),
            Color(0xFF123A33), Color(0xFF0D2A3A), Color(0x242DD4A0)),
        OwlTheme("purple", "Mor", "Purple", Color(0xFF9B6CFF), Color(0xFF7A4FE0),
            Color(0xFF2A1B4A), Color(0xFF1A1430), Color(0x249B6CFF)),
        OwlTheme("blue", "Mavi", "Blue", Color(0xFF4AA8FF), Color(0xFF2D6CDF),
            Color(0xFF15315A), Color(0xFF0D2036), Color(0x244AA8FF)),
        OwlTheme("orange", "Narıncı", "Orange", Color(0xFFFF9A3C), Color(0xFFE07A1F),
            Color(0xFF4A2E12), Color(0xFF301E0D), Color(0x24FF9A3C)),
    )
    var cur by mutableStateOf(themes[0])
        private set

    fun init(ctx: Context) {
        val k = ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).getString("theme", "teal")
        cur = themes.firstOrNull { it.key == k } ?: themes[0]
    }

    fun set(ctx: Context, key: String) {
        cur = themes.firstOrNull { it.key == key } ?: themes[0]
        ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).edit().putString("theme", cur.key).apply()
    }
}

val Accent: Color get() = ThemeState.cur.accent
val Accent2: Color get() = ThemeState.cur.accent2

/** Clock display format for schedule times. Storage stays 24h "HH:MM"; this only
 *  changes how times are shown to the parent (24-hour vs 12-hour AM/PM). */
object ClockFmt {
    var ampm by mutableStateOf(false)
        private set

    fun init(ctx: Context) {
        ampm = ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).getString("clock", "24") == "ampm"
    }

    fun set(ctx: Context, useAmPm: Boolean) {
        ampm = useAmPm
        ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).edit().putString("clock", if (useAmPm) "ampm" else "24").apply()
    }

    /** "HH:MM" (24h storage) -> display string in the chosen format. */
    fun fmtHm(hm: String): String {
        val p = hm.split(":")
        val h = p.getOrNull(0)?.toIntOrNull() ?: return hm
        val m = p.getOrNull(1)?.toIntOrNull() ?: 0
        if (!ampm) return String.format("%02d:%02d", h, m)
        val suffix = if (h < 12) "AM" else "PM"
        val h12 = when { h % 12 == 0 -> 12; else -> h % 12 }
        return String.format("%d:%02d %s", h12, m, suffix)
    }
}

val Amber = Color(0xFFFBBF24)
val Bg = Color(0xFF17231F)
val CardC = Color(0xFF141D2E)
val Card2 = Color(0xFF1A2638)
val Line = Color(0xFF23314A)
val Txt = Color(0xFFEEF4FB)
val Mut = Color(0xFF8EA2BD)
val GreenC = Color(0xFF34D399)
val RedC = Color(0xFFF87171)

const val DAILY_LIMIT_MS = 12_600_000L // 3h 30m — for the ring

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.init(this)
        ThemeState.init(this)
        ClockFmt.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardC)) {
                OwlBackground { Root() }
            }
        }
    }
}

/** App-wide background: deep teal-navy with a teal glow and the Owly owl as a
 *  faint watermark near the bottom, behind the content. */
@Composable
fun OwlBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1A20), Color(0xFF070E16))))
    ) {
        // Soft accent glow centered low (tracks the chosen theme).
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(ThemeState.cur.glow, Color(0x00000000)), radius = 950f)
            )
        )
        // Owl watermark at the bottom.
        Image(
            painterResource(R.drawable.owl), null,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(1.02f).alpha(0.07f),
            contentScale = ContentScale.FillWidth
        )
        content()
    }
}

@Composable
fun Root() {
    val ctx = LocalContext.current
    var loggedIn by remember { mutableStateOf(Api.token(ctx) != null) }
    if (loggedIn) MainShell(onLogout = { Api.setToken(ctx, null); loggedIn = false })
    else AuthScreen(onDone = { loggedIn = true })
}

/* ---------------- Auth ---------------- */
@Composable
fun AuthScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun go(register: Boolean) {
        if (user.isBlank() || pass.isBlank()) { error = s("İstifadəçi adı və şifrə lazımdır", "Username and password are required"); return }
        busy = true; error = null
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                try { if (register) Api.register(ctx, user.trim(), pass) else Api.login(ctx, user.trim(), pass); null }
                catch (e: Api.ApiException) { e.msgText }
                catch (e: Exception) { s("Serverə qoşulmaq alınmadı", "Couldn't reach the server") }
            }
            busy = false
            if (err == null) onDone() else error = err
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(50.dp))
        Text("Owly P", color = Accent, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Text(s("Owly girişi", "Owly login"), color = Mut, fontSize = 15.sp)
        Spacer(Modifier.height(30.dp))
        OutlinedTextField(user, { user = it }, label = { Text(s("İstifadəçi adı", "Username")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pass, { pass = it }, label = { Text(s("Şifrə", "Password")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        error?.let { Spacer(Modifier.height(10.dp)); Text(it, color = RedC, fontSize = 13.sp) }
        Spacer(Modifier.height(22.dp))
        Button(onClick = { go(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text(if (busy) "..." else s("Giriş", "Log in"), fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { go(true) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text(s("Yeni hesab yarat", "Create account")) }
    }
}

/* ---------------- Main shell + bottom nav ---------------- */
data class CStat(val totalMs: Long = 0, val calls: Int = 0, val msgs: Int = 0, val blocked: Int = 0, val hasLoc: Boolean = false)

@Composable
fun MainShell(onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var children by remember { mutableStateOf<List<Api.Child>>(emptyList()) }
    // Per-child stats kept in a snapshot map so they update incrementally and survive
    // cancel/restart of the fetch loop (a 30s tick or any user action bumps refresh).
    val stats = remember { mutableStateMapOf<Int, CStat>() }
    var pairCode by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    var route by remember { mutableStateOf("home") }   // home | detail | settings
    var current by remember { mutableStateOf<Api.Child?>(null) }
    var detailTab by remember { mutableStateOf("loc") }

    LaunchedEffect(refresh) {
        if (children.isEmpty()) status = s("Yüklənir...", "Loading...")   // only on first load, not auto-refresh
        val res = withContext(Dispatchers.IO) { try { Result.success(Api.children(ctx)) } catch (e: Exception) { Result.failure(e) } }
        res.onSuccess { list ->
            children = list; status = null
            // Keep the selected child but refresh its object (locked / online state).
            current = list.find { it.id == current?.id } ?: list.firstOrNull()
        }.onFailure { e ->
            // On an expired/invalid token, clear it and drop back to the sign-in screen
            // instead of stranding the user on an empty home with a generic error.
            if (e is Api.ApiException && e.code == 401) onLogout()
            else status = s("Qoşulmaq alınmadı — server işləyir?", "Couldn't connect — is the server running?")
        }
    }
    // Per-child stats fetched in a separate effect, assigned incrementally as each child
    // completes, so a slow network or rapid user actions don't leave the tiles at 0/stale.
    LaunchedEffect(children) {
        for (c in children) {
            val s = withContext(Dispatchers.IO) {
                val tot = try { Api.usageDetailed(ctx, c.id).firstOrNull()?.totalMs ?: 0L } catch (e: Exception) { 0L }
                val ca = try { Api.calls(ctx, c.id).size } catch (e: Exception) { 0 }
                val ms = try { Api.messages(ctx, c.id).size } catch (e: Exception) { 0 }
                val bl = try { Api.blocked(ctx, c.id).size } catch (e: Exception) { 0 }
                CStat(tot, ca, ms, bl, c.lat != null)
            }
            stats[c.id] = s
        }
    }
    // Auto-refresh every 30s so online/offline and stats stay current on their own.
    // Lifecycle-aware so it pauses while the app is not visible and cancels cleanly.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                kotlinx.coroutines.delay(30_000)
                refresh++
            }
        }
    }
    LaunchedEffect(Unit) {
        val l = withContext(Dispatchers.IO) { Updater.fetchLatest() }
        if (l != null && Updater.isNewer(l)) update = l
    }

    fun openDetail(c: Api.Child?, tab: String) { if (c != null) { current = c; detailTab = tab; route = "detail" } }

    val navSel = when {
        route == "settings" -> 3
        route == "detail" && detailTab == "apps" -> 1
        route == "detail" && detailTab == "live" -> 2
        route == "detail" -> -1   // loc/calls/msg/notif/report: highlight nothing
        else -> 0
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (route) {
                "settings" -> SettingsScreen(onLogout)
                "report" -> ReportScreen(current ?: children.firstOrNull())
                "detail" -> current?.let { ChildDetail(it, detailTab, { detailTab = it }, onBack = { route = "home" }) }
                else -> HomeScreen(
                    children = children, stats = stats, status = status,
                    pairCode = pairCode, update = update, updateStatus = updateStatus,
                    onPair = {
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { try { Result.success(Api.newPairCode(ctx)) } catch (e: Exception) { Result.failure(e) } }
                            r.onSuccess { pairCode = it }.onFailure { status = s("Kod alınmadı", "Couldn't get code") }
                        }
                    },
                    current = current,
                    onRefresh = { refresh++ },
                    onSelectChild = { current = it },
                    onOpenTab = { ch, tab -> openDetail(ch, tab) },
                    onLock = { ch, on ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.setLock(ctx, ch.id, on); true } catch (e: Exception) { false } }
                            if (!ok) Toast.makeText(ctx, s("Alınmadı — serverə qoşulmaq olmadı", "Failed — couldn't reach the server"), Toast.LENGTH_SHORT).show()
                            else Toast.makeText(ctx, if (on) s("Telefon kilidlənir...", "Locking the phone...") else s("Kiliddən çıxarılır...", "Unlocking..."), Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    },
                    onRing = { ch ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.ring(ctx, ch.id); true } catch (e: Exception) { false } }
                            Toast.makeText(ctx, if (ok) s("Telefon zəng çalacaq 🔊", "The phone will ring 🔊") else s("Alınmadı", "Failed"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRename = { child, newName ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.renameChild(ctx, child.id, newName); true } catch (e: Exception) { false } }
                            if (!ok) Toast.makeText(ctx, s("Ad dəyişmədi — serverə qoşulmaq olmadı", "Name not changed — couldn't reach the server"), Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    },
                    onDelete = { child ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.deleteChild(ctx, child.id); true } catch (e: Exception) { false } }
                            if (ok) { if (current?.id == child.id) current = null }
                            else Toast.makeText(ctx, s("Silinmədi — serverə qoşulmaq olmadı", "Not deleted — couldn't reach the server"), Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    },
                    onUpdate = {
                        val rel = update ?: return@HomeScreen
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(ctx)) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
                            updateStatus = s("Naməlum mənbə icazəsini ver, sonra yenidən yenilə", "Allow unknown sources, then update again")
                            return@HomeScreen
                        }
                        scope.launch {
                            updateStatus = s("Endirilir...", "Downloading...")
                            val f = withContext(Dispatchers.IO) { Updater.downloadApk(ctx, rel.apkUrl) }
                            if (f != null) { updateStatus = s("Quraşdırılır...", "Installing..."); Updater.installApk(ctx, f) } else updateStatus = s("Alınmadı", "Failed")
                        }
                    }
                )
            }
        }
        BottomBar(navSel) { idx ->
            when (idx) {
                0 -> route = "home"
                1 -> openDetail(current ?: children.firstOrNull(), "apps")
                2 -> openDetail(current ?: children.firstOrNull(), "live")
                3 -> route = "settings"
            }
        }
    }
    }
}

@Composable
fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        Triple(s("Ana səhifə", "Home"), Icons.Rounded.Home, 0),
        Triple(s("Tətbiqlər", "Apps"), Icons.Rounded.Apps, 1),
        Triple(s("Canlı", "Live"), Icons.Rounded.Videocam, 2),
        Triple(s("Ayarlar", "Settings"), Icons.Rounded.Settings, 3),
    )
    Row(
        Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF121A28)).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        items.forEach { (label, icon, idx) ->
            val on = selected == idx
            Column(
                Modifier.weight(1f).clickable { onSelect(idx) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, label, tint = if (on) Accent else Mut, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(3.dp))
                Text(label, color = if (on) Accent else Mut, fontSize = 10.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/* ---------------- Home ---------------- */
@Composable
fun HomeScreen(
    children: List<Api.Child>, stats: Map<Int, CStat>, status: String?,
    current: Api.Child?, pairCode: String?, update: Updater.Release?, updateStatus: String?,
    onPair: () -> Unit, onRefresh: () -> Unit, onSelectChild: (Api.Child) -> Unit,
    onOpenTab: (Api.Child, String) -> Unit, onLock: (Api.Child, Boolean) -> Unit, onRing: (Api.Child) -> Unit,
    onRename: (Api.Child, String) -> Unit, onDelete: (Api.Child) -> Unit, onUpdate: () -> Unit
) {
    val sel = current ?: children.firstOrNull()
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        // Header: owl + "Owly" ... bell ... s("+ Cihaz", "+ Device") pill
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.owl), null, modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
            Text("Owly", color = Txt, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(Card2)
                    .clickable { Toast.makeText(ctx, s("Bildirişlər tezliklə", "Notifications coming soon"), Toast.LENGTH_SHORT).show() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Notifications, s("Bildirişlər", "Notifications"), tint = Mut, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Row(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF123A33)).clickable { onPair() }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text(s("Cihaz", "Device"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        update?.let { rel ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251F)), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(s("Yeni versiya var — ${rel.name}", "New version available — ${rel.name}"), color = Accent, fontWeight = FontWeight.Medium)
                    updateStatus?.let { Text(it, color = Amber, fontSize = 12.sp) }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onUpdate, shape = RoundedCornerShape(12.dp)) { Text(s("İndi yenilə", "Update now")) }
                }
            }
        }

        pairCode?.let { code ->
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(s("Owly C-yə bu kodu yaz:", "Enter this code in Owly C:"), color = Mut, fontSize = 13.sp)
                    Text(code, color = Amber, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text(s("Bu kod daimidir — dəyişmir", "This code is permanent — it doesn't change"), color = Mut, fontSize = 12.sp)
                }
            }
        }

        if (children.isEmpty() && status == null)
            InfoCard(s("Hələ cihaz yoxdur. Yuxarıdakı \"Cihaz əlavə et\" düyməsindən pairing kodu yarat və Owly C-yə yaz.", "No device yet. Create a pairing code from the \"Add device\" button above and enter it in Owly C."))
        status?.let { Text(it, color = Mut, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) }

        sel?.let { c ->
            val stat = stats[c.id] ?: CStat()
            ChildSelectorCard(c, children, onRefresh, onSelectChild, { nn -> onRename(c, nn) }, { onDelete(c) })
            DeviceStatusChips(c)
            Spacer(Modifier.height(14.dp))
            ScreenTimeCard(stat, onOpenTab = { tab -> onOpenTab(c, tab) })
            Spacer(Modifier.height(14.dp))
            RemoteControlCard(c, onLock = { on -> onLock(c, on) }, onRing = { onRing(c) })
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Battery + Wi-Fi chips under the child card. Shown once the child has reported
 *  its status at least once (statusTs > 0); otherwise nothing is drawn. */
@Composable
fun DeviceStatusChips(c: Api.Child) {
    if (c.statusTs <= 0L) return
    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        if (c.battery in 0..100) {
            val col = when {
                c.battery <= 15 -> RedC
                c.battery <= 30 -> Amber
                else -> GreenC
            }
            StatChip(
                icon = if (c.charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryFull,
                tint = col,
                text = "${c.battery}%" + if (c.charging) s(" · şarjda", " · charging") else "",
                border = if (c.battery <= 15) RedC.copy(alpha = 0.5f) else Line
            )
            Spacer(Modifier.width(10.dp))
        }
        if (c.wifi.isNotBlank())
            StatChip(Icons.Rounded.Wifi, Accent, c.wifi, Line)
        else
            StatChip(Icons.Rounded.WifiOff, Mut, s("Wi-Fi yox", "No Wi-Fi"), Line)
    }
}

@Composable
private fun StatChip(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, text: String, border: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(CardC)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(text, color = Txt, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun ChildSelectorCard(
    c: Api.Child, children: List<Api.Child>, onRefresh: () -> Unit,
    onSelect: (Api.Child) -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit
) {
    val online = (System.currentTimeMillis() / 1000 - c.lastSeen) < 180
    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF102820)), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(Color.White)
                    .border(2.5.dp, Accent, RoundedCornerShape(15.dp)).padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(painterResource(R.drawable.owl), null, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name, color = Txt, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) GreenC else Mut))
                    Spacer(Modifier.width(6.dp))
                    Text(if (online) s("Onlayn", "Online") else s("Oflayn", "Offline"), color = if (online) GreenC else Mut, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, s("Yenilə", "Update"), tint = Accent) }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, s("Menyu", "Menu"), tint = Mut) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(Color(0xFF17283A))) {
                    if (children.size > 1) {
                        children.filter { it.id != c.id }.forEach { other ->
                            DropdownMenuItem(
                                text = { Text(other.name, color = Txt) },
                                leadingIcon = { Icon(Icons.Rounded.Smartphone, null, tint = Accent) },
                                onClick = { menuOpen = false; onSelect(other) })
                        }
                        HorizontalDivider(color = Line)
                    }
                    DropdownMenuItem(
                        text = { Text(s("Adını dəyiş", "Rename"), color = Txt) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = Accent) },
                        onClick = { menuOpen = false; renameOpen = true })
                    DropdownMenuItem(
                        text = { Text(s("Cihazı sil", "Delete device"), color = RedC) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = RedC) },
                        onClick = { menuOpen = false; deleteOpen = true })
                }
            }
        }
    }

    if (renameOpen) {
        var newName by remember(c.id) { mutableStateOf(c.name) }
        AlertDialog(
            onDismissRequest = { renameOpen = false }, containerColor = Color(0xFF15212E),
            title = { Text(s("Adını dəyiş", "Rename"), color = Txt) },
            text = {
                OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text(s("Cihazın adı", "Device name")) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Txt, unfocusedTextColor = Txt,
                        focusedBorderColor = Accent, unfocusedBorderColor = Mut, focusedLabelColor = Accent, unfocusedLabelColor = Mut))
            },
            confirmButton = { TextButton(onClick = { renameOpen = false; if (newName.isNotBlank()) onRename(newName.trim()) }) { Text(s("Yadda saxla", "Save"), color = Accent, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { renameOpen = false }) { Text(s("Ləğv et", "Cancel"), color = Mut) } }
        )
    }
    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false }, containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Delete, null, tint = RedC) },
            title = { Text(s("Cihazı silmək?", "Delete device?"), color = Txt) },
            text = { Text(s("\"${c.name}\" cihazı və bütün hesabatları silinəcək. Bu əməliyyat geri qaytarıla bilməz.", "The device \"${c.name}\" and all its reports will be deleted. This cannot be undone."), color = Mut) },
            confirmButton = { TextButton(onClick = { deleteOpen = false; onDelete() }) { Text(s("Sil", "Delete"), color = RedC, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text(s("Ləğv et", "Cancel"), color = Mut) } }
        )
    }
}

@Composable
fun ScreenTimeCard(stat: CStat, onOpenTab: (String) -> Unit) {
    val over = stat.totalMs - DAILY_LIMIT_MS
    Box {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(ThemeState.cur.heroA, ThemeState.cur.heroB)))
                .border(1.dp, Accent.copy(alpha = 0.3f), RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Text(s("Bugünkü ekran vaxtı", "Today's screen time"), color = Txt, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BigRing(stat.totalMs.toFloat() / DAILY_LIMIT_MS)
                Spacer(Modifier.width(18.dp))
                Column {
                    Text(fmt(stat.totalMs), color = if (over > 0) Amber else Accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("Limit ${fmt(DAILY_LIMIT_MS)}", color = Mut, fontSize = 13.sp)
                    if (over > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xFF3A2A12)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s("⚠ ${fmt(over)} artıq", "⚠ ${fmt(over)} over"), color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Modifier.weight(1f), Icons.Rounded.LocationOn, s("Məkan", "Location"), 0) { onOpenTab("loc") }
                QuickTile(Modifier.weight(1f), Icons.Rounded.Phone, s("Zənglər", "Calls"), stat.calls) { onOpenTab("calls") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Modifier.weight(1f), Icons.Rounded.ChatBubbleOutline, s("Mesajlar", "Messages"), stat.msgs) { onOpenTab("msg") }
                QuickTile(Modifier.weight(1f), Icons.Rounded.Notifications, s("Bildirişlər", "Notifications"), 0) { onOpenTab("notif") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Modifier.weight(1f), Icons.Rounded.Block, s("Bloklananlar", "Blocked"), stat.blocked) { onOpenTab("apps") }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun RemoteControlCard(c: Api.Child, onLock: (Boolean) -> Unit, onRing: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(s("Uzaqdan idarə", "Remote control"), color = Txt, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c.locked) {
                    Button(onClick = { onLock(false) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Amber)) {
                        Icon(Icons.Rounded.LockOpen, null, tint = Color(0xFF2A1E05), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp)); Text(s("Kiliddən çıxar", "Unlock"), color = Color(0xFF2A1E05), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                } else {
                    OutlinedButton(onClick = { onLock(true) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp)); Text(s("Kilidlə", "Lock"), fontSize = 13.sp)
                    }
                }
                OutlinedButton(onClick = onRing, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.VolumeUp, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp)); Text(s("Telefonu tap", "Find phone"), fontSize = 13.sp)
                }
            }
            if (c.locked) {
                Spacer(Modifier.height(8.dp))
                Text(s("🔒 Telefon kilidlidir", "🔒 Phone is locked"), color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun QuickTile(modifier: Modifier, icon: ImageVector, label: String, badge: Int, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF15222B)).clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        if (badge > 0) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(CircleShape).background(Accent).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text("$badge", color = Color(0xFF06211D), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun BigRing(fraction: Float) {
    val f = fraction.coerceAtLeast(0f)
    Box(Modifier.size(118.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(118.dp)) {
            val sw = 12.dp.toPx()
            drawArc(Color(0xFF17273A), -90f, 360f, false, style = Stroke(sw, cap = StrokeCap.Round))
            // teal portion up to the limit
            drawArc(Brush.linearGradient(listOf(Accent, Accent2)), -90f, 360f * f.coerceAtMost(1f), false, style = Stroke(sw, cap = StrokeCap.Round))
            // amber overflow when over the limit
            if (f > 1f) {
                val extra = (f - 1f).coerceAtMost(1f)
                drawArc(Amber, -90f, 360f * extra, false, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        Icon(Icons.Rounded.AccessTime, null, tint = Txt, modifier = Modifier.size(34.dp))
    }
}

@Composable
fun ReportScreen(child: Api.Child?) {
    val ctx = LocalContext.current
    var days by remember(child?.id) { mutableStateOf<List<Api.DayUsage>>(emptyList()) }
    var iconMap by remember(child?.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember(child?.id) { mutableStateOf(true) }
    var span by remember(child?.id) { mutableIntStateOf(1) } // 0=Gün 1=Həftə 2=Ay — reset per child
    LaunchedEffect(child?.id) {
        if (child == null) { days = emptyList(); loading = false; return@LaunchedEffect }
        days = withContext(Dispatchers.IO) { try { Api.usageDetailed(ctx, child.id) } catch (e: Exception) { emptyList() } }
        iconMap = withContext(Dispatchers.IO) { try { Api.apps(ctx, child.id).associate { it.label to it.icon } } catch (e: Exception) { emptyMap() } }
        loading = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text(s("Hesabat", "Report"), color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        child?.let { Text(it.name, color = Mut, fontSize = 13.sp) }
        Spacer(Modifier.height(16.dp))
        Segment(listOf(s("Gün", "Day"), s("Həftə", "Week"), s("Ay", "Month")), span) { span = it }
        Spacer(Modifier.height(16.dp))
        when {
            child == null -> InfoCard(s("Hələ cihaz yoxdur.", "No device yet."))
            loading -> Text(s("Yüklənir...", "Loading..."), color = Mut, fontSize = 13.sp)
            days.isEmpty() -> InfoCard(s("Hələ hesabat gəlməyib. Cihazda \"Usage access\" verilməlidir.", "No report yet. The device needs \"Usage access\"."))
            else -> {
                val count = when (span) { 0 -> 1; 1 -> 7; else -> 30 }
                val set = days.take(count).reversed()
                val maxMs = (set.maxOfOrNull { it.totalMs } ?: 1L).coerceAtLeast(1L)
                Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().height(170.dp).padding(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(if (count > 10) 3.dp else 8.dp)) {
                        set.forEach { d ->
                            val frac = (d.totalMs.toFloat() / maxMs).coerceIn(0.04f, 1f)
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                                Box(Modifier.fillMaxWidth().fillMaxHeight(frac * 0.82f).clip(RoundedCornerShape(6.dp)).background(Brush.verticalGradient(listOf(Accent, Accent2))))
                                if (count <= 10) {
                                    Spacer(Modifier.height(7.dp))
                                    Text(dayLabel(d.date), color = Mut, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                // Aggregate top apps across the selected span
                val agg = HashMap<String, Long>()
                set.forEach { d -> d.apps.forEach { agg[it.label] = (agg[it.label] ?: 0L) + it.ms } }
                val topApps = agg.entries.sortedByDescending { it.value }.take(6)
                if (topApps.isNotEmpty()) {
                    SectionLabel(s("Ən çox istifadə olunanlar", "Most used"))
                    val maxA = (topApps.maxOfOrNull { it.value } ?: 1L).coerceAtLeast(1L)
                    topApps.forEach { (label, ms) ->
                        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(iconMap[label] ?: "", label)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(label, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(8.dp))
                                    Box(Modifier.fillMaxWidth((ms.toFloat() / maxA).coerceIn(0.06f, 1f)).height(6.dp).clip(RoundedCornerShape(4.dp)).background(Accent))
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(fmt(ms), color = Mut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Segment(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)).background(Color(0xFF15222B)).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(999.dp))
                    .then(if (on) Modifier.background(Accent) else Modifier)
                    .clickable { onSelect(i) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(o, color = if (on) Color(0xFF06211D) else Mut, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
            }
        }
    }
}

/** "2026-12-31" -> short weekday like B.e, Ç.a… (falls back to the day number). */
fun dayLabel(date: String): String {
    return try {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date) ?: return date.substringAfterLast('-')
        val names = arrayOf(s("B", "Sun"), s("B.e", "Mon"), s("Ç.a", "Tue"), s("Ç", "Wed"), s("C.a", "Thu"), s("C", "Fri"), s("Ş", "Sat"))
        val cal = java.util.Calendar.getInstance().apply { time = d }
        names[(cal.get(java.util.Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
    } catch (e: Exception) { date.substringAfterLast('-') }
}

/* ---------------- Child detail ---------------- */
@Composable
fun ChildDetail(c: Api.Child, tab: String, onTab: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var days by remember(c.id) { mutableStateOf<List<Api.DayUsage>>(emptyList()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    LaunchedEffect(c.id) {
        val r = withContext(Dispatchers.IO) { try { Api.usageDetailed(ctx, c.id) } catch (e: Exception) { emptyList() } }
        days = r; loading = false
    }

    val tabs = listOf("loc" to s("Yer", "Location"), "time" to s("Ekran vaxtı", "Screen time"), "apps" to s("Tətbiqlər", "Apps"), "notif" to s("Bildirişlər", "Notifications"), "calls" to s("Zənglər", "Calls"), "msg" to s("Mesajlar", "Messages"), "live" to s("Canlı", "Live"))

    val online = (System.currentTimeMillis() / 1000 - c.lastSeen) < 180
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable { onBack() }.padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹", color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Image(painterResource(R.drawable.owl), null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text("Owly", color = Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        Text(c.name, color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) GreenC else Mut))
            Spacer(Modifier.width(6.dp))
            Text(if (online) s("Onlayn", "Online") else s("Oflayn", "Offline"), color = if (online) GreenC else Mut, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            tabs.forEach { (id, label) ->
                val sel = tab == id
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .then(if (sel) Modifier.background(Brush.linearGradient(listOf(Accent, Accent2))) else Modifier.background(CardC))
                        .clickable { onTab(id) }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(label, color = if (sel) Color(0xFF06211D) else Mut, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            when (tab) {
                "loc" -> LocPane(c)
                "time" -> TimePane(days.firstOrNull(), loading)
                "apps" -> AppsPane(c)
                "notif" -> NotifPane(c)
                "calls" -> CallsPane(c)
                "msg" -> MsgPane(c)
                "live" -> LivePane(c)
                else -> SoonPane()
            }
        }
    }
}

@Composable
fun LocPane(c: Api.Child) {
    val ctx = LocalContext.current
    if (c.lat != null && c.lng != null) {
        Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(20.dp))) {
            // Stylised map backdrop — shown when the live tiles are offline/blank,
            // so the box always reads as a location view instead of an empty square.
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.map_bg),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            MapView(c.lat, c.lng, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("${"%.5f".format(c.lat)}, ${"%.5f".format(c.lng)}", color = Txt, fontWeight = FontWeight.Medium)
                // locTs comes from the child in SECONDS; tfmt expects millis.
                val locLabel = c.locTs?.takeIf { it > 0 }?.let { s("son yenilənmə: ${tfmt(it * 1000)}", "updated: ${tfmt(it * 1000)}") } ?: s("son yenilənmə bir az əvvəl", "updated a moment ago")
                Text(locLabel, color = Mut, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    val uri = Uri.parse("geo:${c.lat},${c.lng}?q=${c.lat},${c.lng}(${c.name})")
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    catch (e: Exception) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=${c.lat},${c.lng}"))) }
                }, shape = RoundedCornerShape(12.dp)) { Text(s("Naviqasiyada aç", "Open in navigation")) }
            }
        }
    } else Text(s("Hələ məkan gəlməyib", "No location yet"), color = Mut, fontSize = 13.sp)
}

@Composable
fun TimePane(today: Api.DayUsage?, loading: Boolean) {
    when {
        loading -> Text(s("Yüklənir...", "Loading..."), color = Mut, fontSize = 13.sp)
        today == null -> Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
            Text(s("Hələ hesabat gəlməyib. Cihazda \"Usage access\" icazəsi verilməlidir.", "No report yet. The device needs \"Usage access\" permission."), color = Mut, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        }
        else -> {
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(s("Bu gün ümumi", "Total today"), color = Mut, fontSize = 13.sp)
                    Text(fmt(today.totalMs), color = Accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(12.dp))
            today.apps.take(14).forEach { a ->
                Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(a.label, color = Txt, fontSize = 14.sp)
                        Text(fmt(a.ms), color = Mut, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun AppsPane(c: Api.Child) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember(c.id) { mutableStateOf<List<Api.AppRec>>(emptyList()) }
    var blocked by remember(c.id) { mutableStateOf<Set<String>>(emptySet()) }
    var limits by remember(c.id) { mutableStateOf<Map<String, Api.AppLimit>>(emptyMap()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    var query by remember(c.id) { mutableStateOf("") }
    LaunchedEffect(c.id) {
        // Apps, blocked and limits load in separate try/catch blocks, so a failure
        // fetching one (e.g. an old backend lacking /blocked) doesn't wipe the others.
        apps = withContext(Dispatchers.IO) { try { Api.apps(ctx, c.id) } catch (e: Exception) { emptyList() } }
        blocked = withContext(Dispatchers.IO) { try { Api.blocked(ctx, c.id) } catch (e: Exception) { emptySet() } }
        loading = false
        limits = withContext(Dispatchers.IO) { try { Api.getLimits(ctx, c.id) } catch (e: Exception) { emptyMap() } }
    }

    fun toggle(app: Api.AppRec, checked: Boolean) {
        val prev = blocked
        val nb = blocked.toMutableSet().apply { if (checked) add(app.pkg) else remove(app.pkg) }
        blocked = nb
        scope.launch {
            val ok = withContext(Dispatchers.IO) { try { Api.setBlocked(ctx, c.id, nb); true } catch (e: Exception) { false } }
            if (!ok) {
                blocked = prev
                Toast.makeText(ctx, s("Yadda saxlanmadı — serverə qoşulmaq olmadı", "Not saved — couldn't reach the server"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Persist a changed AppLimit (daily minutes and/or time window), keeping the
    // other field. A fully-empty limit is removed from the map.
    fun saveLimit(app: Api.AppRec, updated: Api.AppLimit) {
        val prev = limits
        val nm = limits.toMutableMap().apply {
            if (updated.isEmpty) remove(app.pkg) else put(app.pkg, updated)
        }
        limits = nm
        scope.launch {
            val ok = withContext(Dispatchers.IO) { try { Api.setLimits(ctx, c.id, nm); true } catch (e: Exception) { false } }
            if (!ok) { limits = prev; Toast.makeText(ctx, s("Yadda saxlanmadı — server?", "Not saved — server?"), Toast.LENGTH_SHORT).show() }
        }
    }

    fun setLimit(app: Api.AppRec, minutes: Int) {
        val cur = limits[app.pkg] ?: Api.AppLimit()
        saveLimit(app, cur.copy(min = minutes))
    }

    when {
        loading -> Text(s("Yüklənir...", "Loading..."), color = Mut, fontSize = 13.sp)
        apps.isEmpty() -> InfoCard(s("Hələ tətbiq siyahısı gəlməyib. Cihazda icazələr verilməlidir.", "No app list yet. Permissions must be granted on the device."))
        else -> {
            // Search box — filters the whole app list by name as you type.
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(16.dp))
                    .background(Card2).border(1.5.dp, if (query.isNotEmpty()) Accent else Line, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = Mut, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(s("Tətbiq axtar…", "Search apps…"), color = Mut, fontSize = 15.sp)
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Txt, fontSize = 15.sp),
                        cursorBrush = SolidColor(Accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) Icon(Icons.Rounded.Close, null, tint = Mut,
                    modifier = Modifier.size(18.dp).clickable { query = "" })
            }

            val shown = apps.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
            val blockedApps = shown.filter { blocked.contains(it.pkg) }
            // Apps with a time window (but not blocked) get their own group at the
            // top so it's clear at a glance which apps run on a schedule.
            val scheduledApps = shown.filter { !blocked.contains(it.pkg) && limits[it.pkg]?.winOn == true }
            val openApps = shown.filter { !blocked.contains(it.pkg) && limits[it.pkg]?.winOn != true }

            if (blockedApps.isNotEmpty()) {
                Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s("🚫 Bloklanmış", "🚫 Blocked"), color = RedC, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("${blockedApps.size}", color = Mut, fontSize = 12.sp)
                }
                blockedApps.forEach { app -> key(app.pkg) { AppRow(app, true, limits[app.pkg] ?: Api.AppLimit(), { toggle(app, it) }, { setLimit(app, it) }, { saveLimit(app, it) }) } }
                Spacer(Modifier.height(8.dp))
            }

            if (scheduledApps.isNotEmpty()) {
                Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s("🕐 Vaxt cədvəli", "🕐 Time schedule"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("${scheduledApps.size}", color = Mut, fontSize = 12.sp)
                }
                Column(
                    Modifier.fillMaxWidth()
                        .border(1.dp, Accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .background(Accent.copy(alpha = 0.05f), RoundedCornerShape(18.dp))
                        .padding(8.dp)
                ) {
                    scheduledApps.forEach { app -> key(app.pkg) { AppRow(app, false, limits[app.pkg] ?: Api.AppLimit(), { toggle(app, it) }, { setLimit(app, it) }, { saveLimit(app, it) }) } }
                }
                Spacer(Modifier.height(12.dp))
            }

            Row(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s("Açıq", "Open"), color = Mut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("${openApps.size}", color = Mut, fontSize = 12.sp)
            }
            if (openApps.isEmpty()) Text(s("Hamısı bloklanıb və ya cədvəldə.", "All are blocked or scheduled."), color = Mut, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
            openApps.forEach { app -> key(app.pkg) { AppRow(app, false, limits[app.pkg] ?: Api.AppLimit(), { toggle(app, it) }, { setLimit(app, it) }, { saveLimit(app, it) }) } }
        }
    }
}

@Composable
fun AppRow(app: Api.AppRec, isBlocked: Boolean, limit: Api.AppLimit, onToggle: (Boolean) -> Unit, onSetLimit: (Int) -> Unit, onSaveLimit: (Api.AppLimit) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var schedOpen by remember { mutableStateOf(false) }
    val limitMin = limit.min
    val limitLabel = when {
        limitMin <= 0 -> s("Limit yox", "No limit")
        limitMin % 60 == 0 -> "${limitMin / 60} saat"
        limitMin < 60 -> s("$limitMin dəq", "$limitMin min")
        else -> "${limitMin / 60}s ${limitMin % 60}d"
    }
    val winLabel = if (limit.winOn) "${ClockFmt.fmtHm(limit.start)}–${ClockFmt.fmtHm(limit.end)}" else s("Cədvəl", "Schedule")
    Card(
        colors = CardDefaults.cardColors(containerColor = if (isBlocked) Color(0xFF1F1518) else CardC),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app.icon, app.label)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Daily-minute limit chip (dropdown)
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(999.dp))
                                .background(if (limitMin > 0) Color(0xFF123A33) else Card2)
                                .clickable { menuOpen = true }.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Timer, null, tint = if (limitMin > 0) Accent else Mut, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(limitLabel, color = if (limitMin > 0) Accent else Mut, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(Color(0xFF17283A))) {
                            listOf(s("Limitsiz", "Unlimited") to 0, s("30 dəqiqə", "30 minutes") to 30, s("1 saat", "1 hour") to 60, s("2 saat", "2 hours") to 120, s("3 saat", "3 hours") to 180).forEach { (lbl, m) ->
                                DropdownMenuItem(text = { Text(lbl, color = if (m == limitMin) Accent else Txt) }, onClick = { menuOpen = false; onSetLimit(m) })
                            }
                        }
                    }
                    Spacer(Modifier.width(7.dp))
                    // Time-window (days + hours) chip -> opens the schedule dialog
                    Row(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(if (limit.winOn) Color(0xFF123A33) else Card2)
                            .clickable { schedOpen = true }.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Schedule, null, tint = if (limit.winOn) Accent else Mut, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(winLabel, color = if (limit.winOn) Accent else Mut, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = isBlocked,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(checkedTrackColor = RedC, checkedThumbColor = Color.White)
            )
        }
    }
    if (schedOpen) {
        ScheduleDialog(app.label, limit, onDismiss = { schedOpen = false }, onSave = { onSaveLimit(it); schedOpen = false })
    }
}

@Composable
fun ScheduleDialog(appLabel: String, initial: Api.AppLimit, onDismiss: () -> Unit, onSave: (Api.AppLimit) -> Unit) {
    val ctx = LocalContext.current
    var winOn by remember { mutableStateOf(initial.winOn) }
    var days by remember { mutableStateOf(initial.days) }
    var start by remember { mutableStateOf(initial.start) }
    var end by remember { mutableStateOf(initial.end) }
    val dayNames = listOf(s("B.e", "Mon"), s("Ç.a", "Tue"), s("Ç", "Wed"), s("C.a", "Thu"), s("C", "Fri"), s("Ş", "Sat"), s("B", "Sun"))
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF13202E),
        confirmButton = {
            TextButton(onClick = { onSave(initial.copy(winOn = winOn, days = days, start = start, end = end)) }) {
                Text(s("Yadda saxla", "Save"), color = Accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s("Ləğv", "Cancel"), color = Mut) } },
        title = { Text(s("$appLabel — vaxt cədvəli", "$appLabel — time schedule"), color = Txt, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s("Vaxt aralığı", "Time range"), color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(s("Yalnız seçilən gün və saatlarda açıq", "Open only on the selected days and hours"), color = Mut, fontSize = 11.sp)
                    }
                    Switch(checked = winOn, onCheckedChange = { winOn = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
                }
                if (winOn) {
                    Spacer(Modifier.height(14.dp))
                    Text(s("GÜNLƏR", "DAYS"), color = Mut, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        dayNames.forEachIndexed { i, nm ->
                            val on = days.contains(i)
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                    .background(if (on) Accent else Card2)
                                    .clickable { days = if (on) days - i else days + i },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(nm, color = if (on) Color(0xFF04120D) else Txt, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(s("SAAT ARALIĞI", "TIME RANGE"), color = Mut, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TimeField(s("Açılış", "Opens"), start, { start = it }, Modifier.weight(1f), ctx)
                        TimeField(s("Bağlanış", "Closes"), end, { end = it }, Modifier.weight(1f), ctx)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(s("Gün seçilməsə: hər gün. Qalan vaxt tətbiq avtomatik bağlanır.", "If no day is selected: every day. The app closes automatically the rest of the time."), color = Mut, fontSize = 11.sp)
                }
            }
        }
    )
}

@Composable
fun TimeField(cap: String, value: String, onChange: (String) -> Unit, modifier: Modifier, ctx: android.content.Context) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Card2).clickable {
            val p = value.split(":")
            val h = p.getOrNull(0)?.toIntOrNull() ?: 18
            val m = p.getOrNull(1)?.toIntOrNull() ?: 0
            android.app.TimePickerDialog(ctx, { _, hh, mm -> onChange(String.format("%02d:%02d", hh, mm)) }, h, m, !ClockFmt.ampm).show()
        }.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(cap, color = Mut, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(ClockFmt.fmtHm(value), color = Txt, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AppIcon(b64: String, label: String) {
    val img = remember(b64) {
        if (b64.isBlank()) null
        else try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (e: Exception) { null }
    }
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Card2), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, label, Modifier.size(40.dp))
        else Text(label.take(1).uppercase(), color = Accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

@Composable
fun CallsPane(c: Api.Child) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var calls by remember(c.id) { mutableStateOf<List<Api.CallRec>>(emptyList()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    var selMode by remember(c.id) { mutableStateOf(false) }
    var selected by remember(c.id) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(c.id) {
        calls = withContext(Dispatchers.IO) { try { Api.calls(ctx, c.id) } catch (e: Exception) { emptyList() } }
        loading = false
    }
    when {
        loading -> Text(s("Yüklənir...", "Loading..."), color = Mut, fontSize = 13.sp)
        calls.isEmpty() -> InfoCard(s("Hələ zəng siyahısı gəlməyib. Cihazda zəng jurnalı icazəsi verilməlidir.", "No calls yet. The device needs call-log permission."))
        else -> {
            FeedToolbar(calls.size, selMode, selected.size,
                onEnter = { selMode = true }, onCancel = { selMode = false; selected = emptySet() },
                onDeleteSel = {
                    val keys = selected.toList(); calls = calls.filter { it.key !in selected }
                    selected = emptySet(); selMode = false
                    scope.launch { withContext(Dispatchers.IO) { try { Api.feedDelete(ctx, c.id, "calls", keys) } catch (e: Exception) {} } }
                },
                onClearAll = {
                    calls = emptyList(); selected = emptySet(); selMode = false
                    scope.launch { withContext(Dispatchers.IO) { try { Api.feedClear(ctx, c.id, "calls") } catch (e: Exception) {} } }
                })
            calls.forEach { call ->
                val (icon, color, label) = when (call.type) {
                    "in" -> Triple(Icons.Rounded.CallReceived, GreenC, s("Gələn", "Incoming"))
                    "out" -> Triple(Icons.Rounded.CallMade, Accent2, s("Gedən", "Outgoing"))
                    "missed" -> Triple(Icons.Rounded.CallMissed, RedC, s("Buraxılmış", "Missed"))
                    else -> Triple(Icons.Rounded.Phone, Mut, s("Zəng", "Call"))
                }
                val isSel = selected.contains(call.key)
                Card(colors = CardDefaults.cardColors(containerColor = if (isSel) Color(0xFF123A33) else CardC), shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(bottom = 10.dp).fillMaxWidth()
                        .clickable(enabled = selMode && call.key.isNotEmpty()) {
                            selected = if (isSel) selected - call.key else selected + call.key
                        }) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selMode) { SelDot(isSel); Spacer(Modifier.width(12.dp)) }
                        Icon(icon, label, tint = color, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (call.name.isNotBlank()) call.name else call.number, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("$label · ${call.duration}s", color = Mut, fontSize = 12.sp)
                        }
                        Text(tfmt(call.ts), color = Mut, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun NotifPane(c: Api.Child) {
    val ctx = LocalContext.current
    var items by remember(c.id) { mutableStateOf<List<Api.NotifRec>>(emptyList()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var selMode by remember(c.id) { mutableStateOf(false) }
    var selected by remember(c.id) { mutableStateOf<Set<String>>(emptySet()) }
    // Notifications stream in over time, so refresh while the pane is open —
    // but pause refreshing during selection so the list doesn't shift under the user.
    LaunchedEffect(c.id, selMode) {
        while (!selMode) {
            val r = withContext(Dispatchers.IO) { try { Api.notifications(ctx, c.id) } catch (e: Exception) { null } }
            if (r != null) items = r
            loading = false
            kotlinx.coroutines.delay(15000)
        }
    }
    when {
        loading -> Text(s("Yüklənir...", "Loading..."), color = Mut, fontSize = 13.sp)
        items.isEmpty() -> InfoCard(s("Hələ bildiriş gəlməyib. Cihazda \"Bildiriş icazəsi\" verilməlidir (İcazələr və qoruma).", "No notifications yet. The device needs \"Notification access\" (Permissions & protection)."))
        else -> {
            FeedToolbar(items.size, selMode, selected.size,
                onEnter = { selMode = true }, onCancel = { selMode = false; selected = emptySet() },
                onDeleteSel = {
                    val keys = selected.toList(); items = items.filter { it.key !in selected }
                    selected = emptySet(); selMode = false
                    scope.launch { withContext(Dispatchers.IO) { try { Api.feedDelete(ctx, c.id, "notifications", keys) } catch (e: Exception) {} } }
                },
                onClearAll = {
                    items = emptyList(); selected = emptySet(); selMode = false
                    scope.launch { withContext(Dispatchers.IO) { try { Api.feedClear(ctx, c.id, "notifications") } catch (e: Exception) {} } }
                })
            items.forEach { nrec ->
                val isSel = selected.contains(nrec.key)
                Card(colors = CardDefaults.cardColors(containerColor = if (isSel) Color(0xFF123A33) else CardC), shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(bottom = 10.dp).fillMaxWidth()
                        .clickable(enabled = selMode && nrec.key.isNotEmpty()) {
                            selected = if (isSel) selected - nrec.key else selected + nrec.key
                        }) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
                        if (selMode) { SelDot(isSel); Spacer(Modifier.width(12.dp)) }
                        Icon(Icons.Rounded.ChatBubbleOutline, null, tint = Accent2, modifier = Modifier.size(22.dp).padding(top = 2.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(nrec.app, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.weight(1f))
                                Text(tfmt(nrec.ts), color = Mut, fontSize = 11.sp)
                            }
                            if (nrec.title.isNotBlank())
                                Text(nrec.title, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            if (nrec.text.isNotBlank())
                                Text(nrec.text, color = Mut, fontSize = 13.sp, maxLines = 4)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MsgPane(c: Api.Child) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msgs by remember(c.id) { mutableStateOf<List<Api.MsgRec>>(emptyList()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    var selMode by remember(c.id) { mutableStateOf(false) }
    var selected by remember(c.id) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(c.id) {
        msgs = withContext(Dispatchers.IO) { try { Api.messages(ctx, c.id) } catch (e: Exception) { emptyList() } }
        loading = false
    }
    when {
        loading -> Text(s("Yüklənir...", "Loading..."), color = Mut, fontSize = 13.sp)
        msgs.isEmpty() -> InfoCard(s("Hələ mesaj siyahısı gəlməyib. Cihazda SMS icazəsi verilməlidir.", "No messages yet. The device needs SMS permission."))
        else -> {
            FeedToolbar(msgs.size, selMode, selected.size,
                onEnter = { selMode = true }, onCancel = { selMode = false; selected = emptySet() },
                onDeleteSel = {
                    val keys = selected.toList(); msgs = msgs.filter { it.key !in selected }
                    selected = emptySet(); selMode = false
                    scope.launch { withContext(Dispatchers.IO) { try { Api.feedDelete(ctx, c.id, "messages", keys) } catch (e: Exception) {} } }
                },
                onClearAll = {
                    msgs = emptyList(); selected = emptySet(); selMode = false
                    scope.launch { withContext(Dispatchers.IO) { try { Api.feedClear(ctx, c.id, "messages") } catch (e: Exception) {} } }
                })
            msgs.forEach { m ->
                val isSel = selected.contains(m.key)
                Card(colors = CardDefaults.cardColors(containerColor = if (isSel) Color(0xFF123A33) else CardC), shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(bottom = 10.dp).fillMaxWidth()
                        .clickable(enabled = selMode && m.key.isNotEmpty()) {
                            selected = if (isSel) selected - m.key else selected + m.key
                        }) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selMode) { SelDot(isSel); Spacer(Modifier.width(12.dp)) }
                        Icon(Icons.Rounded.ChatBubbleOutline, null, tint = Accent2, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.number.ifBlank { "?" }, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(m.snippet, color = Mut, fontSize = 12.sp, maxLines = 1)
                        }
                        Text(tfmt(m.ts), color = Mut, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/** Header for a deletable feed: enters/exits selection mode and deletes selected
 *  items or clears the whole feed. Deletion is server-side (parent view) only. */
@Composable
fun FeedToolbar(total: Int, selMode: Boolean, selCount: Int,
                onEnter: () -> Unit, onCancel: () -> Unit, onDeleteSel: () -> Unit, onClearAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!selMode) {
            Text("$total", color = Mut, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Row(Modifier.clip(RoundedCornerShape(999.dp)).background(Card2).clickable { onEnter() }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Delete, null, tint = Accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(s("Seç / Sil", "Select / Delete"), color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Icon(Icons.Rounded.Close, s("ləğv", "cancel"), tint = Mut, modifier = Modifier.size(22.dp).clickable { onCancel() })
            Spacer(Modifier.width(10.dp))
            Text(s("$selCount seçildi", "$selCount selected"), color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(s("Hamısını sil", "Delete all"), color = RedC, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0x22FF5A5A)).clickable { onClearAll() }.padding(horizontal = 11.dp, vertical = 7.dp))
            Spacer(Modifier.width(8.dp))
            val en = selCount > 0
            Row(Modifier.clip(RoundedCornerShape(999.dp)).background(if (en) RedC else Card2)
                .then(if (en) Modifier.clickable { onDeleteSel() } else Modifier).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Delete, null, tint = if (en) Color.White else Mut, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(s("Sil ($selCount)", "Delete ($selCount)"), color = if (en) Color.White else Mut, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SelDot(on: Boolean) {
    Box(
        Modifier.size(22.dp).clip(CircleShape)
            .then(if (on) Modifier.background(Accent) else Modifier.border(2.dp, Mut, CircleShape)),
        contentAlignment = Alignment.Center
    ) {
        if (on) Icon(Icons.Rounded.Check, null, tint = Color(0xFF04120D), modifier = Modifier.size(14.dp))
    }
}

@Composable
fun InfoCard(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
        Text(text, color = Mut, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
    }
}

@Composable
fun LivePane(c: Api.Child) {
    val ctx = LocalContext.current
    var frame by remember(c.id) { mutableStateOf<ImageBitmap?>(null) }
    var ts by remember(c.id) { mutableStateOf(0L) }

    // Request live screen on, then poll the latest frame.
    LaunchedEffect(c.id) {
        withContext(Dispatchers.IO) { try { Api.screenRequest(ctx, c.id, true) } catch (e: Exception) {} }
        while (true) {
            val s = withContext(Dispatchers.IO) { try { Api.screen(ctx, c.id) } catch (e: Exception) { null } }
            if (s != null && s.img.isNotEmpty()) {
                val bmp = withContext(Dispatchers.Default) {
                    try {
                        val bytes = Base64.decode(s.img, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (e: Exception) { null }
                }
                if (bmp != null) { frame = bmp.asImageBitmap(); ts = s.ts }
            }
            delay(1500)
        }
    }
    // Turn the request off when leaving the pane.
    DisposableEffect(c.id) {
        onDispose { Thread { try { Api.screenRequest(ctx, c.id, false) } catch (e: Exception) {} }.start() }
    }

    Column {
        Card(colors = CardDefaults.cardColors(containerColor = Color.Black), shape = RoundedCornerShape(20.dp)) {
            Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
                val f = frame
                if (f != null) {
                    Image(f, s("Canlı ekran", "Live screen"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Accent)
                        Spacer(Modifier.height(12.dp))
                        Text(s("Ekran gözlənilir...", "Waiting for screen..."), color = Mut, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (ts > 0) s("son kadr: ${tfmt(ts * 1000)} · canlı", "last frame: ${tfmt(ts * 1000)} · live") else s("Cihazda Accessibility açıq olmalıdır. Başlaması 15 saniyəyədək çəkə bilər.", "Accessibility must be on on the device. It can take up to 15 seconds to start."),
            color = Mut, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
fun SoonPane() {
    Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Bolt, null, tint = Accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(8.dp))
            Text(s("Bu funksiya növbəti mərhələdə", "This feature is coming in a later stage"), color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(s("zəng/mesaj siyahısı, tətbiq bloklama və canlı ekran tezliklə", "call/message list, app blocking and live screen coming soon"), color = Mut, fontSize = 12.sp)
        }
    }
}

/* ---------------- Settings ---------------- */
@Composable
fun SettingsScreen(onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var updStatus by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf<String?>(null) }
    var pinDialog by remember { mutableStateOf(false) }
    var langDialog by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    var clockDialog by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { pin = withContext(Dispatchers.IO) { try { Api.getPin(ctx) } catch (e: Exception) { null } } }

    fun checkUpdate() {
        updStatus = s("Yoxlanılır...", "Checking...")
        scope.launch {
            val rel = withContext(Dispatchers.IO) { Updater.fetchLatest() }
            if (rel != null && Updater.isNewer(rel)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(ctx)) {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
                    updStatus = s("Naməlum mənbə icazəsini ver, sonra yenidən yoxla", "Allow unknown sources, then check again")
                    return@launch
                }
                updStatus = s("Yeni versiya (${rel.name}) endirilir...", "Downloading new version (${rel.name})...")
                val f = withContext(Dispatchers.IO) { Updater.downloadApk(ctx, rel.apkUrl) }
                if (f != null) { updStatus = s("Quraşdırılır...", "Installing..."); Updater.installApk(ctx, f) } else updStatus = s("Endirmə alınmadı", "Download failed")
            } else updStatus = s("Ən son versiyadasınız ✓", "You're on the latest version ✓")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text(s("Ayarlar", "Settings"), color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)) {
            Image(painterResource(R.drawable.owl), null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(9.dp))
            Text("Owly P", color = Txt, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text("v${BuildConfig.VERSION_NAME}", color = Mut, fontSize = 12.sp)
        }

        SectionLabel(s("Dil", "Language"))
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            SettingsRow(Icons.Rounded.Language, "Dil / Language", if (Lang.en) "English" else "Azərbaycan") { langDialog = true }
            SettingsRow(Icons.Rounded.AccessTime, s("Saat formatı", "Clock format"),
                if (ClockFmt.ampm) s("AM / PM (Amerikan)", "AM / PM (12-hour)") else s("24 saat", "24-hour")) { clockDialog = true }
        }

        SectionLabel(s("Görünüş", "Appearance"))
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            SettingsRow(Icons.Rounded.Palette, s("Tema rəngi", "Theme colour"),
                if (Lang.en) ThemeState.cur.en else ThemeState.cur.az) { themeDialog = true }
        }

        SectionLabel(s("Təhlükəsizlik", "Security"))
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            SettingsRow(
                Icons.Rounded.Security, s("Silmə PIN-i", "Delete PIN"),
                if (pin.isNullOrEmpty()) s("təyin edilməyib — cihaz tətbiqi silə bilər", "not set — the device could delete the app") else s("silmə və ayarlar PIN-lə qorunur", "delete & settings are PIN-protected"),
                badge = if (pin.isNullOrEmpty()) null else s("Aktiv", "Active"),
                subColor = if (pin.isNullOrEmpty()) RedC else Mut
            ) { pinDialog = true }
        }

        SectionLabel(s("Tətbiq", "App"))
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            SettingsRow(Icons.Rounded.Refresh, s("Yeniləmələri yoxla", "Check for updates"), updStatus ?: "Owly P v${BuildConfig.VERSION_NAME}") { checkUpdate() }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            Text(s("Çıxış", "Log out"), color = RedC, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (langDialog) {
        AlertDialog(
            onDismissRequest = { langDialog = false },
            containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Language, null, tint = Accent) },
            title = { Text(s("Dil seçin", "Choose language"), color = Txt, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    listOf("az" to "🇦🇿  Azərbaycan", "en" to "🇬🇧  English").forEach { (code, label) ->
                        val on = Lang.code == code
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (on) Color(0xFF123A33) else Color.Transparent)
                                .clickable { Lang.set(ctx, code); langDialog = false }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            if (on) Icon(Icons.Rounded.Check, null, tint = Accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { langDialog = false }) { Text(s("Bağla", "Close"), color = Mut) } }
        )
    }

    if (themeDialog) {
        AlertDialog(
            onDismissRequest = { themeDialog = false },
            containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Palette, null, tint = Accent) },
            title = { Text(s("Tema rəngi", "Theme colour"), color = Txt, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    ThemeState.themes.forEach { t ->
                        val on = ThemeState.cur.key == t.key
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (on) Color(0xFF123A33) else Color.Transparent)
                                .clickable { ThemeState.set(ctx, t.key) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(t.accent))
                            Spacer(Modifier.width(13.dp))
                            Text(if (Lang.en) t.en else t.az, color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            if (on) Icon(Icons.Rounded.Check, null, tint = t.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { themeDialog = false }) { Text(s("Bağla", "Close"), color = Mut) } }
        )
    }

    if (clockDialog) {
        AlertDialog(
            onDismissRequest = { clockDialog = false },
            containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.AccessTime, null, tint = Accent) },
            title = { Text(s("Saat formatı", "Clock format"), color = Txt, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    // value = isAmPm; example shows the same window in each style.
                    listOf(
                        false to (s("24 saat", "24-hour") to "19:00 – 20:00"),
                        true to (s("AM / PM (Amerikan)", "AM / PM (12-hour)") to "7:00 PM – 8:00 PM"),
                    ).forEach { (isAmPm, labels) ->
                        val on = ClockFmt.ampm == isAmPm
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (on) Color(0xFF123A33) else Color.Transparent)
                                .clickable { ClockFmt.set(ctx, isAmPm) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(labels.first, color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(labels.second, color = Mut, fontSize = 12.sp)
                            }
                            if (on) Icon(Icons.Rounded.Check, null, tint = Accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { clockDialog = false }) { Text(s("Bağla", "Close"), color = Mut) } }
        )
    }

    if (pinDialog) {
        var input by remember { mutableStateOf(pin ?: "") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Security, null, tint = Accent) },
            title = { Text(s("Silmə / ayarlar PIN-i", "Delete / settings PIN"), color = Txt) },
            text = {
                Column {
                    Text(s("Cihazda Owly C-ni silmək, dayandırmaq və ya icazələri dəyişmək üçün bu PIN tələb olunacaq. Cihaz PIN-i bilmədən heç nə edə bilməz. Boş saxlasan qoruma sönür.", "This PIN will be required to delete, stop, or change permissions of Owly C on the device. Without the PIN the device can do nothing. Leave it empty to turn protection off."),
                        color = Mut, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(32) },
                        singleLine = true,
                        label = { Text(s("PIN / parol (ən azı 4 simvol)", "PIN / password (at least 4 characters)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Txt, unfocusedTextColor = Txt,
                            focusedBorderColor = Accent, unfocusedBorderColor = Mut,
                            focusedLabelColor = Accent, unfocusedLabelColor = Mut)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val p = input.trim()
                    if (p.isNotEmpty() && p.length < 4) {
                        Toast.makeText(ctx, s("PIN ən azı 4 simvol olmalıdır", "PIN must be at least 4 characters"), Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    pinDialog = false
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { try { Api.setPin(ctx, p); true } catch (e: Exception) { false } }
                        if (ok) { pin = p; Toast.makeText(ctx, if (p.isEmpty()) s("Qoruma söndürüldü", "Protection turned off") else s("PIN yadda saxlanıldı", "PIN saved"), Toast.LENGTH_SHORT).show() }
                        else Toast.makeText(ctx, s("Yadda saxlanmadı — server?", "Not saved — server?"), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (input.trim().isEmpty()) s("Qorumanı söndür", "Turn off protection") else s("Yadda saxla", "Save"), color = Accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text(s("Ləğv et", "Cancel"), color = Mut) } }
        )
    }
}

@Composable
fun SectionLabel(t: String) {
    Text(t.uppercase(), color = Mut, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp))
}

@Composable
fun SettingsRow(icon: ImageVector, title: String, sub: String, badge: String? = null, subColor: Color = Mut, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Card2), contentAlignment = Alignment.Center) {
            Icon(icon, title, tint = Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (sub.isNotEmpty()) Text(sub, color = subColor, fontSize = 11.sp)
        }
        if (badge != null) {
            Box(Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xFF123A33)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(badge, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Mut, modifier = Modifier.size(20.dp))
    }
}

fun fmt(ms: Long): String {
    val m = ms / 60000; val h = m / 60; val mm = m % 60
    return when { m < 1 -> s("0 dəq", "0 min"); h > 0 -> s("$h saat $mm dəq", "$h h $mm min"); else -> s("$mm dəq", "$mm min") }
}

fun tfmt(ts: Long): String =
    if (ts <= 0) "" else SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(ts))
