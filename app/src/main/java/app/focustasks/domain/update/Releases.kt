package app.focustasks.domain.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A `major.minor.patch` version. A suffix such as `-debug` is ignored. */
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int = compareValuesBy(this, other, SemVer::major, SemVer::minor, SemVer::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("""v?(\d{1,9})\.(\d{1,9})\.(\d{1,9})(?:[-+].*)?""")

        fun parse(text: String): SemVer? = PATTERN.matchEntire(text.trim())?.let { match ->
            val (major, minor, patch) = match.destructured
            SemVer(major.toInt(), minor.toInt(), patch.toInt())
        }
    }
}

/** A published release with the two files the updater needs. */
@Serializable
data class ReleaseInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val checksumUrl: String,
)

sealed interface ParsedRelease {
    data class Ok(val release: ReleaseInfo) : ParsedRelease

    /** A draft or pre-release: nothing to offer. */
    data object Ignored : ParsedRelease

    /** The release lacks the APK or its checksum. */
    data object NoApk : ParsedRelease
    data object Malformed : ParsedRelease
}

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long = 0,
)

private val json = Json { ignoreUnknownKeys = true }

fun apkName(version: String): String = "focus-tasks-$version.apk"

/** Reads the answer of `GET /repos/{repo}/releases/latest`. */
fun parseRelease(text: String): ParsedRelease {
    val release = try {
        json.decodeFromString(GitHubRelease.serializer(), text)
    } catch (_: IllegalArgumentException) { // SerializationException is one
        return ParsedRelease.Malformed
    }
    if (release.draft || release.prerelease) return ParsedRelease.Ignored
    val version = SemVer.parse(release.tagName)?.toString() ?: return ParsedRelease.Malformed
    val apk = release.assets.firstOrNull { it.name == apkName(version) }
    val checksum = release.assets.firstOrNull { it.name == "${apkName(version)}.sha256" }
    if (apk == null || checksum == null) return ParsedRelease.NoApk
    return ParsedRelease.Ok(ReleaseInfo(version, release.body.orEmpty().trim(), apk.url, apk.size, checksum.url))
}

/** The hash from a `sha256sum` file for [fileName], or null if the file says nothing usable about it. */
fun parseChecksum(text: String, fileName: String): String? =
    text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.firstNotNullOfOrNull { line ->
        val parts = line.split(Regex("""\s+"""), limit = 2)
        val hash = parts[0].lowercase()
        val name = parts.getOrNull(1)?.removePrefix("*")
        hash.takeIf { it.matches(Regex("[0-9a-f]{64}")) && (name == null || name == fileName) }
    }
