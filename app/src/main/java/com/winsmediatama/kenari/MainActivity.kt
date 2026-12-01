package com.winsmediatama.kenari

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.FullScreenContentCallback
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.winsmediatama.kenari.data.BirdEntity
import com.winsmediatama.kenari.data.KenariViewModel
import com.winsmediatama.kenari.data.BreedingAlarmEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

private val Forest = Color(0xFF173D32)
private val Gold = Color(0xFFE2C36B)
private val Ivory = Color(0xFFF5F4ED)
private val Ink = Color(0xFF1D2A24)

class MainActivity : ComponentActivity() {
    private var interstitial: InterstitialAd? = null
    private val adPrefs by lazy { getSharedPreferences("ad_frequency", MODE_PRIVATE) }
    private val appOpenCooldownMs = 6L * 60L * 60L * 1000L
    private val interstitialCooldownMs = 10L * 60L * 1000L
    private val interstitialEveryActions = 3

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}
        loadInterstitial()
        loadAppOpenWithCooldown()
        setContent { KenariApp(onShowInterstitial = { onUserActionForInterstitial() }) }
    }

    private fun loadInterstitial() {
        InterstitialAd.load(this, "ca-app-pub-1254774552944426/3774492347", AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null }
            })
    }

    private fun onUserActionForInterstitial() {
        val count = adPrefs.getInt("interstitial_action_count", 0) + 1
        adPrefs.edit().putInt("interstitial_action_count", count).apply()
        val lastShown = adPrefs.getLong("interstitial_last_shown", 0L)
        val now = System.currentTimeMillis()
        if (count < interstitialEveryActions || now - lastShown < interstitialCooldownMs) return
        adPrefs.edit().putInt("interstitial_action_count", 0).putLong("interstitial_last_shown", now).apply()
        showInterstitial()
    }

    private fun showInterstitial() {
        val ad = interstitial ?: run { loadInterstitial(); return }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { interstitial = null; loadInterstitial() }
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) { interstitial = null; loadInterstitial() }
        }
        ad.show(this)
    }

    private fun loadAppOpenWithCooldown() {
        val lastShown = adPrefs.getLong("app_open_last_shown", 0L)
        val now = System.currentTimeMillis()
        if (now - lastShown < appOpenCooldownMs) return
        AppOpenAd.load(this, "ca-app-pub-1254774552944426/9533896500", AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() {}
                        override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {}
                    }
                    if (!isFinishing && System.currentTimeMillis() - adPrefs.getLong("app_open_last_shown", 0L) >= appOpenCooldownMs) {
                        adPrefs.edit().putLong("app_open_last_shown", System.currentTimeMillis()).apply()
                        ad.show(this@MainActivity)
                    }
                }
                override fun onAdFailedToLoad(error: LoadAdError) {}
            })
    }
}

