@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.revolgenx.anilib.setting.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.revolgenx.anilib.common.ext.horizontalBottomWindowInsets
import com.revolgenx.anilib.common.ui.component.scaffold.ScreenScaffold
import com.revolgenx.anilib.common.ui.screen.voyager.AndroidScreen
import com.revolgenx.anilib.media.data.cloudstream.CloudStreamRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

private data class CloudStreamRepository(
    val url: String,
    val name: String,
    val description: String,
    val plugins: List<String>
)

private data class CloudStreamExtension(
    val name: String,
    val internalName: String,
    val version: Int,
    val language: String,
    val url: String,
    val fileHash: String?,
    val fileSize: Long?,
    val status: Int,
    val tvTypes: List<String>,
    val description: String
)

object CloudStreamSettingsScreen : AndroidScreen() {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val preferences = remember {
            context.getSharedPreferences("cloudstream_repositories", 0)
        }
        val repositories = remember { mutableStateListOf<CloudStreamRepository>() }
        val extensions = remember { mutableStateListOf<CloudStreamExtension>() }
        val installed = remember { mutableStateListOf<String>().also { list ->
            list.addAll(preferences.getStringSet("installed", emptySet()).orEmpty())
        } }
        val input = remember { mutableStateOf("") }
        val status = remember { mutableStateOf("Tambahkan URL repo.json CloudStream.") }
        val loading = remember { mutableStateOf(false) }

        fun refresh() {
            if (loading.value) return
            loading.value = true
            status.value = "Memuat repository dan daftar extension…"
            scope.launch {
                try {
                    val saved = preferences.getStringSet("urls", emptySet()).orEmpty().toList()
                    val loaded = withContext(Dispatchers.IO) {
                        saved.mapNotNull { loadRepository(it) }
                    }
                    val foundExtensions = withContext(Dispatchers.IO) {
                        loaded.flatMap { repo ->
                            repo.plugins.flatMap { pluginListUrl ->
                                loadExtensions(pluginListUrl)
                            }
                        }.filter { extension ->
                            extension.tvTypes.any { it.equals("Anime", ignoreCase = true) } &&
                                (listOf(extension.name, extension.internalName, extension.language, extension.description) + extension.tvTypes)
                                    .none { value -> listOf("hentai", "adult", "porn", "erotic", "nsfw")
                                        .any { word -> value.contains(word, ignoreCase = true) } }
                        }.distinctBy { it.internalName }
                    }
                    repositories.clear()
                    repositories.addAll(loaded)
                    extensions.clear()
                    extensions.addAll(foundExtensions)
                    status.value = if (loaded.isEmpty()) {
                        "Belum ada repository. Tambahkan URL repo.json."
                    } else {
                        "${loaded.size} repository • ${foundExtensions.size} extension ditemukan."
                    }
                } catch (error: Exception) {
                    status.value = "Gagal memuat repository: ${error.message ?: "kesalahan jaringan"}"
                } finally {
                    loading.value = false
                }
            }
        }

        LaunchedEffect(Unit) { refresh() }

        ScreenScaffold(
            title = "CloudStream",
            contentWindowInsets = horizontalBottomWindowInsets()
        ) { snackbarHostState ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Repository extension",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Masukkan alamat repo.json CloudStream. AniLib akan membaca metadata repository dan katalog extension.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input.value,
                    onValueChange = { input.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("URL repo.json") },
                    singleLine = true
                )
                Button(
                    onClick = {
                        val candidate = input.value.trim()
                        if (!candidate.startsWith("https://") && !candidate.startsWith("http://")) {
                            status.value = "URL harus diawali http:// atau https://."
                        } else {
                            val current = preferences.getStringSet("urls", emptySet()).orEmpty().toMutableSet()
                            current.add(candidate)
                            preferences.edit().putStringSet("urls", current).apply()
                            input.value = ""
                            refresh()
                        }
                    },
                    enabled = !loading.value && input.value.isNotBlank()
                ) { Text("Tambah repository") }

                Text(status.value, style = MaterialTheme.typography.bodySmall)

