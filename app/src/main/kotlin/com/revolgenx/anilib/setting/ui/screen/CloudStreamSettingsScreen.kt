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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
    val url: String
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
                    "Catatan: katalog repository sudah tersedia, tetapi pemuatan dan eksekusi file plugin .cs3 serta pemutar MPV belum aktif pada tahap ini.",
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
                        url = resolveUrl(url, pluginUrl)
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