@Composable
private fun KenariApp(onShowInterstitial: () -> Unit) {
    val context = LocalContext.current
    val vm = remember { ViewModelProvider(context as ComponentActivity)[KenariViewModel::class.java] }
    val birds by vm.birds.collectAsState()
    val breedingAlarms by vm.breedingAlarms.collectAsState()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    var tab by remember { mutableIntStateOf(0) }
    var edit by remember { mutableStateOf<BirdEntity?>(null) }
    var form by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<BirdEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { vm.exportBackup(it) { result -> result.onSuccess { backupStatus = "Backup berhasil dibuat. Simpan file ZIP ini di tempat aman." }.onFailure { backupStatus = "Backup gagal: ${it.message}" } } }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoreUri = uri }
    MaterialTheme(colorScheme = lightColorScheme(primary = Forest, secondary = Gold, background = Ivory, surface = Color.White)) {
        Scaffold(containerColor = Ivory, bottomBar = {
            NavigationBar(containerColor = Color.White) {
                val names = listOf("Beranda", "Kenari", "Geneologi", "Breeding", "Masteran", "Lainnya")
                val icons = listOf(Icons.Default.Home, Icons.Default.Pets, Icons.Default.AccountTree, Icons.Default.Favorite, Icons.Default.MusicNote, Icons.Default.Menu)
                names.forEachIndexed { i, n -> NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icons[i], n) }, label = { Text(n, fontSize = 10.sp) }) }
            }
        }, floatingActionButton = { if(tab == 1) FloatingActionButton(onClick = { edit = null; form = true }, containerColor = Forest, contentColor = Color.White) { Icon(Icons.Default.Add, "Tambah") } }) { p ->
            when(tab) {
                0 -> Home(birds, Modifier.padding(p), { edit = null; form = true }, { tab = it })
                1 -> BirdList(birds, Modifier.padding(p), { edit = it; form = true }, { delete = it })
                2 -> GenealogyPage(birds, Modifier.padding(p))
                3 -> BreedingAlarmPage(birds, breedingAlarms, { vm.saveBreedingAlarm(it) { result -> result.onSuccess { } .onFailure { error = it.message } } }, { vm.deleteBreedingAlarm(it) }, onShowInterstitial)
                4 -> MasteranPage(Modifier.padding(p))
                else -> SettingsPage(onBackup = { exportBackupLauncher.launch("KenariTasikmalaya_Backup_${System.currentTimeMillis()}.zip") }, onRestore = { importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream")) })
            }
        }
    }
    if(form) BirdForm(edit, birds, { form = false }, { bird -> vm.save(bird) { result -> result.onSuccess { form = false }.onFailure { error = it.message } } })
    delete?.let { b -> AlertDialog(onDismissRequest = { delete = null }, title = { Text("Hapus kenari?") }, text = { Text("Hapus data " + b.name.ifBlank { b.ringId } + "?") }, confirmButton = { TextButton(onClick = { vm.delete(b); delete = null }) { Text("Hapus", color = Color.Red) } }, dismissButton = { TextButton(onClick = { delete = null }) { Text("Batal") } }) }
    backupStatus?.let { AlertDialog(onDismissRequest = { backupStatus = null }, title = { Text("Backup / Restore") }, text = { Text(it) }, confirmButton = { TextButton(onClick = { backupStatus = null }) { Text("OK") } }) }
    restoreUri?.let { uri ->
        AlertDialog(onDismissRequest = { restoreUri = null }, title = { Text("Pulihkan data?") },
            text = { Text("Restore akan mengganti seluruh data kenari dan jadwal breeding saat ini dengan isi file backup. Pastikan data terbaru sudah di-backup terlebih dahulu.") },
            confirmButton = { TextButton(onClick = {
                val selected = uri
                restoreUri = null
                vm.restoreBackup(selected) { result ->
                    result.onSuccess { backupStatus = "Restore berhasil: ${it.birds.size} data kenari, ${it.alarms.size} jadwal, dan ${it.photoCount} foto dipulihkan." }
                        .onFailure { backupStatus = "Restore gagal: ${it.message}" }
                }
            }) { Text("Pulihkan") } },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Batal") } })
    }
    error?.let { AlertDialog(onDismissRequest = { error = null }, title = { Text("Gagal") }, text = { Text(it) }, confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }) }
}

