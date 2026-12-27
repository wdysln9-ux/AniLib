package com.revolgenx.anilib.media.data.cloudstream

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import dalvik.system.PathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.jvm.functions.Function1

data class CloudStreamProvider(
    val name: String,
    val language: String
)

data class CloudStreamSearchResult(
    val provider: String,
    val title: String,
    val url: String,
    val poster: String?
)

data class CloudStreamEpisode(
    val provider: String,
    val title: String,
    val episode: Int?,
    val season: Int?,
    val poster: String?,
    val data: String
)

data class CloudStreamVideoLink(
    val provider: String,
    val name: String,
    val url: String,
    val quality: Int,
    val referer: String?,
    val headers: Map<String, String>
)

/**
 * Hosts installed CloudStream .cs3 packages through the public CloudStream API.
 * Extensions are third-party executable code; installation is explicit and files stay in app-private storage.
 */
object CloudStreamRuntime {
    private data class LoadedPlugin(
        val file: File,
        val loader: PathClassLoader,
        val instance: Any
    )

    private val loadedPlugins = ConcurrentHashMap<String, LoadedPlugin>()
    private val loadErrors = ConcurrentHashMap<String, String>()
    @Volatile private var apiInitialized = false

    fun getLoadErrors(): List<String> = loadErrors.entries.map { (name, reason) -> "$name: $reason" }