                repositories.forEach { repo ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(repo.name, style = MaterialTheme.typography.titleSmall)
                            if (repo.description.isNotBlank()) {
                                Text(repo.description, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                repo.url,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = {
                                val current = preferences.getStringSet("urls", emptySet()).orEmpty().toMutableSet()
                                current.remove(repo.url)
                                preferences.edit().putStringSet("urls", current).apply()
                                refresh()
                            }) { Text("Hapus repository") }
                        }
                    }
                }

                Text("Extension terdeteksi", style = MaterialTheme.typography.titleMedium)
                if (extensions.isEmpty()) {
                    Text(
                        "Belum ada extension yang terdeteksi dari repository yang ditambahkan.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    extensions.forEach { extension ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(extension.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${extension.language} • versi ${extension.version}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    extension.internalName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        if (installed.contains(extension.internalName)) {
                                            scope.launch {
                                                loading.value = true
                                                try {
                                                    val removed = withContext(Dispatchers.IO) {
                                                        CloudStreamRuntime.uninstall(context, extension.internalName)
                                                    }
                                                    if (removed) {
                                                        installed.remove(extension.internalName)
                                                        preferences.edit().putStringSet("installed", installed.toSet()).apply()
                                                        status.value = "${extension.name} dihapus dari AniLib."
                                                    } else {
                                                        status.value = "File extension tidak dapat dihapus."
                                                    }
                                                } finally {
                                                    loading.value = false
                                                }
                                            }
                                        } else if (extension.status == 0) {
                                            status.value = "Extension ini dinonaktifkan oleh repository."
                                        } else {
                                            scope.launch {
                                                loading.value = true
                                                status.value = "Mengunduh ${extension.name}…"
                                                try {
                                                    val file = withContext(Dispatchers.IO) {
                                                        installCloudStreamExtension(context.filesDir, extension)
                                                    }
                                                    if (!installed.contains(extension.internalName)) {
                                                        installed.add(extension.internalName)
                                                    }
                                                    preferences.edit().putStringSet("installed", installed.toSet()).apply()
                                                    status.value = "${extension.name} tersimpan dan hash/manifest telah diverifikasi: ${file.name}."
                                                } catch (error: Exception) {
                                                    status.value = "Gagal memasang ${extension.name}: ${error.message ?: "kesalahan unduhan"}"
                                                } finally {
                                                    loading.value = false
                                                }
                                            }
                                        }
                                    },
                                    enabled = !loading.value && extension.status != 0
                                ) {
                                    Text(if (installed.contains(extension.internalName)) "Hapus" else "Pasang")
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { refresh() }, enabled = !loading.value) {
                        Text(if (loading.value) "Memuat…" else "Muat ulang")
                    }
                }
                Text(
                    "Extension .cs3 adalah kode pihak ketiga dan dapat memakai izin aplikasi. Pasang hanya dari repository yang kamu percaya. File diverifikasi sebelum disimpan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun loadRepository(url: String): CloudStreamRepository? {
    val json = JSONObject(downloadText(url))
    val name = json.optString("name").ifBlank { URL(url).host }
    val description = json.optString("description")
    val pluginLists = json.optJSONArray("pluginLists") ?: JSONArray()
    val plugins = buildList {
        for (index in 0 until pluginLists.length()) {
            val entry = pluginLists.optString(index)
            if (entry.isNotBlank()) add(resolveUrl(url, entry))
        }
    }
    return CloudStreamRepository(url, name, description, plugins)
}

private fun loadExtensions(url: String): List<CloudStreamExtension> {
    val root = JSONArray(downloadText(url))
    return buildList {
        for (index in 0 until root.length()) {
            val item = root.optJSONObject(index) ?: continue
            val name = item.optString("name")
            val internalName = item.optString("internalName").ifBlank { name }
            val pluginUrl = item.optString("url")
            if (name.isNotBlank() && pluginUrl.isNotBlank()) {
                add(
                    CloudStreamExtension(
                        name = name,
                        internalName = internalName,
                        version = item.optInt("version", 0),
                        language = item.optString("language", "unknown"),
                        url = resolveUrl(url, pluginUrl),
                        fileHash = item.optString("fileHash").takeIf { it.isNotBlank() },
                        fileSize = item.optLong("fileSize", 0L).takeIf { it > 0L },
                        status = item.optInt("status", 1),
                        tvTypes = item.optJSONArray("tvTypes")?.let { types ->
                            buildList { for (index in 0 until types.length()) add(types.optString(index)) }
                        }.orEmpty(),
                        description = item.optString("description")
                    )
                )
            }
        }
    }
}

private fun downloadText(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 12000
    connection.readTimeout = 12000
    connection.instanceFollowRedirects = true
    return try {
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

private fun resolveUrl(base: String, child: String): String =
    URL(URL(base), child).toString()


private fun installCloudStreamExtension(
    filesDir: File,
    extension: CloudStreamExtension
): File {
    val bytes = downloadBytes(extension.url)
    extension.fileSize?.let { expected ->
        require(bytes.size.toLong() == expected) {
            "Ukuran file tidak sesuai (diterima ${bytes.size}, diharapkan $expected byte)"
        }
    }
    extension.fileHash?.let { expected ->
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val normalized = expected.removePrefix("sha256-").removePrefix("sha256:")
        require(digest.equals(normalized, ignoreCase = true)) {
            "Hash SHA-256 tidak cocok; file ditolak."
        }
    }

    val directory = File(filesDir, "cloudstream/extensions").apply { mkdirs() }
    val safeName = extension.internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val target = File(directory, "$safeName.cs3")
    val temporary = File(directory, "$safeName.cs3.tmp")
    temporary.writeBytes(bytes)
    try {
        ZipFile(temporary).use { archive ->
            require(archive.getEntry("manifest.json") != null) {
                "File bukan paket CloudStream yang valid (manifest.json tidak ditemukan)."
            }
        }
        if (target.exists()) target.delete()
        check(temporary.renameTo(target)) { "Tidak dapat menyimpan file extension." }
    } catch (error: Exception) {
        temporary.delete()
        throw error
    }
    return target
}

private fun downloadBytes(address: String): ByteArray {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 20000
    connection.readTimeout = 30000
    connection.instanceFollowRedirects = true
    return try {
        require(connection.responseCode in 200..299) {
            "HTTP ${connection.responseCode}"
        }
        val maximumBytes = 100L * 1024L * 1024L
        require(connection.contentLengthLong <= 0L || connection.contentLengthLong <= maximumBytes) {
            "Ukuran extension melebihi batas 100 MB."
        }
        connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= maximumBytes) { "Ukuran extension melebihi batas 100 MB." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    } finally {
        connection.disconnect()
    }
}
