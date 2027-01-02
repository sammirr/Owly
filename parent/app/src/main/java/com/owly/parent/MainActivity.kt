package com.owly.parent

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Home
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
val Accent = Color(0xFF2DD4BF)
val Accent2 = Color(0xFF22D3EE)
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
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardC)) {
                OwlBackground { Root() }
            }
        }
    }
}

/** App-wide background: dark teal-green with the owl centered behind the content. */
@Composable
fun OwlBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF14201C), Color(0xFF0A1210))))
    ) {
        Image(
            painterResource(R.drawable.owl), null,
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.95f).alpha(0.22f),
            contentScale = ContentScale.FillWidth
        )
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x66070C0A), Color(0xAA070C0A), Color(0xE0060A08))))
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
        if (user.isBlank() || pass.isBlank()) { error = "İstifadəçi adı və şifrə lazımdır"; return }
        busy = true; error = null
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                try { if (register) Api.register(ctx, user.trim(), pass) else Api.login(ctx, user.trim(), pass); null }
                catch (e: Api.ApiException) { e.msgText }
                catch (e: Exception) { "Serverə qoşulmaq alınmadı" }
            }
            busy = false
            if (err == null) onDone() else error = err
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(50.dp))
        Text("Owly P", color = Accent, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Text("Owly girişi", color = Mut, fontSize = 15.sp)
        Spacer(Modifier.height(30.dp))
        OutlinedTextField(user, { user = it }, label = { Text("İstifadəçi adı") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pass, { pass = it }, label = { Text("Şifrə") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        error?.let { Spacer(Modifier.height(10.dp)); Text(it, color = RedC, fontSize = 13.sp) }
        Spacer(Modifier.height(22.dp))
        Button(onClick = { go(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text(if (busy) "..." else "Giriş", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { go(true) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text("Yeni hesab yarat") }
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
        if (children.isEmpty()) status = "Yüklənir..."   // only on first load, not auto-refresh
        val res = withContext(Dispatchers.IO) { try { Result.success(Api.children(ctx)) } catch (e: Exception) { Result.failure(e) } }
        res.onSuccess { list ->
            children = list; status = null
            // Keep the selected child but refresh its object (locked / online state).
            current = list.find { it.id == current?.id } ?: list.firstOrNull()
        }.onFailure { e ->
            // On an expired/invalid token, clear it and drop back to the sign-in screen
            // instead of stranding the user on an empty home with a generic error.
            if (e is Api.ApiException && e.code == 401) onLogout()
            else status = "Qoşulmaq alınmadı — server işləyir?"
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
        route == "report" -> 2
        route == "detail" && detailTab == "loc" -> 1
        route == "detail" -> -1   // apps/calls/msg/live: highlight nothing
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
                            r.onSuccess { pairCode = it }.onFailure { status = "Kod alınmadı" }
                        }
                    },
                    current = current,
                    onRefresh = { refresh++ },
                    onSelectChild = { current = it },
                    onOpenTab = { ch, tab -> openDetail(ch, tab) },
                    onLock = { ch, on ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.setLock(ctx, ch.id, on); true } catch (e: Exception) { false } }
                            if (!ok) Toast.makeText(ctx, "Alınmadı — serverə qoşulmaq olmadı", Toast.LENGTH_SHORT).show()
                            else Toast.makeText(ctx, if (on) "Telefon kilidlənir..." else "Kiliddən çıxarılır...", Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    },
                    onRing = { ch ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.ring(ctx, ch.id); true } catch (e: Exception) { false } }
                            Toast.makeText(ctx, if (ok) "Telefon zəng çalacaq 🔊" else "Alınmadı", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRename = { child, newName ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.renameChild(ctx, child.id, newName); true } catch (e: Exception) { false } }
                            if (!ok) Toast.makeText(ctx, "Ad dəyişmədi — serverə qoşulmaq olmadı", Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    },
                    onDelete = { child ->
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { try { Api.deleteChild(ctx, child.id); true } catch (e: Exception) { false } }
                            if (ok) { if (current?.id == child.id) current = null }
                            else Toast.makeText(ctx, "Silinmədi — serverə qoşulmaq olmadı", Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    },
                    onUpdate = {
                        val rel = update ?: return@HomeScreen
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(ctx)) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
                            updateStatus = "Naməlum mənbə icazəsini ver, sonra yenidən yenilə"
                            return@HomeScreen
                        }
                        scope.launch {
                            updateStatus = "Endirilir..."
                            val f = withContext(Dispatchers.IO) { Updater.downloadApk(ctx, rel.apkUrl) }
                            if (f != null) { updateStatus = "Quraşdırılır..."; Updater.installApk(ctx, f) } else updateStatus = "Alınmadı"
                        }
                    }
                )
            }
        }
        BottomBar(navSel) { idx ->
            when (idx) {
                0 -> route = "home"
                1 -> openDetail(current ?: children.firstOrNull(), "loc")
                2 -> route = "report"
                3 -> route = "settings"
            }
        }
    }
    }
}