    suspend fun loadInstalled(context: Context): List<CloudStreamProvider> = withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "cloudstream/extensions")
        var loadedNewPlugin = false
        directory.listFiles { file -> file.isFile && file.extension.equals("cs3", true) }
            .orEmpty()
            .forEach { file ->
                if (loadedPlugins.containsKey(file.absolutePath)) return@forEach
                runCatching { loadPlugin(context, file) }
                    .onSuccess {
                        loadErrors.remove(file.name)
                        loadedNewPlugin = true
                    }
                    .onFailure { loadErrors[file.name] = it.message ?: it.javaClass.simpleName }
            }

        if (loadedNewPlugin || !apiInitialized) {
            runCatching {
                val holder = Class.forName("com.lagradost.cloudstream3.APIHolder")
                val instance = holder.getField("INSTANCE").get(null)
                holder.methods.firstOrNull { it.name == "initAll" && it.parameterCount == 0 }
                    ?.invoke(instance)
            }.onSuccess {
                apiInitialized = true
                loadErrors.remove("runtime")
            }.onFailure {
                loadErrors["runtime"] = it.message ?: it.javaClass.simpleName
            }
        }

        providerInstances().mapNotNull { provider ->
            val name = read(provider, "name")?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val language = read(provider, "lang")?.toString().orEmpty()
            CloudStreamProvider(name, language)
        }.distinctBy { it.name }
    }

    fun uninstall(context: Context, internalName: String): Boolean {
        val safeName = internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(context.filesDir, "cloudstream/extensions/$safeName.cs3")
        val key = file.absolutePath
        val loaded = loadedPlugins.remove(key)
        if (loaded != null) {
            runCatching {
                loaded.instance.javaClass.methods.firstOrNull {
                    it.name == "beforeUnload" && it.parameterCount == 0
                }?.invoke(loaded.instance)
            }
            runCatching {
                val holder = Class.forName("com.lagradost.cloudstream3.APIHolder")
                val instance = holder.getField("INSTANCE").get(null)
                val allProviders = holder.methods.firstOrNull {
                    it.name == "getAllProviders" && it.parameterCount == 0
                }?.invoke(instance) as? MutableList<*>
                val pluginProviders = allProviders?.filter {
                    read(it ?: return@filter false, "sourcePlugin")?.toString() == key
                }.orEmpty()
                pluginProviders.forEach { provider ->
                    if (provider != null) {
                        allProviders?.let { list ->
                            list.javaClass.methods.firstOrNull {
                                it.name == "remove" && it.parameterCount == 1
                            }?.invoke(list, provider)
                        }
                        holder.methods.firstOrNull {
                            it.name == "removePluginMapping" && it.parameterCount == 1
                        }?.invoke(instance, provider)
                    }
                }
            }
            runCatching {
                val extractorClass = Class.forName("com.lagradost.cloudstream3.utils.ExtractorApiKt")
                val extractors = extractorClass.methods.firstOrNull {
                    it.name == "getExtractorApis" && it.parameterCount == 0
                }?.invoke(null) as? MutableList<*>
                val pluginExtractors = extractors?.filter {
                    read(it ?: return@filter false, "sourcePlugin")?.toString() == key
                }.orEmpty()
                pluginExtractors.forEach { extractor ->
                    if (extractor != null) {
                        extractors?.javaClass?.methods?.firstOrNull {
                            it.name == "remove" && it.parameterCount == 1
                        }?.invoke(extractors, extractor)
                    }
                }
            }
            apiInitialized = false
        }
        if (!file.exists()) return loaded != null
        file.setWritable(true)
        return file.delete()
    }

    suspend fun search(query: String, providerName: String? = null): List<CloudStreamSearchResult> {
        if (isAdultMarked(query)) return emptyList()
        return coroutineScope {
            val providers = providerInstances().filter { provider ->
                providerName == null || read(provider, "name")?.toString() == providerName
            }
            val gate = Semaphore(4)
            providers.map { provider ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val providerNameValue = read(provider, "name")?.toString() ?: return@withPermit emptyList()
                        if (isAdultMarked(providerNameValue)) return@withPermit emptyList()
                        runCatching {
                            val raw = withTimeout(10000) {
                                invokeSuspend(provider, "search", query) as? List<*> ?: emptyList<Any>()
                            }
                            raw.mapNotNull { item ->
                                if (item == null) return@mapNotNull null
                                val title = read(item, "name")?.toString().orEmpty()
                                val url = read(item, "url")?.toString().orEmpty()
                                if (title.isBlank() || url.isBlank() || isAdultMarked(title)) null
                                else CloudStreamSearchResult(
                                    provider = providerNameValue,
                                    title = title,
                                    url = url,
                                    poster = read(item, "posterUrl")?.toString()
                                )
                            }
                        }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll().flatten()
        }
    }

    suspend fun episodes(result: CloudStreamSearchResult): List<CloudStreamEpisode> = withContext(Dispatchers.IO) {
        val provider = providerInstances().firstOrNull {
            read(it, "name")?.toString() == result.provider
        } ?: return@withContext emptyList()
        val response = withTimeout(20000) {
            invokeSuspend(provider, "load", result.url)
        } ?: return@withContext emptyList()
        val rawEpisodes = read(response, "episodes") as? List<*> ?: return@withContext emptyList()
        rawEpisodes.mapNotNull { item ->
            if (item == null) return@mapNotNull null
            val data = read(item, "data")?.toString().orEmpty()
            if (data.isBlank()) return@mapNotNull null
            CloudStreamEpisode(
                provider = result.provider,
                title = read(item, "name")?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Episode ${read(item, "episode") ?: ""}",
                episode = (read(item, "episode") as? Number)?.toInt(),
                season = (read(item, "season") as? Number)?.toInt(),
                poster = read(item, "posterUrl")?.toString() ?: result.poster,
                data = data
            )
        }
    }

    suspend fun resolve(episode: CloudStreamEpisode): List<CloudStreamVideoLink> = withContext(Dispatchers.IO) {
        val provider = providerInstances().firstOrNull {
            read(it, "name")?.toString() == episode.provider
        } ?: return@withContext emptyList()
        val response = mutableListOf<CloudStreamVideoLink>()
        val subtitleCallback = object : Function1<Any?, Unit> {
            override fun invoke(subtitle: Any?) = Unit
        }
        val linkCallback = object : Function1<Any?, Unit> {
            override fun invoke(link: Any?) {
                if (link != null) {
                    @Suppress("UNCHECKED_CAST")
                    val headers = read(link, "headers") as? Map<String, String> ?: emptyMap()
                    val url = read(link, "url")?.toString().orEmpty()
                    if (url.isNotBlank()) {
                        response.add(
                            CloudStreamVideoLink(
                                provider = episode.provider,
                                name = read(link, "name")?.toString().orEmpty(),
                                url = url,
                                quality = (read(link, "quality") as? Number)?.toInt() ?: 0,
                                referer = read(link, "referer")?.toString(),
                                headers = headers
                            )
                        )
                    }
                }
            }
        }
        withTimeout(25000) {
            invokeSuspend(provider, "loadLinks", episode.data, false, subtitleCallback, linkCallback)
        }
        response.sortedByDescending { it.quality }
    }

    private fun loadPlugin(context: Context, file: File) {
        val manifestText = ZipFile(file).use { archive ->
            val entry = archive.getEntry("manifest.json")
                ?: error("manifest.json tidak ditemukan")
            archive.getInputStream(entry).bufferedReader().use { it.readText() }
        }
        val manifest = JSONObject(manifestText)
        val className = manifest.optString("pluginClassName")
        require(className.isNotBlank()) { "pluginClassName tidak ditemukan" }

        file.setReadOnly()
        val loader = PathClassLoader(file.absolutePath, context.classLoader)
        val pluginClass = loader.loadClass(className)
        val plugin = pluginClass.getDeclaredConstructor().newInstance()
        if (manifest.optBoolean("requiresResources", false)) {
            runCatching {
                val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
                AssetManager::class.java.getMethod("addAssetPath", String::class.java)
                    .invoke(assets, file.absolutePath)
                val resources = Resources(assets, context.resources.displayMetrics, context.resources.configuration)
                pluginClass.methods.firstOrNull {
                    it.name == "setResources" && it.parameterCount == 1
                }?.invoke(plugin, resources)
            }
        }
        runCatching {
            pluginClass.methods.firstOrNull {
                it.name == "setFilename" && it.parameterCount == 1
            }?.invoke(plugin, file.absolutePath)
        }

        val contextLoad = pluginClass.methods.firstOrNull {
            it.name == "load" && it.parameterCount == 1 &&
                Context::class.java.isAssignableFrom(it.parameterTypes[0])
        }
        if (contextLoad != null) {
            contextLoad.invoke(plugin, context)
        } else {
            pluginClass.methods.firstOrNull { it.name == "load" && it.parameterCount == 0 }
                ?.invoke(plugin)
        }
        loadedPlugins[file.absolutePath] = LoadedPlugin(file, loader, plugin)
    }

    private fun providerInstances(): List<Any> = runCatching {
        val holder = Class.forName("com.lagradost.cloudstream3.APIHolder")
        val instance = holder.getField("INSTANCE").get(null)
        val providers = holder.methods.firstOrNull {
            it.name == "getAllProviders" && it.parameterCount == 0
        }?.invoke(instance) as? List<*>
        providers?.filterNotNull()?.filter { provider ->
            val types = read(provider, "supportedTypes") as? Iterable<*>
            val supportsAnime = types?.any {
                it?.toString()?.equals("Anime", ignoreCase = true) == true ||
                    it?.toString()?.equals("OVA", ignoreCase = true) == true
            } == true
            supportsAnime && !isAdultMarked(read(provider, "name")?.toString().orEmpty())
        } ?: emptyList()
    }.getOrDefault(emptyList())

    private suspend fun invokeSuspend(target: Any, name: String, vararg args: Any?): Any? =
        suspendCoroutine { continuation ->
            val method = target.javaClass.methods.firstOrNull { candidate ->
                candidate.name == name &&
                    candidate.parameterCount == args.size + 1 &&
                    Continuation::class.java.isAssignableFrom(candidate.parameterTypes.last())
            } ?: run {
                continuation.resumeWithException(
                    NoSuchMethodException("CloudStream provider method $name was not found")
                )
                return@suspendCoroutine
            }
            try {
                val parameters = args.toMutableList()
                parameters.add(continuation)
                val result = method.invoke(target, *parameters.toTypedArray())
                if (result !== COROUTINE_SUSPENDED) continuation.resume(result)
            } catch (error: Throwable) {
                val cause = (error as? InvocationTargetException)?.targetException ?: error
                continuation.resumeWithException(cause)
            }
        }

    private fun isAdultMarked(value: String): Boolean =
        listOf("hentai", "adult", "porn", "erotic", "nsfw").any { value.contains(it, ignoreCase = true) }

    private fun read(instance: Any, property: String): Any? = runCatching {
        val suffix = property.replaceFirstChar { it.uppercase() }
        instance.javaClass.methods.firstOrNull {
            (it.name == "get$suffix" || it.name == "is$suffix") && it.parameterCount == 0
        }?.invoke(instance)
    }.getOrNull()
}
