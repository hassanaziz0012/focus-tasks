package app.focustasks.feature.update

import app.focustasks.core.AppDispatchers
import app.focustasks.core.InMemoryJsonStore
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.StoredSettingsRepository
import app.focustasks.testing.FakeHttpServer
import app.focustasks.testing.FakeRequest
import app.focustasks.testing.FakeResponse
import app.focustasks.testing.FakeTimeSource
import app.focustasks.testing.releaseJson
import java.io.File
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

class UpdateManagerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val installed = ApkInfo("app.id", 5, "1.0.0", setOf("cert"))
    private var downloaded: ApkInfo? = ApkInfo("app.id", 6, "1.1.0", setOf("cert"))
    private var allowed = true
    private val installs = mutableListOf<File>()
    private var free = Long.MAX_VALUE
    private val apk = ByteArray(200_000) { (it % 251).toByte() }
    private var checksum = sha256(apk)

    private val time = FakeTimeSource()
    private val settings = StoredSettingsRepository(InMemoryJsonStore(AppSettings()))
    private val store = InMemoryJsonStore(UpdaterData())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Replaced by tests that need another answer. */
    private var latest: (FakeRequest) -> FakeResponse = { FakeResponse(release(), headers = mapOf("ETag" to "\"a\"")) }
    private var file: (FakeRequest) -> FakeResponse = ::serveApk
    private val server = FakeHttpServer { request ->
        when {
            request.path.endsWith("/releases/latest") -> latest(request)
            request.path.endsWith(".sha256") -> FakeResponse("$checksum  focus-tasks-1.1.0.apk\n")
            else -> file(request)
        }
    }

    private fun release(version: String = "1.1.0", base: String = server.url) = releaseJson(version, base, apk.size)

    private fun serveApk(request: FakeRequest): FakeResponse {
        val from = request.header("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: return FakeResponse(body = apk)
        return FakeResponse(
            code = 206,
            body = apk.copyOfRange(from, apk.size),
            headers = mapOf("Content-Range" to "bytes $from-${apk.size - 1}/${apk.size}"),
        )
    }

    private val directory by lazy { File(folder.root, "updates") }

    private fun manager(
        apiUrl: String = server.url,
        policy: UrlPolicy = UrlPolicy(allowLoopbackHttp = true),
        readTimeout: Int = 5_000,
        debug: Boolean = false,
    ) = UpdateManager(
        apiBaseUrl = apiUrl,
        repo = "owner/repo",
        directory = directory,
        http = UpdateHttp(policy, connectTimeoutMillis = 2_000, readTimeoutMillis = readTimeout),
        inspector = object : ApkInspector {
            override fun installed() = installed
            override fun read(file: File) = downloaded
        },
        installer = object : ApkInstaller {
            override fun allowed() = allowed
            override fun install(file: File): Boolean {
                installs += file
                return true
            }
        },
        store = store,
        settings = settings,
        time = time,
        scope = scope,
        dispatchers = AppDispatchers(main = Dispatchers.Default),
        debugBuild = { debug },
        freeSpace = { free },
    )

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    private suspend fun UpdateManager.downloadAll(): UpdateState {
        check(manual = true)
        startDownload().join()
        return state.value
    }

    private suspend fun errorOf(manager: UpdateManager): UpdateError? {
        manager.check(manual = true)
        return manager.state.value.error
    }

    @Test
    fun findsANewerReleaseAnonymously() = test {
        val manager = manager()
        assertEquals("1.1.0", manager.check(manual = true)?.version)
        assertEquals("1.1.0", manager.availableVersion.first { it != null })
        val request = server.requests.single()
        assertEquals("/repos/owner/repo/releases/latest", request.path)
        assertEquals("FocusTasks-Updater", request.header("User-Agent"))
        assertNull(request.header("Authorization"))
    }

    @Test
    fun sameOrOlderVersionIsUpToDate() = test {
        latest = { FakeResponse(release("1.0.0")) }
        assertNull(manager().check(manual = true))
        latest = { FakeResponse(release("0.9.0")) }
        assertNull(manager().check(manual = true))
    }

    @Test
    fun etagAvoidsReadingTheSameReleaseAgain() = test {
        val manager = manager()
        manager.check(manual = true)
        latest = { if (it.header("If-None-Match") == "\"a\"") FakeResponse(code = 304) else FakeResponse(code = 500) }
        assertEquals("1.1.0", manager.check(manual = true)?.version)
        assertNull(manager.state.value.error)
    }

    @Test
    fun aDraftOrPrereleaseIsNotOffered() = test {
        latest = { FakeResponse(releaseJson("2.0.0", server.url, 1, extra = "\"prerelease\":true,")) }
        assertNull(manager().check(manual = true))
    }

    @Test
    fun serverAnswersBecomeErrors() = test {
        latest = { FakeResponse(code = 404) }
        assertEquals(UpdateError.NotFound, errorOf(manager()))
        latest = { FakeResponse(code = 500) }
        assertEquals(UpdateError.Server(500), errorOf(manager()))
        latest = { FakeResponse("<html>oops") }
        assertEquals(UpdateError.BadResponse, errorOf(manager()))
        latest = { FakeResponse("""{"tag_name":"v9.0.0","assets":[]}""") }
        assertEquals(UpdateError.NoApk, errorOf(manager()))
    }

    @Test
    fun rateLimitStopsRequestsUntilTheReset() = test {
        val reset = (time.nowMillis() + 20 * MINUTE) / 1000
        latest = {
            FakeResponse(code = 403, headers = mapOf("X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to "$reset"))
        }
        val manager = manager()
        assertEquals(UpdateError.RateLimited(reset * 1000), errorOf(manager))
        assertEquals(UpdateError.RateLimited(reset * 1000), errorOf(manager))
        assertEquals(1, server.requests.size)

        latest = { FakeResponse(release()) }
        time.advanceMinutes(21)
        assertEquals("1.1.0", manager.check(manual = true)?.version)
    }

    @Test
    fun retryAfterAndBareForbiddenBackOff() = test {
        latest = { FakeResponse(code = 429, headers = mapOf("Retry-After" to "120")) }
        assertEquals(UpdateError.RateLimited(time.nowMillis() + 120_000), errorOf(manager()))
        time.advanceMinutes(3)
        latest = { FakeResponse(code = 403) }
        assertEquals(UpdateError.RateLimited(time.nowMillis() + HOUR), errorOf(manager()))
    }

    @Test
    fun automaticChecksFailQuietly() = test {
        val manager = manager(apiUrl = "http://127.0.0.1:1")
        manager.check(manual = false)
        assertNull(manager.state.value.error)
        assertEquals(UpdateError.Offline, errorOf(manager))
    }

    @Test
    fun slowServerTimesOut() = test {
        latest = { FakeResponse(200, release().encodeToByteArray(), delayMillis = 1_500) }
        val manager = manager(readTimeout = 200)
        assertEquals(UpdateError.Timeout, errorOf(manager))
    }

    @Test
    fun plainHttpIsRefused() = test {
        assertEquals(UpdateError.Blocked, errorOf(manager(policy = UrlPolicy(allowLoopbackHttp = false))))
        assertTrue(server.requests.isEmpty())
        val release = UrlPolicy(allowLoopbackHttp = false)
        val debug = UrlPolicy(allowLoopbackHttp = true)
        assertTrue(release.allows(URL("https://api.github.com/x")))
        assertFalse(release.allows(URL("http://127.0.0.1:8099/x")))
        assertFalse(debug.allows(URL("http://example.com/x")))
        assertFalse(debug.allows(URL("http://127.0.0.1.example.com/x")))
    }

    @Test
    fun redirectsMustStayAllowed() = test {
        latest = { FakeResponse(code = 302, headers = mapOf("Location" to "http://example.invalid/x")) }
        assertEquals(UpdateError.Blocked, errorOf(manager()))
        latest = { if (it.path.startsWith("/repos")) FakeResponse(code = 302, headers = mapOf("Location" to "/moved/releases/latest")) else FakeResponse(release()) }
        assertEquals("1.1.0", manager().check(manual = true)?.version)
    }

    @Test
    fun downloadsVerifiesAndInstalls() = test {
        val manager = manager()
        val state = manager.downloadAll()
        assertEquals(UpdateStage.READY, state.stage)
        assertNull(state.error)
        assertEquals(apk.size.toLong(), state.downloaded)
        manager.install().join()
        assertEquals(listOf(File(directory, "focus-tasks-1.1.0.apk")), installs)
        assertTrue(installs.single().readBytes().contentEquals(apk))
    }

    private suspend fun assertRefused(expected: UpdateError) {
        val state = manager().downloadAll()
        assertEquals(expected, state.error)
        assertEquals(UpdateStage.IDLE, state.stage)
        assertEquals(emptyList<String>(), directory.list().orEmpty().toList())
    }

    @Test
    fun wrongChecksumIsDeleted() = test {
        checksum = "0".repeat(64)
        assertRefused(UpdateError.Checksum)
    }

    @Test
    fun otherSigningKeyIsDeleted() = test {
        downloaded = downloaded!!.copy(signers = setOf("someone else"))
        assertRefused(UpdateError.WrongSignature)
    }

    @Test
    fun unsignedIsDeleted() = test {
        downloaded = downloaded!!.copy(signers = emptySet())
        assertRefused(UpdateError.WrongSignature)
    }

    @Test
    fun otherPackageIsDeleted() = test {
        downloaded = downloaded!!.copy(packageName = "evil.app")
        assertRefused(UpdateError.WrongPackage)
    }

    @Test
    fun sameVersionCodeIsDeleted() = test {
        downloaded = downloaded!!.copy(versionCode = 5)
        assertRefused(UpdateError.NotNewer)
    }

    @Test
    fun unreadableFileIsDeleted() = test {
        downloaded = null
        assertRefused(UpdateError.Unreadable)
    }

    @Test
    fun aDroppedDownloadContinuesWhereItStopped() = test {
        file = { FakeResponse(200, apk, cutAfter = 70_000) }
        val manager = manager()
        val failed = manager.downloadAll()
        assertEquals(UpdateStage.IDLE, failed.stage)
        assertEquals(UpdateError.Offline, failed.error)

        file = ::serveApk
        manager.startDownload().join()
        assertEquals(UpdateStage.READY, manager.state.value.stage)
        assertEquals("bytes=70000-", server.requests.last().header("Range"))
    }

    @Test
    fun aServerWithoutRangesRestartsCleanly() = test {
        directory.mkdirs()
        val manager = manager()
        manager.check(manual = true)
        File(directory, "focus-tasks-1.1.0.apk.part").writeBytes(ByteArray(10))
        file = { FakeResponse(body = apk) }
        manager.startDownload().join()
        assertEquals(UpdateStage.READY, manager.state.value.stage)
    }

    @Test
    fun cancelDeletesThePartialFile() = test {
        file = { FakeResponse(200, apk, stallMillis = 1_000) }
        val manager = manager()
        manager.check(manual = true)
        manager.startDownload()
        manager.state.first { it.downloaded > 0 }
        manager.cancelDownload()
        assertEquals(UpdateStage.IDLE, manager.state.value.stage)
        while (directory.list().orEmpty().isNotEmpty()) delay(20)

        file = ::serveApk
        manager.startDownload().join()
        assertEquals(UpdateStage.READY, manager.state.value.stage)
    }

    @Test
    fun needsFreeSpace() = test {
        free = 1_000
        assertRefused(UpdateError.NoSpace)
    }

    @Test
    fun missingPermissionWaitsAndResumes() = test {
        allowed = false
        val manager = manager()
        manager.downloadAll()
        manager.install().join()
        assertEquals(UpdateStage.NEEDS_PERMISSION, manager.state.value.stage)
        manager.onResume()
        assertTrue(installs.isEmpty())

        allowed = true
        manager.onResume()
        manager.state.first { it.stage == UpdateStage.READY }
        while (installs.isEmpty()) delay(20)
    }

    @Test
    fun aVerifiedDownloadSurvivesProcessDeathButIsCheckedAgain() = test {
        manager().downloadAll()
        val next = manager()
        next.restore()
        assertEquals(UpdateStage.READY, next.state.value.stage)

        File(directory, "focus-tasks-1.1.0.apk").appendBytes(byteArrayOf(1))
        next.install().join()
        assertEquals(UpdateError.Checksum, next.state.value.error)
        assertTrue(installs.isEmpty())
    }

    @Test
    fun launchCheckIsThrottledAndPrompts() = test {
        val manager = manager()
        manager.checkOnLaunch()
        manager.checkOnLaunch()
        assertEquals(1, server.requests.size)
        assertTrue(manager.prompt.value)
        time.advanceMinutes(61)
        manager.checkOnLaunch()
        assertEquals(2, server.requests.size)
    }

    @Test
    fun launchCheckCanBeSwitchedOff() = test {
        settings.update { it.copy(update = it.update.copy(autoCheck = false)) }
        manager().checkOnLaunch()
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun laterHidesTheDialogForADay() = test {
        val manager = manager()
        manager.checkOnLaunch()
        manager.later()
        store.data.first { it.snoozedVersion == "1.1.0" }
        manager.checkOnLaunch()
        assertFalse(manager.prompt.value)
        time.advanceMinutes(25 * 60)
        manager.checkOnLaunch()
        assertTrue(manager.prompt.value)
    }

    @Test
    fun aSkippedVersionStaysQuietButCanStillBeChecked() = test {
        val manager = manager()
        manager.checkOnLaunch()
        manager.skip()
        settings.settings.first { it.update.skippedVersion == "1.1.0" }
        manager.availableVersion.first { it == null }
        time.advanceMinutes(120)
        manager.checkOnLaunch()
        assertFalse(manager.prompt.value)
        assertFalse(manager.claimNotification("1.1.0"))
        assertEquals("1.1.0", manager.check(manual = true)?.version)
    }

    @Test
    fun notifiesOncePerVersion() = test {
        val manager = manager()
        assertTrue(manager.claimNotification("1.1.0"))
        assertFalse(manager.claimNotification("1.1.0"))
        assertTrue(manager.claimNotification("1.2.0"))
    }

    @Test
    fun debugBuildsDoNotDownload() = test {
        val manager = manager(debug = true)
        val state = manager.downloadAll()
        assertTrue(state.debugBuild)
        assertEquals(UpdateStage.IDLE, state.stage)
        assertFalse(server.requests.any { it.path.startsWith("/download") })
    }

    @Test
    fun aSlowCheckKeepsWhatWasSavedMeanwhile() = test {
        val manager = manager()
        manager.check(manual = true)
        latest = {
            // A download finishes and "Later" is tapped while GitHub is still answering.
            runBlocking { store.update { it.copy(verifiedSha = checksum, snoozedVersion = "1.1.0", snoozedUntil = 42) } }
            FakeResponse(release(), headers = mapOf("ETag" to "\"b\""))
        }
        manager.check(manual = true)
        val saved = store.get()
        assertEquals("\"b\"", saved.etag)
        assertEquals(checksum, saved.verifiedSha)
        assertEquals("1.1.0", saved.snoozedVersion)
        assertEquals(42, saved.snoozedUntil)
    }
}
