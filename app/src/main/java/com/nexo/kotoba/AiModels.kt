package com.nexo.kotoba

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

enum class ChatFormat { CHATML, GEMMA }

data class AiModelSpec(
    val id: String,
    val name: String,
    val badge: String,
    val sizeMb: Int,
    val expectedBytes: Long,
    val minRamGb: Int,
    val chatFormat: ChatFormat,
    val description: String,
    val strengths: String,
    val url: String,
    val fileName: String,
    val recommended: Boolean = false
)

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Downloading(
        val modelId: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long
    ) : DownloadState() {
        val progress: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
        val percent: Int get() = (progress * 100f).toInt().coerceIn(0, 100)
    }
    data class Verifying(val modelId: String) : DownloadState()
    data class Error(val modelId: String, val message: String) : DownloadState()
}

object AiModelCatalog {
    val models: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "gemma3-270m",
            name = "Gemma 3 270M Multilingual",
            badge = "230 MB · Recommended (All 12 Languages)",
            sizeMb = 230,
            expectedBytes = 241_574_688L,
            minRamGb = 3,
            chatFormat = ChatFormat.GEMMA,
            description = "Google's compact Gemma 3 Instruct model with 256k multilingual vocabulary supporting Hindi, Japanese, Arabic, Spanish, French, German, Bengali, Tamil, Telugu, Urdu, Kannada & English.",
            strengths = "All 12 languages, AI Tutor chat & examples",
            url = "https://huggingface.co/bartowski/google_gemma-3-270m-it-GGUF/resolve/main/google_gemma-3-270m-it-Q4_0.gguf",
            fileName = "google_gemma-3-270m-it-Q4_0.gguf",
            recommended = true
        ),
        AiModelSpec(
            id = "smollm2-135m",
            name = "SmolLM2 135M Compact",
            badge = "138 MB · Fastest (English)",
            sizeMb = 138,
            expectedBytes = 144_811_360L,
            minRamGb = 2,
            chatFormat = ChatFormat.CHATML,
            description = "Ultra-lightweight 138 MB model. Best for learning English on low-RAM phones (2GB+).",
            strengths = "Fast English examples, quizzes & low RAM",
            url = "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q8_0.gguf",
            fileName = "SmolLM2-135M-Instruct-Q8_0.gguf"
        ),
        AiModelSpec(
            id = "smollm2-360m",
            name = "SmolLM2 360M English Coach",
            badge = "208 MB · Balanced (English)",
            sizeMb = 208,
            expectedBytes = 218_674_080L,
            minRamGb = 3,
            chatFormat = ChatFormat.CHATML,
            description = "Balanced 208 MB model tuned for crisp English sentences, grammar explanations & English tutor chat.",
            strengths = "English grammar, examples & conversation",
            url = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q3_K_S.gguf",
            fileName = "SmolLM2-360M-Instruct-Q3_K_S.gguf"
        ),
        AiModelSpec(
            id = "qwen25-0.5b",
            name = "Qwen 2.5 0.5B Multilingual Pro",
            badge = "323 MB · High Quality (All Languages)",
            sizeMb = 323,
            expectedBytes = 338_263_456L,
            minRamGb = 4,
            chatFormat = ChatFormat.CHATML,
            description = "Strongest multilingual reasoning & translation across European, Asian & Indian languages for phones with 4GB+ RAM.",
            strengths = "Best accuracy across all 12 languages",
            url = "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q3_K_S.gguf",
            fileName = "Qwen2.5-0.5B-Instruct-Q3_K_S.gguf"
        )
    )

    fun byId(id: String): AiModelSpec = models.firstOrNull { it.id == id } ?: models.first()
}

object ModelManager {

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private val _installedIds = MutableStateFlow<Set<String>>(emptySet())
    val installedIds: StateFlow<Set<String>> = _installedIds.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    fun modelsDir(ctx: Context): File = File(ctx.filesDir, "ai_models").apply { mkdirs() }

    fun fileFor(ctx: Context, spec: AiModelSpec): File = File(modelsDir(ctx), spec.fileName)

    fun partFileFor(ctx: Context, spec: AiModelSpec): File = File(modelsDir(ctx), spec.fileName + ".part")

    fun isSupportedAbi(): Boolean =
        Build.SUPPORTED_ABIS.any {
            it.equals("arm64-v8a", ignoreCase = true) || it.equals("x86_64", ignoreCase = true)
        }

