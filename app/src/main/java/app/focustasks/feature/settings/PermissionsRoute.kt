package app.focustasks.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader

object PermissionTags {
    fun row(permission: AppPermission): String = "permission_${permission.name.lowercase()}"
}

/** State and explanation of every `AppPermission`. */
@Composable
fun PermissionsRoute(navigator: Navigator) {
    val permissions = remember { relevantPermissions() }
    val missing = rememberMissingPermissions(permissions)
    val requester = rememberPermissionRequester()
    PermissionsScreen(permissions, missing, onOpen = { requester.request(listOf(it)) }, onBack = navigator::back)
}

@Composable
fun PermissionsScreen(
    permissions: List<AppPermission>,
    missing: List<AppPermission>,
    onOpen: (AppPermission) -> Unit,
    onBack: () -> Unit,
) = AppScaffold(stringResource(R.string.permissions_title), onBack = onBack) { padding ->
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = ContentMaxWidth).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.permissions_intro),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PermissionGroup(R.string.permissions_not_allowed, permissions.filter { it in missing }, onOpen)
            PermissionGroup(R.string.permissions_allowed, permissions.filterNot { it in missing }, onOpen)
        }
    }
}

@Composable
private fun PermissionGroup(title: Int, permissions: List<AppPermission>, onOpen: (AppPermission) -> Unit) {
    if (permissions.isEmpty()) return
    SectionHeader(stringResource(title))
    RowGroup(
        permissions.map { permission ->
            { position ->
                LinkRow(
                    position = position,
                    title = stringResource(permission.info.title),
                    summary = stringResource(permission.info.summary),
                    icon = permission.info.icon,
                    onClick = { onOpen(permission) },
                    modifier = Modifier.testTag(PermissionTags.row(permission)),
                )
            }
        },
    )
}
