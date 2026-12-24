package app.focustasks.feature.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.feature.strict.openOutside

const val APACHE_2 = "Apache License 2.0"

/** A library in the app. [groups] are the Maven groups it covers; a group also covers its subgroups. */
data class Library(val name: String, val license: String, val url: String, val groups: List<String>)

/** Every library shipped in the APK. `LicensesTest` fails when a dependency is missing here. */
val Libraries: List<Library> = listOf(
    Library("AndroidX and Jetpack Compose", APACHE_2, "https://developer.android.com/jetpack", listOf("androidx")),
    Library("Kotlin standard library", APACHE_2, "https://kotlinlang.org", listOf("org.jetbrains.kotlin")),
    Library("Kotlin coroutines and serialization", APACHE_2, "https://github.com/Kotlin", listOf("org.jetbrains.kotlinx")),
    Library("JetBrains annotations", APACHE_2, "https://github.com/JetBrains/java-annotations", listOf("org.jetbrains")),
    Library("Protocol Buffers (inside DataStore)", "BSD 3-Clause", "https://protobuf.dev", emptyList()),
    Library("Okio", APACHE_2, "https://square.github.io/okio/", listOf("com.squareup.okio")),
    Library("Guava ListenableFuture", APACHE_2, "https://github.com/google/guava", listOf("com.google.guava")),
    Library("JSpecify annotations", APACHE_2, "https://jspecify.dev", listOf("org.jspecify")),
)

fun isCovered(group: String): Boolean = Libraries.any { library -> library.groups.any { group == it || group.startsWith("$it.") } }

/** Art, fonts and sounds, as recorded in `docs/licenses.md`. */
data class Asset(@param:StringRes val name: Int, val license: String, val url: String)

val Assets: List<Asset> = listOf(
    Asset(R.string.licenses_icons, APACHE_2, "https://fonts.google.com/icons"),
    Asset(R.string.licenses_font, "SIL Open Font License 1.1", "https://github.com/google/fonts/tree/main/ofl/bricolagegrotesque"),
    Asset(R.string.licenses_sounds, "CC0 1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
)

/** Open source libraries, fonts, icons and sounds. */
@Composable
fun LicensesRoute(navigator: Navigator) {
    val uris = LocalUriHandler.current
    val guard = LocalAppContainer.current.strictModule.guard
    LicensesScreen(
        onOpen = { guard.openOutside { uris.openUri(it) } },
        onBack = navigator::back,
    )
}

@Composable
fun LicensesScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    AppScaffold(title = stringResource(R.string.licenses_title), onBack = onBack) { padding ->
        SettingsColumn(padding) {
            SectionHeader(stringResource(R.string.licenses_libraries))
            RowGroup(
                Libraries.map<Library, @Composable (RowPosition) -> Unit> { library ->
                    { position -> LinkRow(position, library.name, { onOpen(library.url) }, summary = library.license) }
                },
            )
            SectionHeader(stringResource(R.string.licenses_assets))
            RowGroup(
                Assets.map<Asset, @Composable (RowPosition) -> Unit> { asset ->
                    { position -> LinkRow(position, stringResource(asset.name), { onOpen(asset.url) }, summary = asset.license) }
                },
            )
        }
    }
}
