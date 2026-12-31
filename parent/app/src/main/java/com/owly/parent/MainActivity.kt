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
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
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
            .background(Brush.verticalGradient(listOf(Color(0xFF223330), Color(0xFF101A17))))
    ) {
        Image(
            painterResource(R.drawable.owl), null,
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.98f).alpha(0.40f),
            contentScale = ContentScale.FillWidth
        )
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x55101614), Color(0x99101614), Color(0xCC0D1211))))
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
        Text("Valideyn girişi", color = Mut, fontSize = 15.sp)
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
    var stats by remember { mutableStateOf<Map<Int, CStat>>(emptyMap()) }
    var pairCode by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    var route by remember { mutableStateOf("home") }   // home | detail | settings
    var current by remember { mutableStateOf<Api.Child?>(null) }
    var detailTab by remember { mutableStateOf("loc") }

    LaunchedEffect(refresh) {
        status = "Yüklənir..."
        val res = withContext(Dispatchers.IO) { try { Result.success(Api.children(ctx)) } catch (e: Exception) { Result.failure(e) } }
        res.onSuccess { list ->
            children = list; status = null
            if (current == null) current = list.firstOrNull()
            val map = HashMap<Int, CStat>()
            for (c in list) {
                val s = withContext(Dispatchers.IO) {
                    val tot = try { Api.usageDetailed(ctx, c.id).firstOrNull()?.totalMs ?: 0L } catch (e: Exception) { 0L }
                    val ca = try { Api.calls(ctx, c.id).size } catch (e: Exception) { 0 }
                    val ms = try { Api.messages(ctx, c.id).size } catch (e: Exception) { 0 }
                    val bl = try { Api.blocked(ctx, c.id).size } catch (e: Exception) { 0 }
                    CStat(tot, ca, ms, bl, c.lat != null)
                }
                map[c.id] = s
            }
            stats = map
        }.onFailure { status = "Qoşulmaq alınmadı — server işləyir?" }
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
                    onRefresh = { refresh++ },
                    onOpenChild = { openDetail(it, "loc") },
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
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))); return@HomeScreen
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
        Triple("Ana", Icons.Rounded.Home, 0),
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
    pairCode: String?, update: Updater.Release?, updateStatus: String?,
    onPair: () -> Unit, onRefresh: () -> Unit, onOpenChild: (Api.Child) -> Unit,
    onRename: (Api.Child, String) -> Unit, onDelete: (Api.Child) -> Unit, onUpdate: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Salam", color = Mut, fontSize = 13.sp)
                Text("Owly P", color = Txt, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "Yenilə", tint = Mut) }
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

        Button(onClick = onPair, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            Text("Uşaq əlavə et (pairing kodu)", fontWeight = FontWeight.Bold)
        }
        pairCode?.let { code ->
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Owly C-yə bu kodu yaz:", color = Mut, fontSize = 13.sp)
                    Text(code, color = Amber, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("Bu kod daimidir — dəyişmir", color = Mut, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        if (children.isEmpty() && status == null)
            Text("Hələ uşaq yoxdur. Yuxarıdan pairing kodu yarat.", color = Mut, fontSize = 13.sp)
        status?.let { Text(it, color = Mut, fontSize = 13.sp) }

        children.forEach { c ->
            key(c.id) {
                HeroCard(c, stats[c.id] ?: CStat(), onClick = { onOpenChild(c) },
                    onRename = { nn -> onRename(c, nn) }, onDelete = { onDelete(c) })
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun HeroCard(c: Api.Child, stat: CStat, onClick: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit) {
    val online = (System.currentTimeMillis() / 1000 - c.lastSeen) < 180
    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF123041)),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(17.dp)).background(Brush.linearGradient(listOf(Color(0xFF1C3A44), Accent))), contentAlignment = Alignment.Center) {
                    Text(c.name.take(1).uppercase(), color = Color(0xFF06211D), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, color = Txt, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(if (online) "onlayn" else "oflayn", color = if (online) GreenC else Mut, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, "Menyu", tint = Mut)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false },
                        modifier = Modifier.background(Color(0xFF17283A))) {
                        DropdownMenuItem(
                            text = { Text("Adını dəyiş", color = Txt) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = Accent) },
                            onClick = { menuOpen = false; renameOpen = true })
                        DropdownMenuItem(
                            text = { Text("Uşağı sil", color = RedC) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = RedC) },
                            onClick = { menuOpen = false; deleteOpen = true })
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RingProgress(stat.totalMs.toFloat() / DAILY_LIMIT_MS)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(fmt(stat.totalMs), color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("bu gün · limit 3s 30d", color = Mut, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Chip(Modifier.weight(1f), Icons.Rounded.LocationOn, if (stat.hasLoc) "Var" else "—", "yer")
                Chip(Modifier.weight(1f), Icons.Rounded.Phone, if (stat.calls > 0) "${stat.calls}" else "—", "zəng")
                Chip(Modifier.weight(1f), Icons.Rounded.ChatBubbleOutline, if (stat.msgs > 0) "${stat.msgs}" else "—", "mesaj")
                Chip(Modifier.weight(1f), Icons.Rounded.Block, if (stat.blocked > 0) "${stat.blocked}" else "—", "bloklu")
            }
        }
    }

    if (renameOpen) {
        var newName by remember { mutableStateOf(c.name) }
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            containerColor = Color(0xFF15212E),
            title = { Text("Adını dəyiş", color = Txt) },
            text = {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it },
                    singleLine = true, label = { Text("Uşağın adı") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Txt, unfocusedTextColor = Txt,
                        focusedBorderColor = Accent, unfocusedBorderColor = Mut,
                        focusedLabelColor = Accent, unfocusedLabelColor = Mut)
                )
            },
            confirmButton = {
                TextButton(onClick = { renameOpen = false; if (newName.isNotBlank()) onRename(newName.trim()) }) {
                    Text("Yadda saxla", color = Accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { renameOpen = false }) { Text("Ləğv et", color = Mut) } }
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            containerColor = Color(0xFF15212E),
            icon = { Icon(Icons.Rounded.Delete, null, tint = RedC) },
            title = { Text("Uşağı silmək?", color = Txt) },
            text = { Text("\"${c.name}\" cihazı və bütün hesabatları silinəcək. Bu əməliyyat geri qaytarıla bilməz.", color = Mut) },
            confirmButton = {
                TextButton(onClick = { deleteOpen = false; onDelete() }) {
                    Text("Sil", color = RedC, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text("Ləğv et", color = Mut) } }
        )
    }
}