@Composable
fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        Triple("Owly", Icons.Rounded.Home, 0),
        Triple("Xəritə", Icons.Rounded.LocationOn, 1),
        Triple("Hesabat", Icons.Rounded.BarChart, 2),
        Triple("Ayarlar", Icons.Rounded.Settings, 3),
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
        // Header: owl + "Owly" ... bell ... "+ Cihaz" pill
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.owl), null, modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
            Text("Owly", color = Txt, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(Card2)
                    .clickable { Toast.makeText(ctx, "Bildirişlər tezliklə", Toast.LENGTH_SHORT).show() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Notifications, "Bildirişlər", tint = Mut, modifier = Modifier.size(19.dp))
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
                Text("Cihaz", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        update?.let { rel ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251F)), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Yeni versiya var — ${rel.name}", color = Accent, fontWeight = FontWeight.Medium)
                    updateStatus?.let { Text(it, color = Amber, fontSize = 12.sp) }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onUpdate, shape = RoundedCornerShape(12.dp)) { Text("İndi yenilə") }
                }
            }
        }

        pairCode?.let { code ->
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Owly C-yə bu kodu yaz:", color = Mut, fontSize = 13.sp)
                    Text(code, color = Amber, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("Bu kod daimidir — dəyişmir", color = Mut, fontSize = 12.sp)
                }
            }
        }

        if (children.isEmpty() && status == null)
            InfoCard("Hələ cihaz yoxdur. Yuxarıdakı \"Cihaz əlavə et\" düyməsindən pairing kodu yarat və Owly C-yə yaz.")
        status?.let { Text(it, color = Mut, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) }

        sel?.let { c ->
            val stat = stats[c.id] ?: CStat()
            ChildSelectorCard(c, children, onRefresh, onSelectChild, { nn -> onRename(c, nn) }, { onDelete(c) })
            Spacer(Modifier.height(14.dp))
            ScreenTimeCard(stat, onOpenTab = { tab -> onOpenTab(c, tab) })
            Spacer(Modifier.height(14.dp))
            RemoteControlCard(c, onLock = { on -> onLock(c, on) }, onRing = { onRing(c) })
        }
        Spacer(Modifier.height(8.dp))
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
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(Brush.linearGradient(listOf(Color(0xFF1C3A44), Accent))), contentAlignment = Alignment.Center) {
                Text(c.name.take(1).uppercase(), color = Color(0xFF06211D), fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name, color = Txt, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) GreenC else Mut))
                    Spacer(Modifier.width(6.dp))
                    Text(if (online) "Onlayn" else "Oflayn", color = if (online) GreenC else Mut, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "Yenilə", tint = Accent) }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "Menyu", tint = Mut) }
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
                        text = { Text("Adını dəyiş", color = Txt) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = Accent) },
                        onClick = { menuOpen = false; renameOpen = true })
                    DropdownMenuItem(
                        text = { Text("Cihazı sil", color = RedC) },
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
            title = { Text("Adını dəyiş", color = Txt) },
            text = {
                OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text("Cihazın adı") },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Txt, unfocusedTextColor = Txt,
                        focusedBorderColor = Accent, unfocusedBorderColor = Mut, focusedLabelColor = Accent, unfocusedLabelColor = Mut))
            },
            confirmButton = { TextButton(onClick = { renameOpen = false; if (newName.isNotBlank()) onRename(newName.trim()) }) { Text("Yadda saxla", color = Accent, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { renameOpen = false }) { Text("Ləğv et", color = Mut) } }
        )
    }
    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false }, containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Delete, null, tint = RedC) },
            title = { Text("Cihazı silmək?", color = Txt) },
            text = { Text("\"${c.name}\" cihazı və bütün hesabatları silinəcək. Bu əməliyyat geri qaytarıla bilməz.", color = Mut) },
            confirmButton = { TextButton(onClick = { deleteOpen = false; onDelete() }) { Text("Sil", color = RedC, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text("Ləğv et", color = Mut) } }
        )
    }
}

