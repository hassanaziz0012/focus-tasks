package app.focustasks.feature.update

import app.focustasks.core.AppDispatchers
import app.focustasks.core.JsonStore
import app.focustasks.core.TimeSource
import app.focustasks.data.settings.SettingsRepository
import app.focustasks.domain.update.ParsedRelease
import app.focustasks.domain.update.ReleaseInfo
import app.focustasks.domain.update.SemVer
import app.focustasks.domain.update.apkName
import app.focustasks.domain.update.parseChecksum
import app.focustasks.domain.update.parseRelease
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** What the updater remembers between processes. */
@Serializable
data class UpdaterData(
    val apiUrl: String = "",
    val etag: String? = null,
    val release: ReleaseInfo? = null,
    val lastCheckedAt: Long? = null,
    val backoffUntil: Long = 0,
    val snoozedVersion: String? = null,
    val snoozedUntil: Long = 0,
    val notifiedVersion: String? = null,
    /** Hash of the downloaded file of [release] once it passed every check. */
    val verifiedSha: String? = null,
)

/** Checks GitHub for a newer release, downloads it, verifies it and hands it to the system installer. */
class UpdateManager(
    private val apiBaseUrl: String,
    private val repo: String,
    private val directory: File,
    private val http: UpdateHttp,
    private val inspector: ApkInspector,
    private val installer: ApkInstaller,
    private val store: JsonStore<UpdaterData>,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    private val scope: CoroutineScope,
    private val dispatchers: AppDispatchers,
    private val debugBuild: () -> Boolean,
    private val freeSpace: (File) -> Long = { it.usableSpace },
) : Updater {
    private val mutableState = MutableStateFlow(UpdateState(installedVersion = ""))
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()

    private val mutablePrompt = MutableStateFlow(false)

    /** Whether to show the "new version" dialog over the current screen. */
    val prompt: StateFlow<Boolean> = mutablePrompt.asStateFlow()

    override val availableVersion: StateFlow<String?> =
        combine(mutableState, settings.settings) { state, settings ->
            state.release?.version?.takeIf { it != settings.update.skippedVersion }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    private val checkMutex = Mutex()
    private var download: Job? = null

    /** Brings back what was known before the process died. Safe to call often. */
    suspend fun restore() = checkMutex.withLock { restoreLocked() }

    private suspend fun restoreLocked() = withContext(dispatchers.io) {
        if (state.value.stage == UpdateStage.DOWNLOADING || state.value.stage == UpdateStage.VERIFYING) return@withContext
        val installed = inspector.installed()
        val data = store.get().takeIf { it.apiUrl == apiBaseUrl } ?: UpdaterData()
        val release = data.release?.takeIf { newer(it, installed) }
        // After an update, or when a newer release replaced it, old downloads are useless.
        val keep = release?.let { setOf(apkName(it.version), "${apkName(it.version)}.part") }.orEmpty()
        directory.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        val file = release?.let { File(directory, apkName(it.version)) }
        val ready = file != null && file.isFile && data.verifiedSha != null && sha256(file) == data.verifiedSha
        mutableState.update {
            // A download that started meanwhile owns the state.
            if (it.stage == UpdateStage.DOWNLOADING || it.stage == UpdateStage.VERIFYING) return@update it
            it.copy(
                installedVersion = installed.versionName,
                release = release,
                stage = when {
                    !ready -> UpdateStage.IDLE
                    it.stage == UpdateStage.NEEDS_PERMISSION -> it.stage
                    else -> UpdateStage.READY
                },
                lastCheckedAt = data.lastCheckedAt,
                debugBuild = debugBuild(),
            )
        }
    }

    /** The check when the app is opened: at most one request an hour, and a dialog if there is news. */
    suspend fun checkOnLaunch() {
        if (!settings.settings.value.update.autoCheck) return
        restore()
        val last = store.get().takeIf { it.apiUrl == apiBaseUrl }?.lastCheckedAt
        if (last == null || time.nowMillis() - last !in 0 until LAUNCH_INTERVAL) check(manual = false)
        offer()
    }

    private suspend fun offer() {
        val release = state.value.release ?: return
        val data = store.get()
        val snoozed = data.snoozedVersion == release.version && time.nowMillis() < data.snoozedUntil
        if (!snoozed && release.version != settings.settings.value.update.skippedVersion) mutablePrompt.value = true
    }

    /**
     * Asks GitHub for the latest release. Errors are only shown for a [manual] check.
     * Returns the newer release, if one is known.
     */
    suspend fun check(manual: Boolean): ReleaseInfo? = checkMutex.withLock {
        restoreLocked()
        mutableState.update { it.copy(checking = true, error = null) }
        val error = try {
            withContext(dispatchers.io) { fetch() }
        } finally {
            mutableState.update { it.copy(checking = false) }
        }
        restoreLocked()
        if (manual && error != null) mutableState.update { it.copy(error = error) }
        state.value.release
    }

    private suspend fun fetch(): UpdateError? {
        val data = store.get().takeIf { it.apiUrl == apiBaseUrl } ?: UpdaterData(apiUrl = apiBaseUrl)
        if (time.nowMillis() < data.backoffUntil) return UpdateError.RateLimited(data.backoffUntil)
        return try {
            val headers = buildMap {
                put("Accept", "application/vnd.github+json")
                put("X-GitHub-Api-Version", "2022-11-28")
                if (data.etag != null) put("If-None-Match", data.etag)
            }
            val connection = http.get("$apiBaseUrl/repos/$repo/releases/latest", headers)
            try {
                answer(connection)
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            networkError(e)
        }
    }

    private suspend fun answer(connection: HttpURLConnection): UpdateError? {
        val now = time.nowMillis()
        when (val code = connection.responseCode) {
            HttpURLConnection.HTTP_OK -> {
                val etag = connection.getHeaderField("ETag")
                val release = when (val parsed = parseRelease(readText(connection, MAX_JSON))) {
                    is ParsedRelease.Ok -> parsed.release
                    ParsedRelease.Ignored -> null
                    ParsedRelease.NoApk -> return UpdateError.NoApk
                    ParsedRelease.Malformed -> return UpdateError.BadResponse
                }
                saveCheck(now) { it.copy(etag = etag, release = release, verifiedSha = it.verifiedSha.takeIf { _ -> release == it.release }) }
            }
            HttpURLConnection.HTTP_NOT_MODIFIED -> saveCheck(now) { it }
            HttpURLConnection.HTTP_NOT_FOUND -> {
                saveCheck(now) { it.copy(etag = null, release = null, verifiedSha = null) }
                return UpdateError.NotFound
            }
            HttpURLConnection.HTTP_FORBIDDEN, HTTP_TOO_MANY_REQUESTS -> {
                val until = backoffUntil(connection, now)
                save { it.copy(backoffUntil = until) }
                return UpdateError.RateLimited(until)
            }
            else -> return UpdateError.Server(code)
        }
        return null
    }

    /** When GitHub will answer again: its own headers, else an hour. Never more than a day. */
    private fun backoffUntil(connection: HttpURLConnection, now: Long): Long {
        val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()?.let { now + it * 1000 }
        val reset = connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
            ?.takeIf { connection.getHeaderField("X-RateLimit-Remaining") == "0" }
            ?.let { it * 1000 }
        return (retryAfter ?: reset ?: (now + HOUR)).coerceIn(now + MINUTE, now + 24 * HOUR)
    }

    private suspend fun saveCheck(now: Long, change: (UpdaterData) -> UpdaterData) =
        save { change(it).copy(lastCheckedAt = now, backoffUntil = 0) }

    /** Changes what is stored now: a download or "Later" may have written while GitHub was answering. */
    private suspend fun save(change: (UpdaterData) -> UpdaterData) {
        store.update { change(if (it.apiUrl == apiBaseUrl) it else UpdaterData(apiUrl = apiBaseUrl)) }
    }

    /** Downloads the known release, continuing a partial file, then verifies it. */
    fun startDownload(): Job {
        val previous = download
        mutablePrompt.value = false
        return scope.launch {
            previous?.cancelAndJoin()
            restore()
            val release = state.value.release ?: return@launch
            if (state.value.debugBuild || state.value.stage != UpdateStage.IDLE) return@launch
            mutableState.update { it.copy(stage = UpdateStage.DOWNLOADING, downloaded = 0, total = release.apkSize, error = null) }
            val error = try {
                withContext(dispatchers.io) { fetchApk(release) }
            } catch (e: IOException) {
                if (directory.exists() && freeSpace(directory) < SPACE_MARGIN) UpdateError.NoSpace else networkError(e)
            }
            mutableState.update {
                it.copy(stage = if (error == null) UpdateStage.READY else UpdateStage.IDLE, error = error)
            }
        }.also { download = it }
    }

    /** Stops and forgets the partial file. */
    fun cancelDownload() {
        val job = download ?: return
        mutableState.update { it.copy(stage = UpdateStage.IDLE, downloaded = 0, error = null) }
        download = scope.launch {
            job.cancelAndJoin()
            withContext(dispatchers.io) { directory.listFiles()?.forEach { it.delete() } }
            mutableState.update { it.copy(stage = UpdateStage.IDLE, downloaded = 0) }
        }
    }

    private suspend fun fetchApk(release: ReleaseInfo): UpdateError? {
        directory.mkdirs()
        val name = apkName(release.version)
        val part = File(directory, "$name.part")
        val target = File(directory, name)

        val checksum = http.get(release.checksumUrl)
        val expected = try {
            if (checksum.responseCode != HttpURLConnection.HTTP_OK) return UpdateError.Server(checksum.responseCode)
            parseChecksum(readText(checksum, MAX_CHECKSUM), name) ?: return UpdateError.Checksum
        } finally {
            checksum.disconnect()
        }

        var have = part.length()
        if (release.apkSize in 1..have) {
            part.delete()
            have = 0
        }
        if (freeSpace(directory) < (release.apkSize - have).coerceAtLeast(0) + SPACE_MARGIN) return UpdateError.NoSpace

        val headers = buildMap {
            put("Accept", "application/octet-stream")
            put("Accept-Encoding", "identity")
            if (have > 0) put("Range", "bytes=$have-")
        }
        val connection = http.get(release.apkUrl, headers)
        try {
            val code = connection.responseCode
            val resumed = code == HttpURLConnection.HTTP_PARTIAL &&
                connection.getHeaderField("Content-Range")?.startsWith("bytes $have-") == true
            if (!resumed && code != HttpURLConnection.HTTP_OK) {
                // The partial file does not fit what the server has: start over next time.
                part.delete()
                return UpdateError.Server(code)
            }
            if (!resumed) have = 0
            connection.inputStream.use { input ->
                FileOutputStream(part, resumed).use { output ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        val count = input.read(buffer)
                        currentCoroutineContext().ensureActive()
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        have += count
                        mutableState.update { it.copy(downloaded = have, total = maxOf(release.apkSize, have)) }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        // A short read keeps the partial file, so retrying continues where it stopped.
        if (release.apkSize > 0 && have < release.apkSize) return UpdateError.Offline

        mutableState.update { it.copy(stage = UpdateStage.VERIFYING) }
        part.renameTo(target)
        val problem = verify(target, expected)
        if (problem != null) {
            target.delete()
            return problem
        }
        store.update { it.copy(verifiedSha = expected) }
        return null
    }

    private fun verify(file: File, sha: String?): UpdateError? = when {
        sha == null || !file.isFile || sha256(file) != sha -> UpdateError.Checksum
        else -> refusal(inspector.installed(), inspector.read(file))
    }

    /** Verifies the file once more and opens the system installer, or asks for the permission first. */
    fun install(): Job = scope.launch {
        val release = state.value.release ?: return@launch
        val file = File(directory, apkName(release.version))
        val problem = withContext(dispatchers.io) { verify(file, store.get().verifiedSha) }
        mutablePrompt.value = false
        if (problem != null) {
            file.delete()
            store.update { it.copy(verifiedSha = null) }
            mutableState.update { it.copy(stage = UpdateStage.IDLE, error = problem) }
            return@launch
        }
        if (!installer.allowed()) {
            mutableState.update { it.copy(stage = UpdateStage.NEEDS_PERMISSION, error = null) }
            return@launch
        }
        val started = withContext(dispatchers.main) { installer.install(file) }
        mutableState.update { it.copy(stage = UpdateStage.READY, error = if (started) null else UpdateError.NoInstaller) }
    }

    /** Back from settings: continue the installation if the permission is there now. */
    fun onResume() {
        if (state.value.stage == UpdateStage.NEEDS_PERMISSION && installer.allowed()) install()
    }

    fun dismissPermission() = mutableState.update {
        if (it.stage == UpdateStage.NEEDS_PERMISSION) it.copy(stage = UpdateStage.READY) else it
    }

    /** Do not offer this version again for a day. */
    fun later() {
        mutablePrompt.value = false
        val version = state.value.release?.version ?: return
        scope.launch { store.update { it.copy(snoozedVersion = version, snoozedUntil = time.nowMillis() + 24 * HOUR) } }
    }

    fun skip() {
        mutablePrompt.value = false
        val version = state.value.release?.version ?: return
        scope.launch { settings.update { it.copy(update = it.update.copy(skippedVersion = version)) } }
    }

    fun hidePrompt() {
        mutablePrompt.value = false
    }

    /** True once per version: the daily check notifies only about news. */
    suspend fun claimNotification(version: String): Boolean {
        if (version == settings.settings.value.update.skippedVersion) return false
        var first = false
        store.update {
            first = it.notifiedVersion != version
            it.copy(notifiedVersion = version)
        }
        return first
    }

    /** Forgets everything. For tests. */
    suspend fun reset() {
        download?.cancelAndJoin()
        mutablePrompt.value = false
        store.update { UpdaterData() }
        directory.deleteRecursively()
        mutableState.value = UpdateState(installedVersion = "")
    }

    private fun newer(release: ReleaseInfo, installed: ApkInfo): Boolean {
        val latest = SemVer.parse(release.version) ?: return false
        val current = SemVer.parse(installed.versionName) ?: return false
        return latest > current
    }

    private fun networkError(e: IOException): UpdateError = when (e) {
        is BlockedUrlException -> UpdateError.Blocked
        is InterruptedIOException -> UpdateError.Timeout
        else -> UpdateError.Offline
    }

    private fun readText(connection: HttpURLConnection, limit: Int): String = connection.inputStream.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() <= limit) {
            val count = input.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        out.toString("UTF-8")
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val LAUNCH_INTERVAL = HOUR
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val MAX_JSON = 1_000_000
        const val MAX_CHECKSUM = 4_096
        const val SPACE_MARGIN = 20L * 1024 * 1024
    }
}