@Composable
fun Chip(modifier: Modifier, icon: ImageVector, value: String, label: String) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(CardC).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(5.dp))
        Text(value, color = Txt, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Mut, fontSize = 10.sp)
    }
}

@Composable
fun ReportScreen(child: Api.Child?) {
    val ctx = LocalContext.current
    var days by remember(child?.id) { mutableStateOf<List<Api.DayUsage>>(emptyList()) }
    var loading by remember(child?.id) { mutableStateOf(true) }
    LaunchedEffect(child?.id) {
        days = if (child == null) emptyList()
        else withContext(Dispatchers.IO) { try { Api.usageDetailed(ctx, child.id) } catch (e: Exception) { emptyList() } }
        loading = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("Hesabat", color = Txt, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        child?.let { Text(it.name, color = Mut, fontSize = 13.sp) }
        Spacer(Modifier.height(16.dp))
        when {
            child == null -> Text("Hələ uşaq yoxdur.", color = Mut, fontSize = 13.sp)
            loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
            days.isEmpty() -> InfoCard("Hələ hesabat gəlməyib. Uşaq telefonunda \"Usage access\" verilməlidir.")
            else -> {
                val week = days.take(7).reversed()
                val maxMs = (week.maxOfOrNull { it.totalMs } ?: 1L).coerceAtLeast(1L)
                Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().height(170.dp).padding(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        week.forEach { d ->
                            val frac = (d.totalMs.toFloat() / maxMs).coerceIn(0.04f, 1f)
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                                Box(Modifier.fillMaxWidth().fillMaxHeight(frac * 0.82f).clip(RoundedCornerShape(7.dp)).background(Brush.verticalGradient(listOf(Accent, Accent2))))
                                Spacer(Modifier.height(7.dp))
                                Text(d.date.substringAfterLast('-'), color = Mut, fontSize = 11.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                val apps = days.firstOrNull()?.apps.orEmpty().take(6)
                if (apps.isNotEmpty()) {
                    SectionLabel("Ən çox işlədilən")
                    val maxA = (apps.maxOfOrNull { it.ms } ?: 1L).coerceAtLeast(1L)
                    apps.forEach { a ->
                        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(a.label, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(8.dp))
                                    Box(Modifier.fillMaxWidth((a.ms.toFloat() / maxA).coerceIn(0.06f, 1f)).height(6.dp).clip(RoundedCornerShape(4.dp)).background(Accent))
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(fmt(a.ms), color = Mut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RingProgress(fraction: Float) {
    val f = fraction.coerceIn(0f, 1f)
    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(76.dp)) {
            val sw = 9.dp.toPx()
            drawArc(Color(0xFF17273A), -90f, 360f, false, style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(Brush.linearGradient(listOf(Accent, Accent2)), -90f, 360f * f, false, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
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

    val tabs = listOf("loc" to "Yer", "time" to "Ekran vaxtı", "apps" to "Tətbiqlər", "calls" to "Zənglər", "msg" to "Mesajlar", "live" to "Canlı")

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("‹ Uşaqlar", color = Accent) }
        Text(c.name, color = Txt, fontSize = 22.sp, fontWeight = FontWeight.Bold)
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
            Text("Hələ hesabat gəlməyib. Uşaq telefonunda \"Usage access\" icazəsi verilməlidir.", color = Mut, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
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
    var loading by remember(c.id) { mutableStateOf(true) }
    LaunchedEffect(c.id) {
        val r = withContext(Dispatchers.IO) {
            try { Pair(Api.apps(ctx, c.id), Api.blocked(ctx, c.id)) } catch (e: Exception) { Pair(emptyList<Api.AppRec>(), emptySet<String>()) }
        }
        apps = r.first; blocked = r.second; loading = false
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

    when {
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        apps.isEmpty() -> InfoCard("Hələ tətbiq siyahısı gəlməyib. Uşaq telefonunda icazələr verilməlidir.")
        else -> {
            val blockedApps = apps.filter { blocked.contains(it.pkg) }
            val openApps = apps.filter { !blocked.contains(it.pkg) }

            if (blockedApps.isNotEmpty()) {
                Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🚫 Bloklanmış", color = RedC, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("${blockedApps.size}", color = Mut, fontSize = 12.sp)
                }
                blockedApps.forEach { app -> AppRow(app, true) { toggle(app, it) } }
                Spacer(Modifier.height(8.dp))
            }

            Row(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Açıq", color = Mut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("${openApps.size}", color = Mut, fontSize = 12.sp)
            }
            if (openApps.isEmpty()) Text("Hamısı bloklanıb.", color = Mut, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
            openApps.forEach { app -> AppRow(app, false) { toggle(app, it) } }
        }
    }
}

@Composable
fun AppRow(app: Api.AppRec, isBlocked: Boolean, onToggle: (Boolean) -> Unit) {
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
                Text(if (isBlocked) "bloklanıb" else "açıq", color = if (isBlocked) RedC else Mut, fontSize = 12.sp)
            }
            Switch(
                checked = isBlocked,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(checkedTrackColor = RedC, checkedThumbColor = Color.White)
            )
        }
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
    var calls by remember(c.id) { mutableStateOf<List<Api.CallRec>>(emptyList()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    LaunchedEffect(c.id) {
        calls = withContext(Dispatchers.IO) { try { Api.calls(ctx, c.id) } catch (e: Exception) { emptyList() } }
        loading = false
    }
    when {
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        calls.isEmpty() -> InfoCard("Hələ zəng siyahısı gəlməyib. Uşaq telefonunda zəng jurnalı icazəsi verilməlidir.")
        else -> calls.forEach { call ->
            val (icon, color, label) = when (call.type) {
                "in" -> Triple(Icons.Rounded.CallReceived, GreenC, "Gələn")
                "out" -> Triple(Icons.Rounded.CallMade, Accent2, "Gedən")
                "missed" -> Triple(Icons.Rounded.CallMissed, RedC, "Buraxılmış")
                else -> Triple(Icons.Rounded.Phone, Mut, "Zəng")
            }
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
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

@Composable
fun MsgPane(c: Api.Child) {
    val ctx = LocalContext.current
    var msgs by remember(c.id) { mutableStateOf<List<Api.MsgRec>>(emptyList()) }
    var loading by remember(c.id) { mutableStateOf(true) }
    LaunchedEffect(c.id) {
        msgs = withContext(Dispatchers.IO) { try { Api.messages(ctx, c.id) } catch (e: Exception) { emptyList() } }
        loading = false
    }
    when {
        loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
        msgs.isEmpty() -> InfoCard("Hələ mesaj siyahısı gəlməyib. Uşaq telefonunda SMS icazəsi verilməlidir.")
        else -> msgs.forEach { m ->
            Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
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
            if (ts > 0) "son kadr: ${tfmt(ts * 1000)} · canlı" else "Uşaqda Accessibility açıq olmalıdır. Başlaması 15 saniyəyədək çəkə bilər.",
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
        Text("Ayarlar", color = Txt, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        SectionLabel("Yeniləmə")
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth().clickable { checkUpdate() }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Card2), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Refresh, "Yenilə", tint = Accent, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("Yeniləmələri yoxla", color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(updStatus ?: "Owly P v${BuildConfig.VERSION_NAME}", color = Mut, fontSize = 11.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = Mut, modifier = Modifier.size(20.dp))
            }
        }
        SectionLabel("Qoruma")
        Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth().clickable { pinDialog = true }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Card2), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Security, "PIN", tint = Accent, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("Silmə PIN-i", color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (pin.isNullOrEmpty()) "təyin edilməyib — uşaq tətbiqi silə bilər" else "aktiv ✓ — silmə və ayarlar PIN-lə qorunur",
                        color = if (pin.isNullOrEmpty()) RedC else GreenC, fontSize = 11.sp
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = Mut, modifier = Modifier.size(20.dp))
            }
        }

        SectionLabel("Uşaq")
        SettingsGroup(
            listOf(
                Triple(Icons.Rounded.Person, "Uşaqları idarə et", "əlavə et, ad, ayır"),
                Triple(Icons.Rounded.Security, "Təhlükəsiz zonalar", "ev · məktəb"),
                Triple(Icons.Rounded.Schedule, "Vaxt cədvəli", "məktəb, yuxu rejimi"),
            )
        )
        SectionLabel("Tətbiq")
        SettingsGroup(
            listOf(
                Triple(Icons.Rounded.Notifications, "Bildirişlər", ""),
                Triple(Icons.Rounded.Language, "Server ünvanı", "owly.nxy.io"),
                Triple(Icons.Rounded.Palette, "Dil və tema", "Azərbaycan · tünd"),
                Triple(Icons.Rounded.Info, "Haqqında", "Owly P v${BuildConfig.VERSION_NAME}"),
            )
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            Text("Çıxış", color = RedC, fontWeight = FontWeight.Bold)
        }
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
                    Text("Uşağın telefonunda Owly C-ni silmək, dayandırmaq və ya icazələri dəyişmək üçün bu PIN tələb olunacaq. Uşaq PIN-i bilmədən heç nə edə bilməz. Boş saxlasan qoruma sönür.",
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
fun SettingsGroup(items: List<Triple<ImageVector, String, String>>) {
    Card(colors = CardDefaults.cardColors(containerColor = CardC), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(bottom = 14.dp)) {
        Column {
            items.forEachIndexed { i, (icon, title, sub) ->
                Row(Modifier.fillMaxWidth().clickable { }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Card2), contentAlignment = Alignment.Center) {
                        Icon(icon, title, tint = Accent, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Txt, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (sub.isNotEmpty()) Text(sub, color = Mut, fontSize = 11.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = Mut, modifier = Modifier.size(20.dp))
                }
                if (i < items.size - 1) HorizontalDivider(color = Line)
            }
        }
    }
}

fun fmt(ms: Long): String {
    val m = ms / 60000; val h = m / 60; val mm = m % 60
    return when { m < 1 -> "0 dəq"; h > 0 -> "$h saat $mm dəq"; else -> "$mm dəq" }
}

fun tfmt(ts: Long): String =
    if (ts <= 0) "" else SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(ts))