@Composable
private fun Home(birds: List<BirdEntity>, modifier: Modifier, add: () -> Unit, go: (Int) -> Unit) {
    Column(modifier.fillMaxSize().background(Ivory).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("KENARI TASIKMALAYA", color = Forest, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Text("Selamat datang, Breeder 👋", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Default.CloudOff, null, tint = Forest, modifier = Modifier.size(14.dp))
                    Text("Data tersimpan offline", color = Forest, fontSize = 12.sp)
                }
            }
            Surface(color = Forest, shape = RoundedCornerShape(18.dp), modifier = Modifier.size(54.dp)) {
                Box(contentAlignment = Alignment.Center) { MaleCanaryIcon(Modifier.size(32.dp), Gold) }
            }
        }
        Surface(color = Forest, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("RINGKASAN KOLEKSI", color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
                        Text("${birds.size} Kenari", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Burung terdaftar dalam database", color = Color.White.copy(alpha = .72f), fontSize = 12.sp)
                    }
                    Surface(color = Color.White.copy(alpha = .09f), shape = RoundedCornerShape(16.dp)) {
                        MaleCanaryIcon(Modifier.padding(14.dp).size(34.dp), Gold)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountChip("Jantan", birds.count { it.sex == "Jantan" }, Modifier.weight(1f))
                    CountChip("Betina", birds.count { it.sex == "Betina" }, Modifier.weight(1f))
                    CountChip("Belum diketahui", birds.count { it.sex == "Belum diketahui" }, Modifier.weight(1f))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Akses cepat", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { go(1) }) { Text("Lihat database", color = Forest) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("Tambah Kenari", Icons.Default.AddCircle, "Registrasi burung", Modifier.weight(1f), add)
            Tile("Database", Icons.Default.Pets, "Lihat koleksi", Modifier.weight(1f)) { go(1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("Geneologi", Icons.Default.AccountTree, "Riwayat keturunan", Modifier.weight(1f)) { go(2) }
            Tile("Breeding", Icons.Default.Favorite, "Pasangan & jadwal", Modifier.weight(1f)) { go(3) }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = Color(0xFFE5F0E7), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Shield, null, tint = Forest, modifier = Modifier.padding(11.dp).size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Data koleksi tersimpan", color = Forest, fontWeight = FontWeight.Bold)
                    Text("${birds.size} profil kenari tersimpan di perangkat.", color = Forest, fontSize = 12.sp)
                }
                Surface(color = Color(0xFFE5F0E7), shape = RoundedCornerShape(50)) {
                    Text("Offline", color = Forest, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                }
            }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aktivitas terbaru", color = Ink, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.History, null, tint = Forest)
                }
                val recent = birds.sortedByDescending { it.createdAt }.take(3)
                if (recent.isEmpty()) Text("Belum ada aktivitas. Tambahkan kenari pertama Anda untuk mulai membangun koleksi.", color = Forest, fontSize = 12.sp)
                else recent.forEachIndexed { index, bird ->
                    if (index > 0) Divider(color = Ivory)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            if (!bird.photoUri.isNullOrBlank()) {
                                AsyncImage(model = bird.photoUri, contentDescription = "Foto ${bird.name}", modifier = Modifier.size(44.dp), contentScale = ContentScale.Crop)
                            } else {
                                MaleCanaryIcon(Modifier.size(36.dp), Forest)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(bird.name.ifBlank { "Kenari ${bird.ringId}" }, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("Ring ${bird.ringId} • ${bird.sex}", color = Forest, fontSize = 11.sp)
                        }
                        Text("Profil", color = Forest, fontSize = 10.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
@Composable
private fun MaleCanaryIcon(modifier: Modifier = Modifier, color: Color = Forest) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        // Stylized male canary silhouette: head, body, chest, wing and tail.
        drawOval(color, topLeft = androidx.compose.ui.geometry.Offset(w*.22f,h*.30f), size = androidx.compose.ui.geometry.Size(w*.55f,h*.48f))
        drawCircle(color, radius = w*.20f, center = androidx.compose.ui.geometry.Offset(w*.68f,h*.27f))
        val beak = androidx.compose.ui.graphics.Path().apply {
            moveTo(w*.85f,h*.25f); lineTo(w*.99f,h*.30f); lineTo(w*.85f,h*.36f); close()
        }
        drawPath(beak, Gold)
        val tail = androidx.compose.ui.graphics.Path().apply {
            moveTo(w*.24f,h*.58f); lineTo(w*.03f,h*.77f); lineTo(w*.08f,h*.89f); lineTo(w*.35f,h*.72f); close()
        }
        drawPath(tail, color)
        drawCircle(Color.White, radius = w*.035f, center = androidx.compose.ui.geometry.Offset(w*.73f,h*.25f))
        drawCircle(Forest, radius = w*.018f, center = androidx.compose.ui.geometry.Offset(w*.74f,h*.25f))
        drawLine(color, androidx.compose.ui.geometry.Offset(w*.45f,h*.72f), androidx.compose.ui.geometry.Offset(w*.43f,h*.90f), strokeWidth = w*.035f)
        drawLine(color, androidx.compose.ui.geometry.Offset(w*.61f,h*.72f), androidx.compose.ui.geometry.Offset(w*.60f,h*.90f), strokeWidth = w*.035f)
    }
}
@Composable
private fun CountChip(label: String, count: Int, modifier: Modifier = Modifier) {
    Surface(color = Color.White.copy(alpha = .10f), shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(count.toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(label, color = Color.White.copy(alpha = .85f), fontSize = 10.sp, maxLines = 1)
        }
    }
}
@Composable
private fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, subtitle: String, mod: Modifier = Modifier, click: () -> Unit) {
    Surface(onClick = click, modifier = mod, color = Color.White, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Surface(color = Color(0xFFE7EFE8), shape = RoundedCornerShape(12.dp)) {
                Icon(icon, label, tint = Forest, modifier = Modifier.padding(10.dp).size(24.dp))
            }
            Text(label, color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(subtitle, color = Forest.copy(alpha = .8f), fontSize = 10.sp, maxLines = 1)
        }
    }
}
@Composable
private fun BirdList(birds: List<BirdEntity>, modifier: Modifier, edit: (BirdEntity) -> Unit, delete: (BirdEntity) -> Unit) {
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("INDUKAN") }
    val categoryBirds = birds.filter { it.category == categoryFilter }
    val found = categoryBirds.filter { it.name.contains(query, true) || it.ringId.contains(query, true) || it.breed.contains(query, true) }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp)); Text("Data Kandang", color = Forest, fontSize = 24.sp, fontWeight = FontWeight.Bold); Text(categoryBirds.size.toString() + " data " + if(categoryFilter == "INDUKAN") "indukan" else "anakan", color = Forest)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = categoryFilter == "INDUKAN", onClick = { categoryFilter = "INDUKAN" }, label = { Text("Indukan Kandang (" + birds.count { it.category == "INDUKAN" } + ")") })
            FilterChip(selected = categoryFilter == "ANAKAN", onClick = { categoryFilter = "ANAKAN" }, label = { Text("Anakan Kandang (" + birds.count { it.category == "ANAKAN" } + ")") })
        }
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Cari nama, ring, varietas") }, leadingIcon = { Icon(Icons.Default.Search, null) })
        if(found.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if(categoryBirds.isEmpty()) "Belum ada data di kategori ini. Tekan + untuk menambah." else "Data tidak ditemukan.") }
        else LazyColumn(contentPadding = PaddingValues(bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(found, key = { it.id }) { b ->
                Surface(color = Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().clickable { edit(b) }) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if(b.photoUri.isNullOrBlank()) Icon(Icons.Default.Pets, null, tint = Forest, modifier = Modifier.size(58.dp).padding(8.dp)) else AsyncImage(b.photoUri, "Foto", modifier = Modifier.size(64.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) { Text(b.name.ifBlank { "Kenari " + b.ringId }, fontWeight = FontWeight.Bold, color = Ink); Text("Ring: " + b.ringId, color = Forest, fontSize = 12.sp); Text(b.sex + " • " + b.breed, color = Forest, fontSize = 12.sp); if(b.cage.isNotBlank()) Text("Kandang: " + b.cage, color = Forest, fontSize = 11.sp); Text(age(b.hatchDate), color = Forest, fontSize = 11.sp) }
                        Column { IconButton(onClick = { edit(b) }) { Icon(Icons.Default.Edit, "Edit", tint = Forest) }; IconButton(onClick = { delete(b) }) { Icon(Icons.Default.DeleteOutline, "Hapus", tint = Color.Red) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun BirdForm(initial: BirdEntity?, birds: List<BirdEntity>, close: () -> Unit, save: (BirdEntity) -> Unit) {
    var category by remember { mutableStateOf(initial?.category ?: "INDUKAN") }; var ring by remember { mutableStateOf(initial?.ringId.orEmpty()) }; var name by remember { mutableStateOf(initial?.name.orEmpty()) }; var sex by remember { mutableStateOf(initial?.sex ?: "Belum diketahui") }; var hatch by remember { mutableStateOf(initial?.hatchDate?.let { fmt(it) }.orEmpty()) }; var breed by remember { mutableStateOf(initial?.breed.orEmpty()) }; var color by remember { mutableStateOf(initial?.colorMutation.orEmpty()) }; var cage by remember { mutableStateOf(initial?.cage.orEmpty()) }; var origin by remember { mutableStateOf(initial?.origin.orEmpty()) }; var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }; var photo by remember { mutableStateOf(initial?.photoUri) }; var father by remember { mutableStateOf(initial?.fatherId) }; var mother by remember { mutableStateOf(initial?.motherId) }; var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { photo = it?.toString() }
    val options = birds.filter { it.id != initial?.id }
    AlertDialog(onDismissRequest = close, title = { Text(if(initial == null) "Tambah " + (if(category == "INDUKAN") "Indukan Kandang" else "Anakan Kandang") else "Edit Kenari") }, text = {
        Column(Modifier.heightIn(max = 520.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { if(photo != null) AsyncImage(photo, "Foto kenari", modifier = Modifier.size(70.dp)) else Icon(Icons.Default.Pets, null, tint = Forest, modifier = Modifier.size(60.dp)); Button(onClick = { picker.launch("image/*") }) { Text("Foto") }; TextButton(onClick = { photo = null }) { Text("Reset") } }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = category == "INDUKAN", onClick = { category = "INDUKAN" }, label = { Text("Indukan") }); FilterChip(selected = category == "ANAKAN", onClick = { category = "ANAKAN" }, label = { Text("Anakan") }) } }
                item { Field(ring, { ring = it }, "Nomor ring *") }; item { Field(name, { name = it }, "Nama") }; item { SexMenu(sex) { sex = it } }; item { Field(hatch, { hatch = it }, "Tanggal menetas yyyy-MM-dd") }; item { Field(breed, { breed = it }, "Jenis / varietas") }; item { Field(color, { color = it }, "Warna / mutasi") }; item { Field(cage, { cage = it }, "Data Kandang") }; item { Field(origin, { origin = it }, "Asal breeder") }; item { ParentMenu("Indukan jantan", father, options.filter { it.sex != "Betina" }) { father = it } }; item { ParentMenu("Indukan betina", mother, options.filter { it.sex != "Jantan" }) { mother = it } }; item { OutlinedTextField(notes, { notes = it }, label = { Text("Catatan") }, minLines = 2, modifier = Modifier.fillMaxWidth()) }; if(error != null) item { Text(error!!, color = Color.Red) }
            }
        }
    }, confirmButton = { TextButton(onClick = { val date = parse(hatch); if(ring.isBlank()) error = "Nomor ring wajib diisi" else if(hatch.isNotBlank() && date == null) error = "Tanggal gunakan yyyy-MM-dd" else { error = null; save(BirdEntity(id = initial?.id ?: 0, ringId = ring.trim(), name = name.trim(), sex = sex, hatchDate = date, breed = breed.trim(), colorMutation = color.trim(), cage = cage.trim(), origin = origin.trim(), fatherId = father, motherId = mother, photoUri = photo, notes = notes.trim(), category = category, createdAt = initial?.createdAt ?: System.currentTimeMillis())) } }) { Text("Simpan") } }, dismissButton = { TextButton(onClick = close) { Text("Batal") } })
}
@Composable private fun Field(value: String, change: (String) -> Unit, label: String) { OutlinedTextField(value, change, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
@Composable private fun SexMenu(value: String, set: (String) -> Unit) { var open by remember { mutableStateOf(false) }; Box { OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Jenis kelamin: " + value); Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null) }; DropdownMenu(open, { open = false }) { listOf("Jantan", "Betina", "Belum diketahui").forEach { DropdownMenuItem(text = { Text(it) }, onClick = { set(it); open = false }) } } } }
@Composable private fun ParentMenu(label: String, id: Long?, list: List<BirdEntity>, set: (Long?) -> Unit) { var open by remember { mutableStateOf(false) }; val current = list.firstOrNull { it.id == id }; Box { OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(label + ": " + (current?.name?.ifBlank { current.ringId } ?: "Belum dipilih"), maxLines = 1); Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null) }; DropdownMenu(open, { open = false }) { DropdownMenuItem(text = { Text("Kosong") }, onClick = { set(null); open = false }); list.forEach { b -> DropdownMenuItem(text = { Text(b.name.ifBlank { b.ringId } + " • " + b.ringId) }, onClick = { set(b.id); open = false }) } } } }
@Composable private fun GenealogyPage(birds: List<BirdEntity>, modifier: Modifier = Modifier) {
    val demoChild = birds.firstOrNull { it.ringId == "KTS-003" }
    val father = birds.firstOrNull { it.id == demoChild?.fatherId } ?: birds.firstOrNull { it.sex == "Jantan" }
    val mother = birds.firstOrNull { it.id == demoChild?.motherId } ?: birds.firstOrNull { it.sex == "Betina" }
    var zoomBird by remember { mutableStateOf<BirdEntity?>(null) }
    Column(modifier.fillMaxSize().background(Ivory).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Pohon Geneologi", color = Forest, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Ketuk foto burung untuk melihat gambar lebih besar. Data dapat diedit melalui menu Kenari.", color = Forest, fontSize = 13.sp)
        Surface(color = Color.White, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("GENERASI INDUKAN", color = Forest, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GenealogyBirdCard(father, "♂ Jantan", Modifier.weight(1f), { zoomBird = father })
                    GenealogyBirdCard(mother, "♀ Betina", Modifier.weight(1f), { zoomBird = mother })
                }
                Icon(Icons.AutoMirrored.Filled.CallMade, "Hubungan indukan", tint = Gold, modifier = Modifier.size(28.dp))
                Text("↓ Pasangan breeding ↓", color = Forest, fontWeight = FontWeight.SemiBold)
                Text("GENERASI ANAKAN", color = Forest, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                GenealogyBirdCard(demoChild, "Anakan • KTS-003", Modifier.fillMaxWidth(), { zoomBird = demoChild })
            }
        }
        Text("Semua 3 data demo otomatis masuk CRUD dan dapat diedit atau dihapus. Geneologi memakai relasi fatherId/motherId.", color = Forest, fontSize = 12.sp)
    }
    zoomBird?.let { bird ->
        Dialog(onDismissRequest = { zoomBird = null }) {
            Surface(color = Color.Black, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(bird.name.ifBlank { bird.ringId }, color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Ring ${bird.ringId} • ${bird.sex}", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                        }
                        IconButton(onClick = { zoomBird = null }) { Icon(Icons.Default.Close, "Tutup", tint = Color.White) }
                    }
                    Box(Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 600.dp).padding(8.dp), contentAlignment = Alignment.Center) {
                        if (bird.photoUri.isNullOrBlank()) {
                            Icon(Icons.Default.Pets, null, tint = Color.White, modifier = Modifier.size(120.dp))
                        } else {
                            AsyncImage(model = bird.photoUri, contentDescription = "Foto ${bird.name}", modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp), contentScale = ContentScale.Fit)
                        }
                    }
                    Text("Ketuk di luar gambar atau tombol × untuk menutup", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
                }
            }
        }
    }
}
@Composable private fun GenealogyBirdCard(bird: BirdEntity?, label: String, modifier: Modifier = Modifier, onImageClick: () -> Unit = {}) {
    Surface(color = Ivory, shape = RoundedCornerShape(14.dp), modifier = modifier) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (bird?.photoUri.isNullOrBlank()) Icon(Icons.Default.Pets, null, tint = Forest, modifier = Modifier.size(62.dp))
            else AsyncImage(model = bird?.photoUri, contentDescription = label, modifier = Modifier.size(82.dp).clickable(onClick = onImageClick), contentScale = ContentScale.Fit)
            Text(label, color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(bird?.name ?: "Belum ada data", color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(bird?.ringId ?: "-", color = Forest, fontSize = 11.sp)
            Text(bird?.colorMutation ?: "", color = Forest, fontSize = 10.sp)
        }
    }
}
@Composable
private fun BreedingAlarmPage(
    birds: List<BirdEntity>,
    alarms: List<BreedingAlarmEntity>,
    save: (BreedingAlarmEntity) -> Unit,
    delete: (BreedingAlarmEntity) -> Unit,
    onShowInterstitial: () -> Unit
) {
    var editAlarm by remember { mutableStateOf<BreedingAlarmEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var deleteAlarm by remember { mutableStateOf<BreedingAlarmEntity?>(null) }
    Column(Modifier.fillMaxSize().background(Ivory).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Breeding", color = Forest, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Alarm Menetas • Prediksi 14 hari setelah telur", color = Forest, fontSize = 12.sp)
            }
            Button(onClick = { onShowInterstitial(); editAlarm = null; showForm = true }, colors = ButtonDefaults.buttonColors(containerColor = Forest)) {
                Icon(Icons.Default.Add, contentDescription = "Tambah")
                Text("Tambah")
            }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("PENGINGAT OTOMATIS", color = Forest, fontWeight = FontWeight.Bold)
                Text("Alarm dijadwalkan pukul 09.00 sehari sebelum prediksi menetas dan pada hari H. Izinkan notifikasi agar pengingat tampil.", color = Forest, fontSize = 12.sp)
            }
        }
        if (alarms.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Belum ada jadwal telur. Tekan Tambah untuk membuat alarm menetas.", color = Forest) }
        else LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(alarms, key = { it.id }) { alarm ->
                val father = birds.firstOrNull { it.id == alarm.fatherId }
                val mother = birds.firstOrNull { it.id == alarm.motherId }
                val hatch = hatchDate(alarm.eggDate)
                Surface(color = Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Prediksi menetas: ${fmt(hatch)}", color = Forest, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Tanggal bertelur: ${fmt(alarm.eggDate)}", color = Ink, fontSize = 13.sp)
                        Text("♂ ${birdLabel(father)}", color = Forest, fontSize = 13.sp)
                        Text("♀ ${birdLabel(mother)}", color = Forest, fontSize = 13.sp)
                        if (alarm.note.isNotBlank()) Text("Catatan: ${alarm.note}", color = Ink, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editAlarm = alarm; showForm = true }) { Icon(Icons.Default.Edit, null); Text("Edit") }
                            TextButton(onClick = { deleteAlarm = alarm }, colors = ButtonDefaults.textButtonColors(contentColor = Color.Red)) { Icon(Icons.Default.DeleteOutline, null); Text("Hapus") }
                        }
                    }
                }
            }
        }
    }
    if (showForm) HatchAlarmForm(editAlarm, birds, onClose = { showForm = false }, onSave = { save(it); showForm = false })
    deleteAlarm?.let { alarm ->
        AlertDialog(onDismissRequest = { deleteAlarm = null }, title = { Text("Hapus alarm menetas?") }, text = { Text("Jadwal telur dan pengingat otomatis akan dihapus.") }, confirmButton = { TextButton(onClick = { delete(alarm); deleteAlarm = null }) { Text("Hapus", color = Color.Red) } }, dismissButton = { TextButton(onClick = { deleteAlarm = null }) { Text("Batal") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HatchAlarmForm(initial: BreedingAlarmEntity?, birds: List<BirdEntity>, onClose: () -> Unit, onSave: (BreedingAlarmEntity) -> Unit) {
    var eggDateText by remember { mutableStateOf(initial?.eggDate?.let { fmt(it) } ?: "") }; var datePickerOpen by remember { mutableStateOf(false) }; val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initial?.eggDate)
    var fatherId by remember { mutableStateOf<Long?>(initial?.fatherId) }
    var motherId by remember { mutableStateOf<Long?>(initial?.motherId) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val males = birds.filter { it.sex == "Jantan" }
    val females = birds.filter { it.sex == "Betina" }
    val predicted = parse(eggDateText)?.let { hatchDate(it) }
    if(datePickerOpen) DatePickerDialog(onDismissRequest = { datePickerOpen = false }, confirmButton = { TextButton(onClick = { datePickerState.selectedDateMillis?.let { eggDateText = fmt(it) }; datePickerOpen = false }) { Text("Pilih") } }, dismissButton = { TextButton(onClick = { datePickerOpen = false }) { Text("Batal") } }) { DatePicker(state = datePickerState) }
    AlertDialog(onDismissRequest = onClose, title = { Text(if(initial == null) "Tambah Alarm Menetas" else "Edit Alarm Menetas") },
        text = {
            Column(Modifier.heightIn(max = 500.dp)) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        OutlinedTextField(value = eggDateText, onValueChange = {}, readOnly = true,
                            label = { Text("Tanggal bertelur") }, placeholder = { Text("Pilih tanggal") },
                            trailingIcon = { IconButton(onClick = { datePickerOpen = true }) { Icon(Icons.Default.CalendarMonth, "Pilih tanggal") } },
                            modifier = Modifier.fillMaxWidth().clickable { datePickerOpen = true })
                    }
                    item { BirdPickerMenu("Indukan jantan", fatherId, males) { fatherId = it } }
                    item { BirdPickerMenu("Indukan betina", motherId, females) { motherId = it } }
                    item { if(predicted != null) Surface(color = Ivory, shape = RoundedCornerShape(12.dp)) { Column(Modifier.padding(12.dp)) { Text("Prediksi menetas", color = Forest, fontWeight = FontWeight.Bold); Text(fmt(predicted), color = Forest, fontSize = 20.sp); Text("14 hari setelah tanggal bertelur", color = Forest, fontSize = 12.sp) } } }
                    item { OutlinedTextField(note, { note = it }, label = { Text("Catatan (opsional)") }, minLines = 2, modifier = Modifier.fillMaxWidth()) }
                    if(error != null) item { Text(error ?: "", color = Color.Red) }
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            val date = parse(eggDateText)
            if(date == null) error = "Tanggal bertelur wajib diisi dengan format yyyy-MM-dd"
            else if(fatherId == null || motherId == null) error = "Pilih indukan jantan dan betina dari database"
            else if(fatherId == motherId) error = "Indukan jantan dan betina harus berbeda"
            else { error = null; onSave(BreedingAlarmEntity(id = initial?.id ?: 0, eggDate = date, fatherId = fatherId!!, motherId = motherId!!, note = note.trim(), createdAt = initial?.createdAt ?: System.currentTimeMillis())) }
        }) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Batal") } }
    )
}

@Composable
private fun BirdPickerMenu(label: String, selectedId: Long?, birds: List<BirdEntity>, set: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = birds.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: ${current?.let { birdLabel(it) } ?: "Pilih dari database"}", maxLines = 1)
            Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            birds.forEach { bird -> DropdownMenuItem(text = { Text(birdLabel(bird)) }, onClick = { set(bird.id); expanded = false }) }
        }
    }
}
private fun birdLabel(bird: BirdEntity?): String = bird?.let { (it.name.ifBlank { it.ringId }) + " • " + it.ringId } ?: "Belum dipilih"
private fun hatchDate(eggDate: Long): Long = Calendar.getInstance().apply { timeInMillis = eggDate; add(Calendar.DAY_OF_YEAR, 14) }.timeInMillis