@Composable
fun ScreenTimeCard(stat: CStat, onOpenTab: (String) -> Unit) {
    val over = stat.totalMs - DAILY_LIMIT_MS
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1A22)), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("Bugünkü ekran vaxtı", color = Txt, fontSize = 16.sp, fontWeight = FontWeight.Bold)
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
                            Text("⚠ ${fmt(over)} artıq", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Modifier.weight(1f), Icons.Rounded.LocationOn, "Məkan", 0) { onOpenTab("loc") }
                QuickTile(Modifier.weight(1f), Icons.Rounded.Phone, "Zənglər", stat.calls) { onOpenTab("calls") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Modifier.weight(1f), Icons.Rounded.ChatBubbleOutline, "Mesajlar", stat.msgs) { onOpenTab("msg") }
                QuickTile(Modifier.weight(1f), Icons.Rounded.Notifications, "Bildirişlər", 0) { onOpenTab("notif") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Modifier.weight(1f), Icons.Rounded.Block, "Bloklananlar", stat.blocked) { onOpenTab("apps") }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun RemoteControlCard(c: Api.Child, onLock: (Boolean) -> Unit, onRing: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Uzaqdan idarə", color = Txt, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c.locked) {
                    Button(onClick = { onLock(false) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Amber)) {
                        Icon(Icons.Rounded.LockOpen, null, tint = Color(0xFF2A1E05), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp)); Text("Kiliddən çıxar", color = Color(0xFF2A1E05), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                } else {
                    OutlinedButton(onClick = { onLock(true) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp)); Text("Kilidlə", fontSize = 13.sp)
                    }
                }
                OutlinedButton(onClick = onRing, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.VolumeUp, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp)); Text("Telefonu tap", fontSize = 13.sp)
                }
            }
            if (c.locked) {
                Spacer(Modifier.height(8.dp))
                Text("🔒 Telefon kilidlidir", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
        Text("Hesabat", color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        child?.let { Text(it.name, color = Mut, fontSize = 13.sp) }
        Spacer(Modifier.height(16.dp))
        Segment(listOf("Gün", "Həftə", "Ay"), span) { span = it }
        Spacer(Modifier.height(16.dp))
        when {
            child == null -> InfoCard("Hələ cihaz yoxdur.")
            loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
            days.isEmpty() -> InfoCard("Hələ hesabat gəlməyib. Cihazda \"Usage access\" verilməlidir.")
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
                    SectionLabel("Ən çox istifadə olunanlar")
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
        val names = arrayOf("B", "B.e", "Ç.a", "Ç", "C.a", "C", "Ş")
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

    val tabs = listOf("loc" to "Yer", "time" to "Ekran vaxtı", "apps" to "Tətbiqlər", "notif" to "Bildirişlər", "calls" to "Zənglər", "msg" to "Mesajlar", "live" to "Canlı")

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
            Text(if (online) "Onlayn" else "Oflayn", color = if (online) GreenC else Mut, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                val locLabel = c.locTs?.takeIf { it > 0 }?.let { "son yenilənmə: ${tfmt(it * 1000)}" } ?: "son yenilənmə bir az əvvəl"
                Text(locLabel, color = Mut, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    val uri = Uri.parse("geo:${c.lat},${c.lng}?q=${c.lat},${c.lng}(${c.name})")
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    catch (e: Exception) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=${c.lat},${c.lng}"))) }
                }, shape = RoundedCornerShape(12.dp)) { Text("Naviqasiyada aç") }
            }
        }
    } else Text("Hələ məkan gəlməyib", color = Mut, fontSize = 13.sp)
}