    fun totalRamGb(ctx: Context): Double {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.totalMem / (1024.0 * 1024.0 * 1024.0)
        } catch (_: Exception) {
            4.0
        }
    }

    fun availRamMb(ctx: Context): Long {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.availMem / (1024L * 1024L)
        } catch (_: Exception) {
            1024L
        }
    }

    fun refreshInstalled(ctx: Context) {
        val dir = modelsDir(ctx)
        val present = AiModelCatalog.models
            .filter { spec ->
                val f = File(dir, spec.fileName)
                f.exists() && isValidGgufHeader(f) && f.length() > 20_000_000L
            }
            .map { it.id }
            .toSet()
        _installedIds.value = present
    }

    fun isInstalled(ctx: Context, spec: AiModelSpec): Boolean {
        val f = fileFor(ctx, spec)
        return f.exists() && isValidGgufHeader(f) && f.length() > 20_000_000L
    }

    fun firstInstalledSpec(ctx: Context, preferredId: String): AiModelSpec? {
        val pref = AiModelCatalog.models.firstOrNull { it.id == preferredId && isInstalled(ctx, it) }
        if (pref != null) return pref
        return AiModelCatalog.models.firstOrNull { isInstalled(ctx, it) }
    }

    fun isValidGgufHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 16) return false
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val magic = ByteArray(4)
                if (raf.read(magic) != 4) return false
                magic[0] == 'G'.code.toByte() &&
                    magic[1] == 'G'.code.toByte() &&
                    magic[2] == 'U'.code.toByte() &&
                    magic[3] == 'F'.code.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        _downloadState.value = DownloadState.Idle
    }

    suspend fun deleteModel(ctx: Context, spec: AiModelSpec) = withContext(Dispatchers.IO) {
        if (AiEngine.loadedModelId == spec.id) {
            AiEngine.unload()
        }
        fileFor(ctx, spec).delete()
        partFileFor(ctx, spec).delete()
        refreshInstalled(ctx)
    }

    suspend fun download(
        ctx: Context,
        spec: AiModelSpec,
        onComplete: suspend (AiModelSpec) -> Unit = {}
    ) {
        val appCtx = ctx.applicationContext
        withContext(Dispatchers.IO) {
            activeJob = kotlin.coroutines.coroutineContext[Job]
            val target = fileFor(appCtx, spec)
            val part = partFileFor(appCtx, spec)
            try {
                if (isInstalled(appCtx, spec)) {
                    refreshInstalled(appCtx)
                    _downloadState.value = DownloadState.Idle
                    onComplete(spec)
                    return@withContext
                }

                var existingBytes = if (part.exists()) part.length() else 0L
                if (existingBytes > spec.expectedBytes) {
                    part.delete()
                    existingBytes = 0L
                }

                var conn = openConnection(spec.url, existingBytes)
                var code = conn.responseCode
                var hops = 0
                while (code in 300..399 && hops < 8) {
                    val loc = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    val resolved = URL(URL(spec.url), loc).toString()
                    conn = openConnection(resolved, existingBytes)
                    code = conn.responseCode
                    hops++
                }

                if (code == 416) {
                    conn.disconnect()
                    part.delete()
                    existingBytes = 0L
                    conn = openConnection(spec.url, 0L)
                    code = conn.responseCode
                }

                if (code !in 200..299) {
                    conn.disconnect()
                    _downloadState.value = DownloadState.Error(
                        spec.id,
                        "Download failed (HTTP $code). Check your internet connection and retry."
                    )
                    return@withContext
                }

                val append = code == 206 && existingBytes > 0L
                if (!append) existingBytes = 0L
                val remaining = conn.contentLengthLong
                val total = when {
                    append && remaining > 0 -> existingBytes + remaining
                    !append && remaining > 0 -> remaining
                    else -> spec.expectedBytes
                }

                var downloaded = existingBytes
                var lastTickTime = System.currentTimeMillis()
                var bytesSinceTick = 0L
                var speed = 0L

                _downloadState.value = DownloadState.Downloading(spec.id, downloaded, total, 0L)

                conn.inputStream.use { input ->
                    FileOutputStream(part, append).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            bytesSinceTick += read
                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTickTime
                            if (elapsed >= 350L) {
                                speed = (bytesSinceTick * 1000L) / elapsed.coerceAtLeast(1L)
                                lastTickTime = now
                                bytesSinceTick = 0L
                                _downloadState.value = DownloadState.Downloading(
                                    modelId = spec.id,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    speedBytesPerSec = speed
                                )
                            }
                        }
                        output.flush()
                    }
                }
                conn.disconnect()

                _downloadState.value = DownloadState.Verifying(spec.id)
                if (!isValidGgufHeader(part) || part.length() < 20_000_000L) {
                    part.delete()
                    _downloadState.value = DownloadState.Error(
                        spec.id,
                        "Downloaded file failed GGUF integrity check. Please try again."
                    )
                    return@withContext
                }

                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }

                refreshInstalled(appCtx)
                _downloadState.value = DownloadState.Idle
                onComplete(spec)
            } catch (ce: CancellationException) {
                _downloadState.value = DownloadState.Idle
                throw ce
            } catch (e: Exception) {
                _downloadState.value = DownloadState.Error(
                    spec.id,
                    e.message ?: "Network error while downloading model."
                )
            } finally {
                activeJob = null
            }
        }
    }

    private fun openConnection(url: String, offset: Long): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "Kotoba-Android/2.0")
            if (offset > 0L) {
                setRequestProperty("Range", "bytes=$offset-")
            }
        }

    fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 100) "${mb.toInt()} MB" else String.format("%.1f MB", mb)
    }
}
