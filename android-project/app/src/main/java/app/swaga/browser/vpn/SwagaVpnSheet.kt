package app.swaga.browser.vpn

import android.app.Activity
import android.net.VpnService
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.ui.AppDialog
import app.swaga.browser.ui.AppSheet
import app.swaga.browser.ui.Sparkline
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val Green = Color(0xFF36C98A)
private val Red = Color(0xFFE27A72)
private val Amber = Color(0xFFE5B35C)

/**
 * Swaga VPN. Two tabs: the user's own WireGuard configurations ("VPN Config") and a list of real sites with free
 * configurations ("Free VPN Configs"). The tunnel covers only SwagaBrowser, never the whole phone.
 */
@Composable
fun SwagaVpnSheet(onDismiss: () -> Unit, onOpenLink: (String) -> Unit = {}) {
    val context = LocalContext.current
    val colors = LocalSwaga.current
    val scope = rememberCoroutineScope()
    val state by SwagaVpnManager.state.collectAsState()
    val metrics by SwagaVpnManager.metrics.collectAsState()
    val detecting by SwagaVpnManager.detecting.collectAsState()
    val geoReasons by SwagaVpnManager.geoReasons.collectAsState()
    var profiles by remember { mutableStateOf(SwagaVpnManager.profiles(context)) }
    var selectedId by remember { mutableStateOf(SwagaVpnManager.selectedProfileId(context)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var countryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var replaceTarget by remember { mutableStateOf<VpnProfile?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<VpnProfile?>(null) }
    var renameText by remember { mutableStateOf("") }
    var pickingCountry by remember { mutableStateOf<VpnProfile?>(null) }
    var deleting by remember { mutableStateOf<VpnProfile?>(null) }
    var pendingConnect by remember { mutableStateOf<String?>(null) }

    fun reload() {
        profiles = SwagaVpnManager.profiles(context)
        selectedId = SwagaVpnManager.selectedProfileId(context)
    }

    // Detection runs in the background: reload the saved list whenever a lookup starts or finishes.
    LaunchedEffect(Unit) { SwagaVpnManager.detectMissing(context) }
    LaunchedEffect(detecting) { reload() }

    val selected = profiles.firstOrNull { it.id == selectedId }
    val unknownLabel = "Неизвестная страна"
    val countries = profiles.mapNotNull { it.countryCode }.distinct()
        .sortedBy { VpnCountries.nameOf(it) ?: it }
    val visible = profiles
        .filter { p -> countryFilter == null || p.countryCode == countryFilter }
        .filter { p ->
            val q = query.trim().lowercase()
            q.isEmpty() || p.name.lowercase().contains(q) || (VpnCountries.nameOf(p.countryCode) ?: unknownLabel).lowercase().contains(q) ||
                (p.location?.lowercase()?.contains(q) == true)
        }
        .let { list ->
            when (sort) {
                1 -> list.sortedBy { it.name.lowercase() }
                2 -> list.sortedByDescending { it.createdAt }
                else -> list.sortedWith(compareBy<VpnProfile> { it.countryCode == null }.thenBy { VpnCountries.nameOf(it.countryCode) ?: "" }.thenBy { it.name.lowercase() })
            }
        }
    val busy = state is VpnState.Preparing
    val connectedId = (state as? VpnState.Connected)?.profileId

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var added = 0
            val problems = mutableListOf<String>()
            for (uri in uris) {
                val fileName = runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull()
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size in 1..256_000) { "файл пустой или больше 256 КБ" }
                        bytes.toString(Charsets.UTF_8)
                    } ?: error("не удалось прочитать файл")
                    SwagaVpnManager.importConfig(context, raw, fileName)
                }.onSuccess { added++ }.onFailure { problems += "${fileName ?: "файл"}: ${it.message ?: "ошибка импорта"}" }
            }
            reload()
            notice = if (added > 0) "Добавлено конфигураций: $added" else null
            error = problems.takeIf { it.isNotEmpty() }?.joinToString("\n")
        }
    }

    fun doConnect(id: String) {
        // A failure is shown from the connection state (VpnState.Error) with a readable explanation.
        scope.launch { runCatching { SwagaVpnManager.connect(context, id) } }
    }

    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replaceTarget
        replaceTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("не удалось прочитать файл")
                SwagaVpnManager.replaceConfig(context, target.id, raw)
            }.onSuccess { notice = "Файл конфигурации заменён, страна определяется заново."; error = null }
                .onFailure { error = it.message ?: "Не удалось заменить файл." }
            reload()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingConnect
        pendingConnect = null
        if (result.resultCode == Activity.RESULT_OK && id != null) doConnect(id)
        else error = "Разрешение Android на VPN не выдано."
    }

    fun requestConnect(id: String) {
        error = null
        notice = null
        val request = VpnService.prepare(context)
        if (request != null) {
            pendingConnect = id
            permission.launch(request)
        } else doConnect(id)
    }

    LaunchedEffect(state) {
        if (state is VpnState.Connected) {
            while (true) {
                runCatching { SwagaVpnManager.refreshMetrics() }
                delay(1000L)
            }
        }
    }

    AppSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Swaga VPN", color = colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("WireGuard · защищает только трафик SwagaBrowser", color = colors.dim, fontSize = 12.sp)
                }
                StatusPill(state)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                TabLabel("VPN Config", tab == 0) { tab = 0 }
                TabLabel("Free VPN Configs", tab == 1) { tab = 1 }
            }

            if (tab == 0) {
                if (selected == null) {
                    Text(
                        "Добавь конфигурацию WireGuard (файл .conf из памяти устройства). Можно сохранить несколько и переключаться между ними.",
                        color = colors.dim, fontSize = 14.sp, lineHeight = 20.sp,
                    )
                } else {
                    SelectedProfile(
                        profile = selected,
                        state = state,
                        checking = selected.id in detecting,
                        reason = geoReasons[selected.id],
                        onPickCountry = { pickingCountry = selected },
                        onDetect = { SwagaVpnManager.detectCountry(context, selected.id) },
                    )
                    val isConnected = connectedId == selected.id
                    if (isConnected) {
                        Button(
                            onClick = { scope.launch { runCatching { SwagaVpnManager.disconnect() }.onFailure { error = it.message } } },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB94D52), contentColor = Color.White),
                            shape = RoundedCornerShape(16.dp),
                        ) { Text("Отключить", fontWeight = FontWeight.SemiBold) }
                    } else {
                        Button(
                            onClick = { requestConnect(selected.id) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                when {
                                    busy -> "Подключение…"
                                    connectedId != null -> "Переключиться на эту конфигурацию"
                                    else -> "Подключить"
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                if (state is VpnState.Connected) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            MetricCard("↓ Приём", formatRate(metrics.downloadBytesPerSecond), Modifier.weight(1f), Color(0xFF3B82F6), metrics.downloadHistory)
                            MetricCard("↑ Отправка", formatRate(metrics.uploadBytesPerSecond), Modifier.weight(1f), Color(0xFF22C55E), metrics.uploadHistory)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            MetricCard("Трафик", formatBytes(metrics.receivedBytes + metrics.sentBytes), Modifier.weight(1f))
                            MetricCard("Время работы", formatDuration(metrics.uptimeMillis), Modifier.weight(1f))
                        }
                    }
                }
                (state as? VpnState.Error)?.let { Text(it.message, color = Red, fontSize = 13.sp, lineHeight = 18.sp) }
                error?.let { Text(it, color = Red, fontSize = 13.sp, lineHeight = 18.sp) }
                notice?.let { Text(it, color = Green, fontSize = 13.sp) }

                if (profiles.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("СОХРАНЁННЫЕ · ${profiles.size}", color = colors.dim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                        Box {
                            Text(
                                listOf("По странам", "По названию", "Сначала новые")[sort] + " ▾",
                                color = colors.accent, fontSize = 12.sp,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { sortMenu = true }.padding(6.dp),
                            )
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                listOf("По странам", "По названию", "Сначала новые").forEachIndexed { i, label ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = { sort = i; sortMenu = false })
                                }
                            }
                        }
                    }
                    if (profiles.size > 3) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surface).padding(horizontal = 14.dp, vertical = 10.dp)) {
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = colors.text, fontSize = 14.sp),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    Box {
                                        if (query.isEmpty()) Text("Поиск по названию, стране, локации", color = colors.dim, fontSize = 14.sp)
                                        inner()
                                    }
                                },
                            )
                        }
                    }
                    if (countries.size > 1) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip("Все", countryFilter == null) { countryFilter = null }
                            countries.forEach { code ->
                                FilterChip(VpnCountries.flag(code) + " " + (VpnCountries.nameOf(code) ?: code), countryFilter == code) {
                                    countryFilter = if (countryFilter == code) null else code
                                }
                            }
                        }
                    }
                    if (visible.isEmpty()) {
                        Text("Ничего не найдено.", color = colors.dim, fontSize = 13.sp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        visible.forEach { profile ->
                            ProfileRow(
                                profile = profile,
                                selected = profile.id == selectedId,
                                active = profile.id == connectedId,
                                checking = profile.id in detecting,
                                onSelect = { SwagaVpnManager.select(context, profile.id); reload() },
                                onRename = { renameText = profile.name; renaming = profile },
                                onCountry = { pickingCountry = profile },
                                onDetect = { SwagaVpnManager.detectCountry(context, profile.id) },
                                onReplace = { replaceTarget = profile; replacePicker.launch(arrayOf("*/*")) },
                                onDelete = { deleting = profile },
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text(if (profiles.isEmpty()) "Добавить конфигурацию" else "Добавить ещё") }
                Text(
                    "VPN применяется только к SwagaBrowser: остальные приложения и система работают как обычно. Страна определяется по IP-адресу сервера: в сервис геолокации (ipwho.is, затем geojs.io) уходит только этот публичный адрес, а ключи и содержимое файла остаются на устройстве в зашифрованном виде (Android Keystore).",
                    color = colors.dim, fontSize = 11.sp, lineHeight = 16.sp,
                )
            } else {
                FreeConfigs(onOpenLink = onOpenLink)
            }
        }
    }

    renaming?.let { profile ->
        AppDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Переименовать") },
            text = { TextField(value = renameText, onValueChange = { renameText = it.take(48) }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = renameText.isNotBlank(), onClick = {
                    SwagaVpnManager.rename(context, profile.id, renameText)
                    renaming = null
                    reload()
                }) { Text("Сохранить", color = colors.accent) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Отмена", color = colors.dim) } },
        )
    }
    pickingCountry?.let { profile ->
        AppDialog(
            onDismissRequest = { pickingCountry = null },
            title = { Text("Страна сервера") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    CountryOption(VpnCountries.flag(null), "Неизвестная страна", profile.countryCode == null) {
                        SwagaVpnManager.setCountry(context, profile.id, null)
                        pickingCountry = null
                        reload()
                    }
                    VpnCountries.all.forEach { country ->
                        CountryOption(VpnCountries.flag(country.code), country.name, profile.countryCode == country.code) {
                            SwagaVpnManager.setCountry(context, profile.id, country.code)
                            pickingCountry = null
                            reload()
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickingCountry = null }) { Text("Закрыть", color = colors.dim) } },
        )
    }
    deleting?.let { profile ->
        AppDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить конфигурацию?") },
            text = { Text("«${profile.name}» будет удалена с устройства. Чтобы использовать её снова, файл придётся добавить заново.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch { SwagaVpnManager.removeProfile(context, profile.id); reload() }
                }) { Text("Удалить", color = Red) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена", color = colors.dim) } },
        )
    }
}

