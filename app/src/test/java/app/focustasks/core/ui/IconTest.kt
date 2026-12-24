package app.focustasks.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import org.junit.Test

/** The launcher icon as a round mask shows it, its themed version, the splash and the status bar icon. */
class IconTest : ScreenTest() {
    @Test
    fun launcher() = screenshot("core_icon", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark)) {
        Column(Modifier.padding(48.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            // Launchers show the inner 72 of 108 dp; 1.5x keeps that ratio at any size.
            Box(Modifier.size(144.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(216.dp))
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(216.dp))
            }
            Box(
                Modifier.size(144.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_launcher_monochrome),
                    null,
                    Modifier.requiredSize(216.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Image(painterResource(R.drawable.ic_splash), null, Modifier.size(144.dp))
            Icon(painterResource(R.drawable.ic_notification), null, Modifier.size(24.dp))
        }
    }
}