@Composable
fun TimePane(today: Api.DayUsage?, loading: Boolean) {
    when {
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        today == null -> Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
            Text("Hələ hesabat gəlməyib. Cihazda \"Usage access\" icazəsi verilməlidir.", color = Mut, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        }
        else -> {
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Bu gün ümumi", color = Mut, fontSize = 13.sp)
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
                Toast.makeText(ctx, "Yadda saxlanmadı — serverə qoşulmaq olmadı", Toast.LENGTH_SHORT).show()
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
            if (!ok) { limits = prev; Toast.makeText(ctx, "Yadda saxlanmadı — server?", Toast.LENGTH_SHORT).show() }
        }
    }

    fun setLimit(app: Api.AppRec, minutes: Int) {
        val cur = limits[app.pkg] ?: Api.AppLimit()
        saveLimit(app, cur.copy(min = minutes))
    }

    when {
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        apps.isEmpty() -> InfoCard("Hələ tətbiq siyahısı gəlməyib. Cihazda icazələr verilməlidir.")
        else -> {
            val blockedApps = apps.filter { blocked.contains(it.pkg) }
            // Apps with a time window (but not blocked) get their own group at the
            // top so it's clear at a glance which apps run on a schedule.
            val scheduledApps = apps.filter { !blocked.contains(it.pkg) && limits[it.pkg]?.winOn == true }
            val openApps = apps.filter { !blocked.contains(it.pkg) && limits[it.pkg]?.winOn != true }

            if (blockedApps.isNotEmpty()) {
                Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🚫 Bloklanmış", color = RedC, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("${blockedApps.size}", color = Mut, fontSize = 12.sp)
                }
                blockedApps.forEach { app -> key(app.pkg) { AppRow(app, true, limits[app.pkg] ?: Api.AppLimit(), { toggle(app, it) }, { setLimit(app, it) }, { saveLimit(app, it) }) } }
                Spacer(Modifier.height(8.dp))
            }

            if (scheduledApps.isNotEmpty()) {
                Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🕐 Vaxt cədvəli", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                Text("Açıq", color = Mut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("${openApps.size}", color = Mut, fontSize = 12.sp)
            }
            if (openApps.isEmpty()) Text("Hamısı bloklanıb və ya cədvəldə.", color = Mut, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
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
        limitMin <= 0 -> "Limit yox"
        limitMin % 60 == 0 -> "${limitMin / 60} saat"
        limitMin < 60 -> "$limitMin dəq"
        else -> "${limitMin / 60}s ${limitMin % 60}d"
    }
    val winLabel = if (limit.winOn) "${limit.start}–${limit.end}" else "Cədvəl"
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
                            listOf("Limitsiz" to 0, "30 dəqiqə" to 30, "1 saat" to 60, "2 saat" to 120, "3 saat" to 180).forEach { (lbl, m) ->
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
    val dayNames = listOf("B.e", "Ç.a", "Ç", "C.a", "C", "Ş", "B")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF13202E),
        confirmButton = {
            TextButton(onClick = { onSave(initial.copy(winOn = winOn, days = days, start = start, end = end)) }) {
                Text("Yadda saxla", color = Accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv", color = Mut) } },
        title = { Text("$appLabel — vaxt cədvəli", color = Txt, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Vaxt aralığı", color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Yalnız seçilən gün və saatlarda açıq", color = Mut, fontSize = 11.sp)
                    }
                    Switch(checked = winOn, onCheckedChange = { winOn = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
                }
                if (winOn) {
                    Spacer(Modifier.height(14.dp))
                    Text("GÜNLƏR", color = Mut, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                    Text("SAAT ARALIĞI", color = Mut, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TimeField("Açılış", start, { start = it }, Modifier.weight(1f), ctx)
                        TimeField("Bağlanış", end, { end = it }, Modifier.weight(1f), ctx)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Gün seçilməsə: hər gün. Qalan vaxt tətbiq avtomatik bağlanır.", color = Mut, fontSize = 11.sp)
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
            android.app.TimePickerDialog(ctx, { _, hh, mm -> onChange(String.format("%02d:%02d", hh, mm)) }, h, m, true).show()
        }.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(cap, color = Mut, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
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
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        calls.isEmpty() -> InfoCard("Hələ zəng siyahısı gəlməyib. Cihazda zəng jurnalı icazəsi verilməlidir.")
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
                    "in" -> Triple(Icons.Rounded.CallReceived, GreenC, "Gələn")
                    "out" -> Triple(Icons.Rounded.CallMade, Accent2, "Gedən")
                    "missed" -> Triple(Icons.Rounded.CallMissed, RedC, "Buraxılmış")
                    else -> Triple(Icons.Rounded.Phone, Mut, "Zəng")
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
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        items.isEmpty() -> InfoCard("Hələ bildiriş gəlməyib. Cihazda \"Bildiriş icazəsi\" verilməlidir (İcazələr və qoruma).")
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
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        msgs.isEmpty() -> InfoCard("Hələ mesaj siyahısı gəlməyib. Cihazda SMS icazəsi verilməlidir.")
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
                Text("Seç / Sil", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Icon(Icons.Rounded.Close, "ləğv", tint = Mut, modifier = Modifier.size(22.dp).clickable { onCancel() })
            Spacer(Modifier.width(10.dp))
            Text("$selCount seçildi", color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("Hamısını sil", color = RedC, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0x22FF5A5A)).clickable { onClearAll() }.padding(horizontal = 11.dp, vertical = 7.dp))
            Spacer(Modifier.width(8.dp))
            val en = selCount > 0
            Row(Modifier.clip(RoundedCornerShape(999.dp)).background(if (en) RedC else Card2)
                .then(if (en) Modifier.clickable { onDeleteSel() } else Modifier).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Delete, null, tint = if (en) Color.White else Mut, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Sil ($selCount)", color = if (en) Color.White else Mut, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                    Image(f, "Canlı ekran", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Accent)
                        Spacer(Modifier.height(12.dp))
                        Text("Ekran gözlənilir...", color = Mut, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (ts > 0) "son kadr: ${tfmt(ts * 1000)} · canlı" else "Cihazda Accessibility açıq olmalıdır. Başlaması 15 saniyəyədək çəkə bilər.",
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
            Text("Bu funksiya növbəti mərhələdə", color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text("zəng/mesaj siyahısı, tətbiq bloklama və canlı ekran tezliklə", color = Mut, fontSize = 12.sp)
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
    LaunchedEffect(Unit) { pin = withContext(Dispatchers.IO) { try { Api.getPin(ctx) } catch (e: Exception) { null } } }

    fun checkUpdate() {
        updStatus = "Yoxlanılır..."
        scope.launch {
            val rel = withContext(Dispatchers.IO) { Updater.fetchLatest() }
            if (rel != null && Updater.isNewer(rel)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(ctx)) {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
                    updStatus = "Naməlum mənbə icazəsini ver, sonra yenidən yoxla"
                    return@launch
                }
                updStatus = "Yeni versiya (${rel.name}) endirilir..."
                val f = withContext(Dispatchers.IO) { Updater.downloadApk(ctx, rel.apkUrl) }
                if (f != null) { updStatus = "Quraşdırılır..."; Updater.installApk(ctx, f) } else updStatus = "Endirmə alınmadı"
            } else updStatus = "Ən son versiyadasınız ✓"
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("Ayarlar", color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)) {
            Image(painterResource(R.drawable.owl), null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(9.dp))
            Text("Owly P", color = Txt, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text("v${BuildConfig.VERSION_NAME}", color = Mut, fontSize = 12.sp)
        }

        SectionLabel("Təhlükəsizlik")
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            SettingsRow(
                Icons.Rounded.Security, "Silmə PIN-i",
                if (pin.isNullOrEmpty()) "təyin edilməyib — cihaz tətbiqi silə bilər" else "silmə və ayarlar PIN-lə qorunur",
                badge = if (pin.isNullOrEmpty()) null else "Aktiv",
                subColor = if (pin.isNullOrEmpty()) RedC else Mut
            ) { pinDialog = true }
        }

        SectionLabel("Tətbiq")
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            SettingsRow(Icons.Rounded.Refresh, "Yeniləmələri yoxla", updStatus ?: "Owly P v${BuildConfig.VERSION_NAME}") { checkUpdate() }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            Text("Çıxış", color = RedC, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (pinDialog) {
        var input by remember { mutableStateOf(pin ?: "") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Security, null, tint = Accent) },
            title = { Text("Silmə / ayarlar PIN-i", color = Txt) },
            text = {
                Column {
                    Text("Cihazda Owly C-ni silmək, dayandırmaq və ya icazələri dəyişmək üçün bu PIN tələb olunacaq. Cihaz PIN-i bilmədən heç nə edə bilməz. Boş saxlasan qoruma sönür.",
                        color = Mut, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(32) },
                        singleLine = true,
                        label = { Text("PIN / parol (ən azı 4 simvol)") },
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
                        Toast.makeText(ctx, "PIN ən azı 4 simvol olmalıdır", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    pinDialog = false
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { try { Api.setPin(ctx, p); true } catch (e: Exception) { false } }
                        if (ok) { pin = p; Toast.makeText(ctx, if (p.isEmpty()) "Qoruma söndürüldü" else "PIN yadda saxlanıldı", Toast.LENGTH_SHORT).show() }
                        else Toast.makeText(ctx, "Yadda saxlanmadı — server?", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (input.trim().isEmpty()) "Qorumanı söndür" else "Yadda saxla", color = Accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("Ləğv et", color = Mut) } }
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
    return when { m < 1 -> "0 dəq"; h > 0 -> "$h saat $mm dəq"; else -> "$mm dəq" }
}

fun tfmt(ts: Long): String =
    if (ts <= 0) "" else SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(ts))
