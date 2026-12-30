package com.owly.parent

import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Teal = Color(0xFF14B8A6)
val Amber = Color(0xFFF59E0B)
val Bg = Color(0xFF0B0F12)
val Surf = Color(0xFF12181C)
val Mut = Color(0xFF8CA0A0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Teal, background = Bg, surface = Surf)) {
                Surface(Modifier.fillMaxSize(), color = Bg) { Root() }
            }
        }
    }
}

@Composable
fun Root() {
    val ctx = LocalContext.current
    var loggedIn by remember { mutableStateOf(Api.token(ctx) != null) }
    if (loggedIn) Dashboard(onLogout = { Api.setToken(ctx, null); loggedIn = false })
    else AuthScreen(onDone = { loggedIn = true })
}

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

    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(40.dp))
        Text("Owly P", color = Teal, fontSize = 34.sp, fontWeight = FontWeight.Medium)
        Text("Valideyn girişi", color = Mut, fontSize = 15.sp)
        Spacer(Modifier.height(30.dp))
        OutlinedTextField(user, { user = it }, label = { Text("İstifadəçi adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pass, { pass = it }, label = { Text("Şifrə") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(), modifier = Modifier.fillMaxWidth())
        error?.let { Spacer(Modifier.height(10.dp)); Text(it, color = Color(0xFFEF4444), fontSize = 13.sp) }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { go(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "..." else "Giriş") }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { go(true) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Yeni hesab yarat") }
    }
}

@Composable
fun Dashboard(onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var children by remember { mutableStateOf<List<Api.Child>>(emptyList()) }
    var pairCode by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Api.Child?>(null) }
    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        status = "Yüklənir..."
        val res = withContext(Dispatchers.IO) { try { Result.success(Api.children(ctx)) } catch (e: Exception) { Result.failure(e) } }
        res.onSuccess { children = it; status = null }.onFailure { status = "Qoşulmaq alınmadı — server işləyir?" }
    }
    LaunchedEffect(Unit) {
        val l = withContext(Dispatchers.IO) { Updater.fetchLatest() }
        if (l != null && Updater.isNewer(l)) update = l
    }

    val sel = selected
    if (sel != null) {
        ChildDetail(sel, onBack = { selected = null })
        return
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Owly P", color = Teal, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            TextButton(onClick = onLogout) { Text("Çıxış", color = Mut) }
        }
        Spacer(Modifier.height(12.dp))

        update?.let { rel ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251F))) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Yeni versiya var", color = Teal, fontWeight = FontWeight.Medium)
                    updateStatus?.let { Text(it, color = Amber, fontSize = 12.sp) }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(ctx)) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))); return@Button
                        }
                        scope.launch {
                            updateStatus = "Endirilir..."
                            val f = withContext(Dispatchers.IO) { Updater.downloadApk(ctx, rel.apkUrl) }
                            if (f != null) { updateStatus = "Quraşdırılır..."; Updater.installApk(ctx, f) } else updateStatus = "Alınmadı"
                        }
                    }) { Text("İndi yenilə") }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Button(onClick = {
            scope.launch {
                val r = withContext(Dispatchers.IO) { try { Result.success(Api.newPairCode(ctx)) } catch (e: Exception) { Result.failure(e) } }
                r.onSuccess { pairCode = it }.onFailure { pairCode = null; status = "Kod alınmadı" }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Uşaq əlavə et (pairing kodu)") }

        pairCode?.let { code ->
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Surf)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Uşağın telefonunda Owly C-yə bu kodu yaz:", color = Mut, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(code, color = Amber, fontSize = 40.sp, fontWeight = FontWeight.Medium)
                    Text("10 dəqiqə etibarlıdır", color = Mut, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Uşaqlar", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            TextButton(onClick = { refresh++ }) { Text("Yenilə", color = Teal) }
        }
        status?.let { Text(it, color = Mut, fontSize = 13.sp) }
        if (children.isEmpty() && status == null)
            Text("Hələ uşaq əlavə olunmayıb. Yuxarıdan pairing kodu yarat.", color = Mut, fontSize = 13.sp)

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
            items(children) { c -> ChildCard(c) { selected = c } }
        }
    }
}

@Composable
fun ChildCard(c: Api.Child, onClick: () -> Unit) {
    val online = (System.currentTimeMillis() / 1000 - c.lastSeen) < 180
    Card(colors = CardDefaults.cardColors(containerColor = Surf), modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(c.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(if (online) "● onlayn" else "○ oflayn", color = if (online) Color(0xFF22C55E) else Mut, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (c.lat != null && c.lng != null)
                Text("Son yer: ${"%.5f".format(c.lat)}, ${"%.5f".format(c.lng)}  ›", color = Mut, fontSize = 13.sp)
            else Text("Məkan hələ gəlməyib  ›", color = Mut, fontSize = 13.sp)
        }
    }
}

@Composable
fun ChildDetail(c: Api.Child, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var days by remember { mutableStateOf<List<Api.DayUsage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(c.id) {
        val r = withContext(Dispatchers.IO) { try { Api.usageDetailed(ctx, c.id) } catch (e: Exception) { emptyList() } }
        days = r; loading = false
    }

    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("‹ Geri", color = Teal) }
        Text(c.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(14.dp))

        // Məkan
        Card(colors = CardDefaults.cardColors(containerColor = Surf)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Məkan", color = Teal, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                if (c.lat != null && c.lng != null) {
                    Text("${"%.5f".format(c.lat)}, ${"%.5f".format(c.lng)}", color = Color.White, fontSize = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = {
                        val uri = Uri.parse("geo:${c.lat},${c.lng}?q=${c.lat},${c.lng}(${c.name})")
                        val i = Intent(Intent.ACTION_VIEW, uri)
                        try { ctx.startActivity(i) } catch (e: Exception) {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=${c.lat},${c.lng}")))
                        }
                    }) { Text("Xəritədə aç") }
                } else Text("Hələ məkan gəlməyib", color = Mut, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(14.dp))

        // Ekran vaxtı
        Card(colors = CardDefaults.cardColors(containerColor = Surf)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Ekran vaxtı (bu gün)", color = Teal, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                val today = days.firstOrNull()
                when {
                    loading -> Text("Yüklənir...", color = Mut, fontSize = 13.sp)
                    today == null -> Text("Hələ hesabat gəlməyib. Uşaq telefonunda \"Usage access\" icazəsi verilməlidir.", color = Mut, fontSize = 13.sp)
                    else -> {
                        Text(fmt(today.totalMs), color = Teal, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(10.dp))
                        today.apps.take(12).forEach { a ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(a.label, color = Color.White, fontSize = 14.sp)
                                Text(fmt(a.ms), color = Mut, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun fmt(ms: Long): String {
    val m = ms / 60000; val h = m / 60; val mm = m % 60
    return when { m < 1 -> "1 dəqiqədən az"; h > 0 -> "$h saat $mm dəq"; else -> "$mm dəq" }
}
