package app.focustasks.feature.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

/** What identifies a build: of the installed app, or of a downloaded file. [signers] are certificate SHA-256s. */
data class ApkInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val signers: Set<String>,
)

interface ApkInspector {
    fun installed(): ApkInfo

    /** Null if [file] is not a readable APK. */
    fun read(file: File): ApkInfo?
}

/** Why [file] must not be installed over [installed], or null if it may. */
fun refusal(installed: ApkInfo, file: ApkInfo?): UpdateError? = when {
    file == null -> UpdateError.Unreadable
    file.packageName != installed.packageName -> UpdateError.WrongPackage
    file.versionCode <= installed.versionCode -> UpdateError.NotNewer
    file.signers.isEmpty() || file.signers != installed.signers -> UpdateError.WrongSignature
    else -> null
}

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHex()
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

class AndroidApkInspector(private val context: Context) : ApkInspector {
    private val packages get() = context.packageManager

    override fun installed(): ApkInfo = requireNotNull(
        query { flags -> packages.getPackageInfo(context.packageName, flags) },
    )

    override fun read(file: File): ApkInfo? = query { flags -> packages.getPackageArchiveInfo(file.path, flags) }

    @Suppress("DEPRECATION")
    private fun query(load: (Int) -> PackageInfo?): ApkInfo? {
        var info: PackageInfo? = null
        var signatures: Array<Signature>? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info = load(PackageManager.GET_SIGNING_CERTIFICATES)
            signatures = info?.signingInfo?.apkContentsSigners
        }
        // Android 8, and some Android 9 devices for files, only answer the old way.
        if (signatures.isNullOrEmpty()) {
            info = load(PackageManager.GET_SIGNATURES)
            signatures = info?.signatures
        }
        if (info == null) return null
        return ApkInfo(
            packageName = info.packageName,
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            versionName = info.versionName.orEmpty(),
            signers = signatures.orEmpty().map { sha256(it.toByteArray()) }.toSet(),
        )
    }
}

interface ApkInstaller {
    /** Whether Android lets this app ask to install packages. */
    fun allowed(): Boolean

    /** Opens the system installer, which asks the user. False if there is none. */
    fun install(file: File): Boolean
}

class AndroidApkInstaller(private val context: Context) : ApkInstaller {
    override fun allowed(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun install(file: File): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_TYPE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    companion object {
        const val APK_TYPE = "application/vnd.android.package-archive"
    }
}
