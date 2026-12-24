package app.focustasks.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focustasks.BuildConfig
import app.focustasks.R
import app.focustasks.core.nav.LicensesDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.UpdatesDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.feature.strict.openOutside

internal val SourceUrl = "https://github.com/${BuildConfig.UPDATE_REPO}"

/** Version, source and licences. */
@Composable
fun AboutRoute(navigator: Navigator) {
    val uris = LocalUriHandler.current
    val guard = LocalAppContainer.current.strictModule.guard
    AboutScreen(
        version = BuildConfig.VERSION_NAME,
        // A device without a browser must not crash the app.
        onSource = { guard.openOutside { uris.openUri(SourceUrl) } },
        onUpdates = { navigator.navigate(UpdatesDest) },
        onLicenses = { navigator.navigate(LicensesDest) },
        onBack = navigator::back,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(version: String, onSource: () -> Unit, onUpdates: () -> Unit, onLicenses: () -> Unit, onBack: () -> Unit) {
    AppScaffold(title = stringResource(R.string.about_title), onBack = onBack) { padding ->
        SettingsColumn(padding) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The launcher icon, cut to an expressive shape.
                Box(
                    Modifier.size(112.dp).clip(MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.requiredSize(160.dp))
                }
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.about_version, version),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.about_what), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.about_privacy),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            RowGroup(
                listOf(
                    { position ->
                        LinkRow(
                            position,
                            stringResource(R.string.about_updates),
                            onUpdates,
                            Modifier.testTag(SettingsTags.UPDATES),
                            icon = R.drawable.ic_system_update,
                        )
                    },
                    { position ->
                        LinkRow(
                            position,
                            stringResource(R.string.about_source),
                            onSource,
                            Modifier.testTag(SettingsTags.SOURCE_CODE),
                            summary = SourceUrl.removePrefix("https://"),
                            icon = R.drawable.ic_code,
                        )
                    },
                    { position ->
                        LinkRow(
                            position,
                            stringResource(R.string.licenses_title),
                            onLicenses,
                            Modifier.testTag(SettingsTags.LICENSES),
                            icon = R.drawable.ic_license,
                        )
                    },
                ),
            )
        }
    }
}