@Composable
private fun TabLabel(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Text(label, color = if (selected) c.text else c.dim, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        Box(Modifier.padding(top = 5.dp).height(2.dp).width(if (selected) 28.dp else 0.dp).background(c.accent, RoundedCornerShape(1.dp)))
    }
}

@Composable
private fun SelectedProfile(
    profile: VpnProfile,
    state: VpnState,
    checking: Boolean,
    reason: String?,
    onPickCountry: () -> Unit,
    onDetect: () -> Unit,
) {
    val c = LocalSwaga.current
    val countryName = VpnCountries.nameOf(profile.countryCode)
    val (statusText, statusColor) = when {
        state is VpnState.Connected && state.profileId == profile.id -> "Подключено" to Green
        state is VpnState.Preparing && state.profileId == profile.id -> "Подключение…" to Amber
        state is VpnState.Error -> "Ошибка подключения" to Red
        else -> "Отключено" to c.dim
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(VpnCountries.flag(profile.countryCode), fontSize = 38.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                when {
                    countryName != null -> countryName
                    checking -> "Определяется страна…"
                    else -> "Неизвестная страна"
                },
                color = if (countryName != null) c.text else c.dim, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(profile.name, color = c.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            profile.location?.let { Text(it, color = c.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (countryName == null && !checking) {
                reason?.let { Text(it, color = c.dim, fontSize = 11.sp, lineHeight = 15.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Определить", color = c.accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onDetect).padding(vertical = 3.dp))
                    Text("Указать вручную", color = c.accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onPickCountry).padding(vertical = 3.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(statusColor, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(statusText, color = statusColor, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Text(
        label,
        color = if (selected) c.onAccent else c.text,
        fontSize = 12.sp,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (selected) c.accent else c.surfaceHigh).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun ProfileRow(
    profile: VpnProfile,
    selected: Boolean,
    active: Boolean,
    checking: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onCountry: () -> Unit,
    onDetect: () -> Unit,
    onReplace: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalSwaga.current
    var menu by remember { mutableStateOf(false) }
    val countryName = VpnCountries.nameOf(profile.countryCode)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) c.surfaceHigh else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(VpnCountries.flag(profile.countryCode), fontSize = 24.sp)
        Column(Modifier.weight(1f)) {
            Text(profile.name, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                countryName ?: if (checking) "Определяется…" else "Неизвестная страна",
                profile.location,
            ).joinToString(" · ")
            Text(sub, color = c.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (active) Text("Подключено", color = Green, fontSize = 11.sp)
        Box {
            Text(
                "⋯", color = c.dim, fontSize = 20.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { menu = true }.padding(horizontal = 14.dp, vertical = 6.dp),
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Определить страну заново") }, onClick = { menu = false; onDetect() })
                DropdownMenuItem(text = { Text("Указать страну вручную") }, onClick = { menu = false; onCountry() })
                DropdownMenuItem(text = { Text("Заменить файл конфигурации") }, onClick = { menu = false; onReplace() })
                DropdownMenuItem(text = { Text("Удалить") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun CountryOption(flag: String, name: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(flag, fontSize = 22.sp)
        Text(name, color = if (selected) c.accent else c.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (selected) Text("✓", color = c.accent)
    }
}

@Composable
private fun FreeConfigs(onOpenLink: (String) -> Unit) {
    val c = LocalSwaga.current
    Text(
        "Бесплатные конфигурации бывают ненадёжными: владелец сервера видит ваш трафик, скорость и доступность не гарантированы. Проверяйте источник, ничего не скачивается и не подключается автоматически — вы сами решаете, что импортировать.",
        color = Amber, fontSize = 12.sp, lineHeight = 17.sp,
    )
    FreeVpnResources.all.forEach { resource ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(resource.name, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                Text(
                    resource.format,
                    color = if (resource.importable) Green else c.dim,
                    fontSize = 11.sp,
                    modifier = Modifier.background((if (resource.importable) Green else c.dim).copy(alpha = 0.14f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(resource.description, color = c.dim, fontSize = 13.sp, lineHeight = 18.sp)
            resource.note?.let { Text(it, color = c.dim, fontSize = 12.sp, lineHeight = 16.sp) }
            Text(
                "Открыть официальный сайт",
                color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onOpenLink(resource.url) }.padding(vertical = 4.dp),
            )
        }
    }
    Text(
        "Загруженный файл WireGuard (.conf) добавьте на вкладке VPN Config через «Добавить конфигурацию». Файлы OpenVPN (.ovpn) Swaga VPN пока не поддерживает.",
        color = c.dim, fontSize = 11.sp, lineHeight = 16.sp,
    )
}

@Composable
private fun StatusPill(state: VpnState) {
    val color = when (state) {
        is VpnState.Connected -> Color(0xFF36C98A)
        is VpnState.Error -> Color(0xFFE27A72)
        is VpnState.Preparing -> Color(0xFFE5B35C)
        VpnState.Disconnected -> LocalSwaga.current.dim
    }
    val label = when (state) {
        is VpnState.Connected -> "АКТИВЕН"
        is VpnState.Preparing -> "СТАРТ"
        is VpnState.Error -> "ОШИБКА"
        VpnState.Disconnected -> "OFF"
    }
    Row(Modifier.background(color.copy(alpha = .13f), CircleShape).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.size(6.dp))
        Text(label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .7.sp)
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null, history: List<Long>? = null) {
    val c = LocalSwaga.current
    Column(
        modifier.background(c.surfaceHigh, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = c.dim, fontSize = 10.sp)
        Text(value, color = valueColor ?: c.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (history != null && history.size >= 2) Sparkline(history, valueColor ?: c.accent)
    }
}

private fun formatRate(bytes: Long): String = "${formatBytes(bytes)}/с"

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes Б"
    bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f КБ", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024))
    else -> String.format(Locale.US, "%.2f ГБ", bytes / (1024.0 * 1024 * 1024))
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

private fun formatHandshake(epochMillis: Long): String {
    if (epochMillis <= 0L) return "Нет данных"
    val age = ((System.currentTimeMillis() - epochMillis) / 1000L).coerceAtLeast(0L)
    return when {
        age < 60 -> "$age с назад"
        age < 3600 -> "${age / 60} мин назад"
        age < 86400 -> "${age / 3600} ч назад"
        else -> "${age / 86400} дн назад"
    }
}