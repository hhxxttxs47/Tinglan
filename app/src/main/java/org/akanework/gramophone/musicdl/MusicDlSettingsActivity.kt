package org.akanework.gramophone.musicdl

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.GramophoneTheme

class MusicDlSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GramophoneTheme(pureDark = false) {
                MusicDlSettingsScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicDlSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseUrl by remember { mutableStateOf(MusicDlPrefs.getRawBaseUrl(context)) }
    var username by remember { mutableStateOf(MusicDlPrefs.getUsername(context)) }
    var password by remember { mutableStateOf(MusicDlPrefs.getPassword(context)) }
    var sources by remember { mutableStateOf(MusicDlPrefs.getSourcesRaw(context)) }
    var autoFallback by remember { mutableStateOf(MusicDlPrefs.isAutoFallbackEnabled(context)) }
    var embedMeta by remember { mutableStateOf(MusicDlPrefs.isEmbedMetaEnabled(context)) }
    var saveLrc by remember { mutableStateOf(MusicDlPrefs.isSaveLrcEnabled(context)) }
    var downloadQuality by remember { mutableStateOf(MusicDlPrefs.getDownloadQuality(context)) }
    var askQualityOnSave by remember { mutableStateOf(MusicDlPrefs.isAskQualityOnSave(context)) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var showDirPicker by remember { mutableStateOf(false) }
    val dirVersion by MusicDlPrefs.downloadDirVersion.collectAsState()
    val downloadDirDisplay = remember(dirVersion) {
        MusicDlPrefs.getDownloadDirDisplayPath(context)
    }

    var testing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    fun persist() {
        MusicDlPrefs.setBaseUrl(context, baseUrl)
        MusicDlPrefs.setUsername(context, username)
        MusicDlPrefs.setPassword(context, password)
        MusicDlPrefs.setSourcesRaw(context, sources)
        MusicDlPrefs.setAutoFallbackEnabled(context, autoFallback)
        MusicDlPrefs.setEmbedMetaEnabled(context, embedMeta)
        MusicDlPrefs.setSaveLrcEnabled(context, saveLrc)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Music-DL 服务设置") },
                navigationIcon = {
                    IconButton(onClick = {
                        persist()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "服务器连接",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("服务器地址") },
                placeholder = { Text("例如 https://your-domain.com/music") },
                supportingText = { Text("填写自建 music-dl 服务地址，只填域名时会自动补全 /music") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("登录密码") },
                placeholder = { Text("填写音乐服务登录密码（/__login 网关或管理员密码）") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("管理员账号（可选）") },
                placeholder = { Text("仅单密码网关登录请留空") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = sources,
                onValueChange = { sources = it },
                label = { Text("默认搜索源（逗号分隔）") },
                supportingText = { Text("常用: netease,qq,kugou,kuwo,migu,bilibili,soda") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        persist()
                        MusicDlPrefs.clearCookies(context)
                        testing = true
                        statusText = null
                        scope.launch {
                            val res = MusicDlClient.testConnection(context)
                            testing = false
                            res.onSuccess {
                                statusIsError = false
                                statusText = it
                            }.onFailure {
                                statusIsError = true
                                statusText = it.message ?: "连接失败"
                            }
                        }
                    },
                    enabled = !testing,
                    modifier = Modifier.weight(1f)
                ) {
                    if (testing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.CloudQueue, contentDescription = null)
                    }
                    Spacer(Modifier.size(8.dp))
                    Text("保存并测试连接")
                }
                OutlinedButton(
                    onClick = {
                        persist()
                        statusIsError = false
                        statusText = "设置已保存"
                    }
                ) {
                    Icon(Icons.Filled.CloudDone, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("保存")
                }
            }

            if (statusText != null) {
                Text(
                    text = statusText!!,
                    color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = "搜索与保存行为",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            SettingSwitchRow(
                title = "本地搜不到时自动搜 music-dl",
                subtitle = "搜索页本地曲库无匹配时自动请求服务器",
                checked = autoFallback,
                onCheckedChange = {
                    autoFallback = it
                    MusicDlPrefs.setAutoFallbackEnabled(context, it)
                }
            )
            SettingSwitchRow(
                title = "保存时内嵌封面与元数据",
                subtitle = "由服务端打包 ID3/封面标签，入库本地播放器显示完整信息",
                checked = embedMeta,
                onCheckedChange = {
                    embedMeta = it
                    MusicDlPrefs.setEmbedMetaEnabled(context, it)
                }
            )
            SettingSwitchRow(
                title = "保存时同步下载 .lrc 歌词",
                subtitle = "在下载保存目录中同步写入同名 .lrc 歌词文件",
                checked = saveLrc,
                onCheckedChange = {
                    saveLrc = it
                    MusicDlPrefs.setSaveLrcEnabled(context, it)
                }
            )
            SettingSwitchRow(
                title = "每次保存时选择下载品质",
                subtitle = "点击保存按钮时弹出音质选择框（关闭则按下方默认品质直接下载）",
                checked = askQualityOnSave,
                onCheckedChange = {
                    askQualityOnSave = it
                    MusicDlPrefs.setAskQualityOnSave(context, it)
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showQualityPicker = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "默认下载品质", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = MusicDlQualityOption.displayLabel(downloadQuality),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedButton(onClick = { showQualityPicker = true }) {
                    Text("更改")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDirPicker = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(text = "下载保存目录", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = downloadDirDisplay,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedButton(onClick = { showDirPicker = true }) {
                    Text("更改")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showQualityPicker) {
        AlertDialog(
            onDismissRequest = { showQualityPicker = false },
            title = { Text("默认下载品质") },
            text = {
                Column {
                    MusicDlQualityOption.DEFAULT_OPTIONS.forEach { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    downloadQuality = opt.value
                                    MusicDlPrefs.setDownloadQuality(context, opt.value)
                                    showQualityPicker = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = downloadQuality.equals(opt.value, ignoreCase = true),
                                onClick = {
                                    downloadQuality = opt.value
                                    MusicDlPrefs.setDownloadQuality(context, opt.value)
                                    showQualityPicker = false
                                }
                            )
                            Text(text = opt.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityPicker = false }) { Text("关闭") }
            }
        )
    }

    if (showDirPicker) {
        DownloadDirectoryDialog(onDismiss = { showDirPicker = false })
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