@Composable
private fun SettingsPage(onBackup: () -> Unit = {}, onRestore: () -> Unit = {}) {
    val context = LocalContext.current
    val packageInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = packageInfo?.versionName ?: "1.0.0"
    val versionCode = packageInfo?.longVersionCode ?: 1L
    val notificationPermissionGranted = if (Build.VERSION.SDK_INT >= 33) {
        androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } else true

    Column(Modifier.fillMaxSize().background(Ivory).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pengaturan", color = Forest, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Kelola aplikasi dan informasi Kenari Tasikmalaya", color = Forest, fontSize = 13.sp)
        SettingsSection("APLIKASI") {
            SettingsRow(Icons.Default.Notifications, "Notifikasi", if (notificationPermissionGranted) "Izin notifikasi aktif" else "Izin notifikasi belum diberikan") {
                context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }
            SettingsRow(Icons.Default.Info, "Info aplikasi", "Versi $versionName • Build $versionCode") {
                context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }
        }
        SettingsSection("BACKUP & RESTORE") {
            SettingsRow(Icons.Default.Backup, "Backup data", "Ekspor koleksi, geneologi, jadwal breeding, dan foto ke file ZIP", onBackup)
            SettingsRow(Icons.Default.Restore, "Restore data", "Pulihkan dari backup ZIP. Data saat ini akan diganti.", onRestore)
        }
        SettingsSection("DATA & PRIVASI") {
            SettingsRow(Icons.Default.Storage, "Penyimpanan data", "Data kenari disimpan lokal di perangkat") { }
            SettingsRow(Icons.Default.Security, "Privasi", "Foto dan profil kenari dikelola di aplikasi. Hindari menyimpan informasi sensitif pada catatan.") { }
        }
        SettingsSection("TENTANG") {
            SettingsRow(Icons.Default.Pets, "Kenari Tasikmalaya", "Manajemen koleksi, geneologi, dan jadwal breeding") { }
            SettingsRow(Icons.Default.Share, "Bagikan aplikasi", "Bagikan informasi aplikasi kepada breeder lain") {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Kenari Tasikmalaya — aplikasi pengelolaan koleksi kenari, geneologi, dan jadwal breeding.")
                }
                context.startActivity(Intent.createChooser(share, "Bagikan aplikasi"))
            }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("KENARI TASIKMALAYA", color = Forest, fontWeight = FontWeight.Bold)
                Text("Versi $versionName (build $versionCode)", color = Ink, fontSize = 12.sp)
                Text("Aplikasi untuk membantu breeder mengelola data kenari secara praktis.", color = Forest, fontSize = 12.sp)
            }
        }
    }
}
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            content()
        }
    }
}
@Composable
private fun SettingsRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = title, tint = Forest, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Forest, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Forest)
    }
}

