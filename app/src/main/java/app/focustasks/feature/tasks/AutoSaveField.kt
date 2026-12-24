package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

/**
 * A text field without decoration that saves when typing pauses, when it loses focus, and when the screen goes away.
 * Text saved elsewhere only replaces what is shown while the field is not being edited.
 */
@Composable
internal fun AutoSaveField(
    value: String,
    onSave: (String) -> Unit,
    label: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    hint: String = "",
    singleParagraph: Boolean = false,
) {
    var text by rememberSaveable { mutableStateOf(value) }
    var saved by rememberSaveable { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    val save by rememberUpdatedState {
        if (text != saved) {
            saved = text
            onSave(text)
        }
    }
    LaunchedEffect(value) {
        if (!focused && text == saved) {
            text = value
            saved = value
        }
    }
    LaunchedEffect(text) {
        delay(500)
        save()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { save() }
    DisposableEffect(Unit) { onDispose { save() } }
    PlainField(
        value = text,
        onValueChange = { text = it },
        label = label,
        style = style,
        hint = hint,
        singleParagraph = singleParagraph,
        modifier = modifier.onFocusChanged {
            if (focused && !it.isFocused) {
                save()
                // An empty name is not saved; show the old one again.
                if (singleParagraph && text.isBlank()) {
                    text = value
                    saved = value
                }
            }
            focused = it.isFocused
        },
    )
}

@Composable
internal fun PlainField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    hint: String = "",
    singleParagraph: Boolean = false,
    onDone: (() -> Unit)? = null,
) = BasicTextField(
    value = value,
    onValueChange = { onValueChange(if (singleParagraph) it.replace('\n', ' ') else it) },
    textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    keyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        imeAction = if (singleParagraph) ImeAction.Done else ImeAction.Default,
    ),
    keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions { onDone() },
    modifier = modifier.semantics { contentDescription = label },
    decorationBox = { field ->
        Box {
            if (value.isEmpty()) Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            field()
        }
    },
)
