package app.focustasks.core.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.focustasks.R

/** Placeholder for a screen that is not built yet. Delete it when no screen uses it any more. */
@Composable
fun StubScreen(title: String, onBack: (() -> Unit)? = null) {
    AppScaffold(title = title, onBack = onBack) { padding ->
        EmptyState(
            icon = R.drawable.ic_potted_plant,
            title = stringResource(R.string.stub_title),
            text = stringResource(R.string.stub_text),
            modifier = Modifier.padding(padding),
        )
    }
}
