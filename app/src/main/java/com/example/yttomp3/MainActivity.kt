package com.example.yttomp3

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    YtToMp3Screen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtToMp3Screen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("yt_mp3_prefs", Context.MODE_PRIVATE) }

    var url by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("Pripravené. Zadaj celý odkaz na YouTube video.") }
    var progressPercent by remember { mutableStateOf<Float?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    var savedTreeUri by remember {
        mutableStateOf(prefs.getString("download_tree_uri", null)?.let { Uri.parse(it) })
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: Exception) {
            }
            prefs.edit().putString("download_tree_uri", uri.toString()).apply()
            savedTreeUri = uri
            progressText = "Cieľový priečinok bol uložený."
        }
    }

    val folderDisplayName = remember(savedTreeUri) {
        if (savedTreeUri == null) {
            "Predvolený: Download/YTtoMP3"
        } else {
            val doc = DocumentFile.fromTreeUri(context, savedTreeUri!!)
            doc?.name ?: savedTreeUri!!.lastPathSegment ?: "Vybraný priečinok"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("YouTube to MP3") },
                actions = {
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Nastavenia priečinka"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center
        ) {
            OutlinedCard(
                onClick = { folderPickerLauncher.launch(savedTreeUri) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cieľový priečinok ukladania",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = folderDisplayName,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("YouTube URL") },
                placeholder = { Text("https://youtu.be/...") },
                singleLine = true,
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    val rawInput = url.trim().trim('\'', '"')
                    val cleanUrl = when {
                        rawInput.isBlank() -> ""
                        rawInput.startsWith("http://") || rawInput.startsWith("https://") -> rawInput
                        else -> "https://youtu.be/$rawInput"
                    }
                    if (cleanUrl.isBlank()) {
                        progressText = "Najprv vlož platný odkaz na YouTube video."
                        return@Button
                    }
                    scope.launch {
                        isWorking = true
                        progressPercent = null
                        progressText = "Inicializujem sťahovací engine..."
                        try {
                            val savedFileName = downloadAndConvertToMp3(
                                context = context,
                                videoUrl = cleanUrl,
                                targetTreeUri = savedTreeUri,
                                onProgress = { pct, line ->
                                    if (pct >= 0f) progressPercent = pct / 100f
                                    progressText = line
                                }
                            )
                            progressPercent = 1f
                            progressText = "Hotovo! Uložené: $savedFileName"
                        } catch (e: Exception) {
                            progressPercent = null
                            progressText = "Chyba: ${e.localizedMessage ?: "Nepodarilo sa stiahnuť video"}"
                        } finally {
                            isWorking = false
                        }
                    }
                },
                enabled = !isWorking,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isWorking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Spracovávam MP3...")
                } else {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Stiahnuť MP3")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = {
                    scope.launch {
                        isWorking = true
                        progressPercent = null
                        progressText = "Aktualizujem jadro yt-dlp..."
                        try {
                            val resultMsg = updateYtDlpCore(context)
                            progressText = resultMsg
                        } catch (e: Exception) {
                            progressText = "Aktualizácia zlyhala: ${e.localizedMessage ?: "Neznáma chyba"}"
                        } finally {
                            isWorking = false
                        }
                    }
                },
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Aktualizovať jadro (yt-dlp)")
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (isWorking) {
                if (progressPercent != null) {
                    LinearProgressIndicator(
                        progress = { progressPercent!! },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Text(
                text = progressText,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Nastavenie ukladania") },
            text = {
                Column {
                    Text("Aktuálny priečinok:")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = folderDisplayName,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Klikni na Vybrať priečinok a zvoľ napr. Music alebo Download, kam sa majú ukladať MP3 súbory.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSettingsDialog = false
                        folderPickerLauncher.launch(savedTreeUri)
                    }
                ) {
                    Text("Vybrať priečinok")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) {
                    Text("Zavrieť")
                }
            }
        )
    }
}

private suspend fun updateYtDlpCore(context: Context): String = withContext(Dispatchers.IO) {
    YoutubeDL.getInstance().init(context)
    FFmpeg.getInstance().init(context)
    val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
    when (status) {
        YoutubeDL.UpdateStatus.DONE -> "Jadro yt-dlp bolo úspešne aktualizované."
        YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Jadro yt-dlp už je v najnovšej verzii."
        else -> "Stav aktualizácie: $status"
    }
}

private suspend fun downloadAndConvertToMp3(
    context: Context,
    videoUrl: String,
    targetTreeUri: Uri?,
    onProgress: (Float, String) -> Unit
): String = withContext(Dispatchers.IO) {
    YoutubeDL.getInstance().init(context)
    FFmpeg.getInstance().init(context)

    withContext(Dispatchers.Main) {
        onProgress(-1f, "Kontrolujem aktualizáciu yt-dlp...")
    }
    try {
        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
    } catch (_: Exception) {
    }

    val tempDir = File(context.cacheDir, "yt_temp").apply {
        if (exists()) deleteRecursively()
        mkdirs()
    }

    withContext(Dispatchers.Main) {
        onProgress(-1f, "Sťahujem audio a konvertujem do MP3...")
    }

    val request = YoutubeDLRequest(videoUrl).apply {
        addOption("-x")
        addOption("--audio-format", "mp3")
        addOption("--audio-quality", "0")
        addOption("--no-playlist")
        addOption("-o", "${tempDir.absolutePath}/%(title)s.%(ext)s")
    }

    YoutubeDL.getInstance().execute(request) { progress, _, line ->
        val statusMsg = if (progress >= 0f) {
            "Sťahovanie / konverzia: ${progress.toInt()} %"
        } else {
            line.take(80).ifBlank { "Spracovávam..." }
        }
        kotlinx.coroutines.MainScope().launch {
            onProgress(progress, statusMsg)
        }
    }

    val mp3File = tempDir.listFiles()?.firstOrNull { it.extension.equals("mp3", ignoreCase = true) }
        ?: throw IllegalStateException("MP3 súbor sa po konverzii nenašiel.")

    val finalName = mp3File.name

    if (targetTreeUri != null) {
        val pickedDir = DocumentFile.fromTreeUri(context, targetTreeUri)
            ?: throw IllegalStateException("Vybraný priečinok nie je dostupný.")
        pickedDir.findFile(finalName)?.delete()
        val destDoc = pickedDir.createFile("audio/mpeg", finalName)
            ?: throw IllegalStateException("Nepodarilo sa vytvoriť súbor v cieľovom priečinku.")
        context.contentResolver.openOutputStream(destDoc.uri)?.use { out ->
            mp3File.inputStream().use { input -> input.copyTo(out) }
        } ?: throw IllegalStateException("Nepodarilo sa zapísať do cieľového súboru.")
    } else {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val appFolder = File(downloadsDir, "YTtoMP3").apply { mkdirs() }
        val destFile = File(appFolder, finalName)
        mp3File.copyTo(destFile, overwrite = true)
    }

    tempDir.deleteRecursively()
    finalName
}
