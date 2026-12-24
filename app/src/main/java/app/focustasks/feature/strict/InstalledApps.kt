package app.focustasks.feature.strict

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.focustasks.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class InstalledApp(val packageName: String, val label: String)

/** Apps with a launcher icon, minus those strict mode never blocks. */
class InstalledApps(private val context: Context, private val io: CoroutineDispatcher) {
    private val packages = context.packageManager
    private val icons = LruCache<String, ImageBitmap>(200)

    @Suppress("DEPRECATION")
    suspend fun load(): List<InstalledApp> = withContext(io) {
        val essentials = EssentialApps(context).all()
        packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName !in essentials }
            .map { InstalledApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(packages).toString()) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, InstalledApp::label))
    }

    fun cachedIcon(packageName: String): ImageBitmap? = icons[packageName]

    /** Null when the app is gone. */
    suspend fun icon(packageName: String): ImageBitmap? = cachedIcon(packageName) ?: withContext(io) {
        try {
            packages.getApplicationIcon(packageName).toBitmap(ICON_PIXELS, ICON_PIXELS).asImageBitmap()
                .also { icons.put(packageName, it) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private companion object {
        const val ICON_PIXELS = 120
    }
}

/** The app's name, or "This app" when it cannot be found. */
fun Context.appLabel(packageName: String?): String = try {
    packageManager.getApplicationInfo(packageName.orEmpty(), 0).loadLabel(packageManager).toString()
} catch (_: PackageManager.NameNotFoundException) {
    getString(R.string.strict_this_app)
}
