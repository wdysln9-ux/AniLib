package com.revolgenx.anilib.media.ui.screen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.revolgenx.anilib.common.ext.localContext
import com.revolgenx.anilib.common.ext.localSnackbarHostState
import com.revolgenx.anilib.common.ui.component.card.Card
import com.revolgenx.anilib.common.ui.component.image.ImageAsync
import com.revolgenx.anilib.common.ui.component.image.ImageOptions
import com.revolgenx.anilib.common.ui.component.text.MediumText
import com.revolgenx.anilib.common.ui.component.text.SemiBoldText
import com.revolgenx.anilib.common.ui.screen.state.ResourceScreen
import com.revolgenx.anilib.media.data.cloudstream.CloudStreamEpisode
import com.revolgenx.anilib.media.data.cloudstream.CloudStreamProvider
import com.revolgenx.anilib.media.data.cloudstream.CloudStreamRuntime
import com.revolgenx.anilib.media.data.cloudstream.CloudStreamSearchResult
import com.revolgenx.anilib.media.ui.model.MediaModel
import com.revolgenx.anilib.media.ui.viewmodel.MediaViewModel
import kotlinx.coroutines.launch

@Composable
fun MediaWatchScreen(viewModel: MediaViewModel) {
    val context = localContext()
    val snackbarHostState = localSnackbarHostState()
    val scope = rememberCoroutineScope()
    val providers = remember { mutableStateListOf<CloudStreamProvider>() }
    val episodes = remember { mutableStateListOf<CloudStreamEpisode>() }
    val searchResults = remember { mutableStateListOf<CloudStreamSearchResult>() }
    val loading = remember { mutableStateOf(false) }
    val sourcePicker = remember { mutableStateOf(false) }
    val providerMenu = remember { mutableStateOf(false) }
    val selectedProvider = remember { mutableStateOf<String?>(null) }
    val selectedTitle = remember { mutableStateOf<String?>(null) }
    val searchQuery = remember { mutableStateOf("") }
    val status = remember { mutableStateOf("Mencari sumber anime…") }

    LaunchedEffect(viewModel.openSourcePicker.value) {
        if (viewModel.openSourcePicker.value) {
            sourcePicker.value = true
            viewModel.openSourcePicker.value = false
        }
    }

    ResourceScreen(viewModel = viewModel) { media ->
        LaunchedEffect(media.id) {
            providers.clear()
            episodes.clear()
            searchResults.clear()
            selectedTitle.value = null
            if (media.isAdult) {
                status.value = "Sumber streaming tidak tersedia untuk media yang dibatasi usia."
                return@LaunchedEffect
            }
            loading.value = true
            try {
                providers.addAll(CloudStreamRuntime.loadInstalled(context))
                if (providers.isEmpty()) {
                    val errors = CloudStreamRuntime.getLoadErrors()
                    status.value = if (errors.isNotEmpty()) {
                        "Extension gagal dimuat: ${errors.take(2).joinToString("; ")}"
                    } else {
                        "Belum ada extension anime terpasang. Tambahkan repository dan pasang extension di Pengaturan > CloudStream."
                    }
                    return@LaunchedEffect
                }

                val aliases = buildList {
                    media.title?.romaji?.let(::add)
                    media.title?.english?.let(::add)
                    media.title?.native?.let(::add)
                    media.title?.userPreferred?.let(::add)
                    media.synonyms.orEmpty().take(3).forEach(::add)
                }.filter { it.isNotBlank() }.distinctBy { normalizeTitle(it) }

                var bestMatch: CloudStreamSearchResult? = null
                var bestScore = 0.0
                for (alias in aliases) {
                    val candidates = CloudStreamRuntime.search(alias)
                    candidates.forEach { candidate ->
                        val score = titleMatchScore(alias, candidate.title)
                        if (score > bestScore) {
                            bestScore = score
                            bestMatch = candidate
                        }
                    }
                    if (bestScore >= 0.96) break
                }
                val matched = bestMatch?.takeIf { bestScore >= 0.68 }

                if (matched == null) {
                    status.value = "Anime belum ditemukan otomatis. Pilih Sumber untuk mencari manual."
                } else {
                    selectedProvider.value = matched.provider
                    selectedTitle.value = matched.title
                    episodes.addAll(CloudStreamRuntime.episodes(matched))
                    status.value = if (episodes.isEmpty()) {
                        "Judul ditemukan di ${matched.provider}, tetapi daftar episode kosong."
                    } else {
                        "${matched.title} • ${matched.provider} • ${episodes.size} episode"
                    }
                }
            } catch (error: Exception) {
                status.value = "Gagal memuat sumber: ${error.message ?: "kesalahan runtime"}"
            } finally {
                loading.value = false
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = {
                    sourcePicker.value = !sourcePicker.value
                    if (sourcePicker.value) {
                        searchQuery.value = media.title?.romaji
                            ?: media.title?.english
                            ?: media.title?.userPreferred.orEmpty()
                    }
                }) {
                    Text("Sumber")
                }
            }

            Text(status.value, style = MaterialTheme.typography.bodySmall)

            if (loading.value) {
                CircularProgressIndicator()
            }

            if (sourcePicker.value) {
                Text("Pilih provider", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { providerMenu.value = true }) {
                    Text(selectedProvider.value ?: "Semua provider anime")
                }
                DropdownMenu(
                    expanded = providerMenu.value,
                    onDismissRequest = { providerMenu.value = false }
                ) {
                    TextButton(onClick = {
                        selectedProvider.value = null
                        providerMenu.value = false
                    }) { Text("Semua provider anime") }
                    providers.forEach { provider ->
                        DropdownMenuItem(
                            text = { Text(provider.name) },
                            onClick = {
                                selectedProvider.value = provider.name
                                providerMenu.value = false
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = searchQuery.value,
                    onValueChange = { searchQuery.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Cari judul di provider") },
                    singleLine = true
                )
                Button(
                    onClick = {
                        scope.launch {
                            loading.value = true
                            try {
                                searchResults.clear()
                                searchResults.addAll(
                                    CloudStreamRuntime.search(
                                        searchQuery.value.trim(),
                                        selectedProvider.value
                                    )
                                )
                                status.value = "${searchResults.size} hasil ditemukan."
                            } catch (error: Exception) {
                                status.value = "Pencarian gagal: ${error.message ?: "kesalahan provider"}"
                            } finally {
                                loading.value = false
                            }
                        }
                    },
                    enabled = !loading.value && searchQuery.value.isNotBlank()
                ) { Text("Cari") }

                searchResults.forEach { result ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                loading.value = true
                                try {
                                    selectedProvider.value = result.provider
                                    selectedTitle.value = result.title
                                    episodes.clear()
                                    episodes.addAll(CloudStreamRuntime.episodes(result))
                                    sourcePicker.value = false
                                    status.value = "${result.title} • ${result.provider} • ${episodes.size} episode"
                                } catch (error: Exception) {
                                    status.value = "Gagal membuka judul: ${error.message ?: "kesalahan provider"}"
                                } finally {
                                    loading.value = false
                                }
                            }
                        }
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            SemiBoldText(result.title)
                            MediumText(result.provider, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            selectedTitle.value?.let { title ->
                Text(title, style = MaterialTheme.typography.titleMedium)
            }

            episodes.forEach { episode ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            loading.value = true
                            try {
                                val links = CloudStreamRuntime.resolve(episode)
                                val link = links.firstOrNull()
                                if (link == null) {
                                    snackbarHostState.showSnackbar("Provider tidak menemukan link video untuk episode ini.")
                                } else {
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(Uri.parse(link.url), "video/*")
                                        setPackage("is.xyz.mpv")
                                        putExtra(Intent.EXTRA_TITLE, episode.title)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Putar dengan MPV"))
                                }
                            } catch (error: Exception) {
                                snackbarHostState.showSnackbar(
                                    "MPV belum terpasang atau link tidak dapat diputar: ${error.message ?: "kesalahan pemutar"}"
                                )
                            } finally {
                                loading.value = false
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        episode.poster?.let { poster ->
                            ImageAsync(
                                imageUrl = poster,
                                imageOptions = ImageOptions(),
                                modifier = Modifier.weight(0.28f)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            SemiBoldText(episode.title)
                            MediumText(
                                listOfNotNull(
                                    episode.season?.let { "Season $it" },
                                    episode.episode?.let { "Episode $it" },
                                    episode.provider
                                ).joinToString(" • "),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun normalizeTitle(value: String): String =
    value.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

private fun titleMatchScore(first: String, second: String): Double {
    val a = normalizeTitle(first)
    val b = normalizeTitle(second)
    if (a.isBlank() || b.isBlank()) return 0.0
    if (a == b) return 1.0
    if (a.contains(b) || b.contains(a)) return 0.86
    val left = a.split(" ").filter { it.isNotBlank() }.toSet()
    val right = b.split(" ").filter { it.isNotBlank() }.toSet()
    if (left.isEmpty() || right.isEmpty()) return 0.0
    return left.intersect(right).size.toDouble() / left.union(right).size.toDouble()
}

