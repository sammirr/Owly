package com.owly.kids

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val OwlyTeal = Color(0xFF14B8A6)
val OwlyAmber = Color(0xFFF59E0B)
val OwlyBg = Color(0xFF0B0F12)
val OwlySurface = Color(0xFF12181C)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = OwlyTeal,
                    background = OwlyBg,
                    surface = OwlySurface
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = OwlyBg) {
                    HomeScreen()
                }
            }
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

    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        hasAccess = UsageRepository.hasUsageAccess(context)
        usage = if (hasAccess) UsageRepository.todayUsage(context) else emptyList()
    }

    // Açılanda yeniləməni yoxla
    LaunchedEffect(Unit) {
        val latest = withContext(Dispatchers.IO) { Updater.fetchLatest() }
        if (latest != null && Updater.isNewer(latest)) update = latest
    }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        Text("Owly", color = OwlyTeal, fontSize = 30.sp, fontWeight = FontWeight.Medium)
        Text(
            "Ekran vaxtı və tətbiq hesabatı  ·  v${BuildConfig.VERSION_NAME}",
            color = Color(0xFF8CA0A0),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(16.dp))

        update?.let { rel ->
            UpdateCard(
                release = rel,
                status = updateStatus,
                onUpdate = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Updater.canInstall(context)) {
                        // Əvvəl "naməlum mənbə" icazəsi lazımdır
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + context.packageName)
                            )
                        )
                        return@UpdateCard
                    }
                    val url = rel.apkUrl
                    if (url == null) {
                        updateStatus = "Yeniləmə faylı tapılmadı"
                        return@UpdateCard
                    }
                    scope.launch {
                        updateStatus = "Endirilir..."
                        val file = withContext(Dispatchers.IO) { Updater.downloadApk(context, url) }
                        if (file != null) {
                            updateStatus = "Quraşdırılır..."
                            Updater.installApk(context, file)
                        } else {
                            updateStatus = "Endirmə alınmadı, yenidən cəhd et"
                        }
                    }
                }
            )
            Spacer(Modifier.height(16.dp))
        }

        if (!hasAccess) {
            PermissionCard(
                onOpenSettings = {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                },
                onRefresh = { refresh++ }
            )
        } else {
            TotalCard(UsageRepository.totalScreenMillis(usage))
            Spacer(Modifier.height(14.dp))
            Button(onClick = { refresh++ }) { Text("Yenilə") }
            Spacer(Modifier.height(14.dp))
            if (usage.isEmpty()) {
                Text("Bu gün üçün istifadə məlumatı yoxdur.", color = Color(0xFF8CA0A0))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(usage) { app -> UsageRow(app) }
                }
            }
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
            if (status != null) {
                Spacer(Modifier.height(8.dp))
                Text(status, color = OwlyAmber, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun PermissionCard(onOpenSettings: () -> Unit, onRefresh: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Column(Modifier.padding(18.dp)) {
            Text("İcazə lazımdır", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Tətbiq istifadə hesabatını göstərə bilmək üçün \"Usage access\" (İstifadəyə giriş) " +
                    "icazəsini ver. Açılan siyahıdan Owly-ni seç və icazəni aktiv et.",
                color = Color(0xFFB8C4C4),
                fontSize = 14.sp
            )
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
            Text("Bu gün ümumi ekran vaxtı", color = Color(0xFF8CA0A0), fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Text(formatDuration(totalMillis), color = OwlyTeal, fontSize = 26.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun UsageRow(app: AppUsage) {
    Card(colors = CardDefaults.cardColors(containerColor = OwlySurface)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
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
