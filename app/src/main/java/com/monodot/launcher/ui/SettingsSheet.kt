package com.monodot.launcher.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monodot.launcher.IconStyle
import com.monodot.launcher.Prefs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    prefs: Prefs,
    isDefaultHome: Boolean,
    onSetDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Mono.Grey1,
        contentColor = Mono.White,
        scrimColor = Mono.Black.copy(alpha = 0.6f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            DotMatrixText("SETTINGS", dotPitch = 3.4.dp, color = Mono.White, animate = true, introKey = Unit)
            Spacer(Modifier.height(20.dp))

            SectionLabel("Icons without a monochrome version")
            ChoiceRow("Greyscale", prefs.iconStyle == IconStyle.GREYSCALE) { prefs.updateIconStyle(IconStyle.GREYSCALE) }
            ChoiceRow("Dot letter", prefs.iconStyle == IconStyle.LETTER) { prefs.updateIconStyle(IconStyle.LETTER) }

            Spacer(Modifier.height(12.dp))
            SectionLabel("Home screen")
            ToggleRow("Show unlit clock dots", prefs.dimDots) { prefs.updateDimDots(it) }
            ToggleRow("Show battery level", prefs.showBattery) { prefs.updateShowBattery(it) }
            ToggleRow("Show wallpaper", prefs.showWallpaper) { prefs.updateShowWallpaper(it) }

            Spacer(Modifier.height(12.dp))
            SectionLabel("System")
            if (!isDefaultHome) ActionRow("Make Monodot your home screen", onSetDefault)
            ActionRow("Default home app settings") {
                runCatching { context.startActivity(com.monodot.launcher.HomeRole.settingsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            ActionRow("Change wallpaper") {
                runCatching {
                    context.startActivity(
                        Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Monodot 1.0.0", color = Mono.Text3, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), color = Mono.Text3, fontSize = 11.sp, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Mono.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = Mono.White, unselectedColor = Mono.Grey4),
        )
    }
}

@Composable
private fun ToggleRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Mono.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Mono.Black,
                checkedTrackColor = Mono.White,
                uncheckedThumbColor = Mono.Text3,
                uncheckedTrackColor = Mono.Grey2,
                uncheckedBorderColor = Mono.Grey4,
            ),
        )
    }
}

@Composable
private fun ActionRow(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = Mono.White,
        fontSize = 16.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
    )
}
