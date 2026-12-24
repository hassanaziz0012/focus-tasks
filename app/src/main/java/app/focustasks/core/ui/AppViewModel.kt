package app.focustasks.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.focustasks.core.AppContainer

val LocalAppContainer: ProvidableCompositionLocal<AppContainer> = staticCompositionLocalOf { error("No AppContainer") }

/** The app-wide snackbar. It survives navigation, so "Undo" still works after leaving a screen. */
val LocalSnackbar: ProvidableCompositionLocal<SnackbarHostState> = staticCompositionLocalOf { SnackbarHostState() }

/** `val vm = appViewModel { FooViewModel(it.tasks, it.time) }`. Pass [key] when one screen needs several. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, noinline create: (AppContainer) -> VM): VM {
    val container = LocalAppContainer.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}