@Composable private fun BasicPage(title: String, description: String) { Column(Modifier.fillMaxSize().background(Ivory).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(title, color = Forest, fontSize = 24.sp, fontWeight = FontWeight.Bold); Text(description, color = Forest); Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) { Text("Modul akan diintegrasikan bertahap.", Modifier.padding(16.dp), color = Ink) } } }
@Composable
private fun MasteranPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tracks = listOf(Triple("Masteran Kenari Juara 1", R.raw.masteran_kenari_juara_1, "Masteran"), Triple("Masteran Kenari Juara 2", R.raw.masteran_kenari_juara_2, "Masteran"), Triple("Pancingan Kenari Kawin", R.raw.pancingan_kenari_kawin, "Pancingan"))
    var selected by remember { mutableIntStateOf(0) }
    var repeatEnabled by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(selected) { player.setMediaItem(MediaItem.fromUri("android.resource://" + context.packageName + "/" + tracks[selected].second)); player.prepare(); player.playWhenReady = playing }
    LaunchedEffect(repeatEnabled) { player.repeatMode = if(repeatEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    Column(modifier.fillMaxSize().background(Ivory).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Masteran & Pancingan", color = Forest, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Audio lokal dalam aplikasi — dapat diputar offline.", color = Forest, fontSize = 13.sp)
        tracks.forEachIndexed { index, track ->
            Surface(color = Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().clickable { if(selected != index) { selected = index; playing = true } else { playing = !playing; player.playWhenReady = playing } }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if(selected == index && playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Forest, modifier = Modifier.size(32.dp))
                    Column(Modifier.weight(1f)) { Text(track.first, color = Ink, fontWeight = FontWeight.SemiBold); Text(track.third, color = Forest, fontSize = 12.sp) }
                }
            }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Repeat audio", color = Ink, fontWeight = FontWeight.SemiBold); Text(if(repeatEnabled) "Ulangi terus audio terpilih" else "Putar satu kali", color = Forest, fontSize = 12.sp) }; Switch(repeatEnabled, { repeatEnabled = it }) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(onClick = { playing = !playing; player.playWhenReady = playing }, colors = ButtonDefaults.buttonColors(containerColor = Forest)) { Text(if(playing) "Pause" else "Play") }; OutlinedButton(onClick = { playing = false; player.pause() }) { Text("Stop") } }
    }
}

private fun parse(s: String): Long? = if(s.isBlank()) null else runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(s)?.time }.getOrNull()
private fun fmt(t: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(t))
private fun age(t: Long?): String { if(t == null) return "Umur belum diketahui"; val m = ((System.currentTimeMillis()-t)/86400000/30).coerceAtLeast(0); return if(m>=12) "Umur " + (m/12) + " tahun " + (m%12) + " bulan" else "Umur " + m + " bulan" }
