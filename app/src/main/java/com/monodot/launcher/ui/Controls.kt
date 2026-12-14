package com.monodot.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** True inside the settings pages, where each control sits on its own rounded card. */
val LocalSettingCards = compositionLocalOf { false }

/** A rounded card for one setting. */
@Composable
fun SettingCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier
            .padding(vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(p.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) { content() }
}

@Composable
private fun Card(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    if (LocalSettingCards.current) SettingCard(onClick = onClick, content = content)
    else Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) { content() }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    if (LocalSettingCards.current) {
        Text(text, color = p.fg3, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = modifier.padding(start = 10.dp, top = 18.dp, bottom = 6.dp))
    } else {
        Text(
            text.uppercase(), color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
            modifier = modifier.padding(top = 22.dp, bottom = 8.dp),
        )
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Card(onClick = { onChange(!checked) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = p.fg, fontSize = 16.sp)
                if (subtitle != null) Text(subtitle, color = p.fg3, fontSize = 13.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked, onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = p.onAccent, checkedTrackColor = p.accent, checkedBorderColor = p.accent,
                    uncheckedThumbColor = p.fg3, uncheckedTrackColor = p.cardHigh, uncheckedBorderColor = p.line,
                ),
            )
        }
    }
}

/**
 * Pick one of several options. A few short options show as a segmented bar; longer lists show
 * the current value and open a list to choose from, so the page stays tidy.
 */
@Composable
fun <T> ChoiceRow(title: String?, options: List<Pair<T, String>>, selected: T, subtitle: String? = null, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    val cards = LocalSettingCards.current
    val compact = options.size <= 4 && options.sumOf { it.second.length } <= 26
    if (!cards) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp)) {
            if (title != null) Text(title, color = p.fg, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = p.fg3, fontSize = 13.sp)
            if (title != null || subtitle != null) Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (value, label) ->
                    val on = value == selected
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) p.fg else p.cardHigh)
                            .border(1.dp, if (on) p.fg else p.line, RoundedCornerShape(50))
                            .clickable { onSelect(value) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(label, color = if (on) p.bg else p.fg, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        return
    }
    if (compact) {
        Card {
            Column {
                if (title != null) Text(title, color = p.fg, fontSize = 16.sp)
                if (subtitle != null) Text(subtitle, color = p.fg3, fontSize = 13.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.cardHigh).padding(4.dp),
                ) {
                    options.forEach { (value, label) ->
                        val on = value == selected
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(if (on) p.fg else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { onSelect(value) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label, color = if (on) p.bg else p.fg2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    } else {
        var open by remember { mutableStateOf(false) }
        val current = options.firstOrNull { it.first == selected }?.second ?: ""
        Card(onClick = { open = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title ?: "", color = p.fg, fontSize = 16.sp)
                    if (subtitle != null) Text(subtitle, color = p.fg3, fontSize = 13.sp, lineHeight = 17.sp)
                }
                Text(
                    current, color = p.fg3, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp).widthInMax(150.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("›", color = p.fg3, fontSize = 20.sp)
            }
        }
        if (open) {
            AlertDialog(
                onDismissRequest = { open = false },
                containerColor = p.cardHigh,
                shape = RoundedCornerShape(28.dp),
                title = { Text(title ?: "", color = p.fg) },
                text = {
                    Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                        options.forEach { (value, label) ->
                            val on = value == selected
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelect(value); open = false }
                                    .padding(vertical = 12.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (on) p.accent else p.fg3, CircleShape).padding(5.dp)
                                        .clip(CircleShape).background(if (on) p.accent else androidx.compose.ui.graphics.Color.Transparent),
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(label, color = p.fg, fontSize = 16.sp)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { PillButton("Cancel", primary = false) { open = false } },
            )
        }
    }
}

private fun Modifier.widthInMax(max: androidx.compose.ui.unit.Dp) = this.then(Modifier.widthIn(max = max))

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, valueText: String, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Card {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = p.fg, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text(valueText, color = p.fg2, fontSize = 14.sp)
            }
            Slider(
                value = value, onValueChange = onChange, valueRange = range, steps = steps,
                colors = SliderDefaults.colors(
                    thumbColor = p.fg, activeTrackColor = p.fg, inactiveTrackColor = p.cardHigh,
                    activeTickColor = p.bg.copy(alpha = 0.4f), inactiveTickColor = p.fg3.copy(alpha = 0.4f),
                ),
            )
        }
    }
}

@Composable
fun ActionRow(title: String, subtitle: String? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = p.fg, fontSize = 16.sp)
                if (subtitle != null) Text(subtitle, color = p.fg3, fontSize = 13.sp, lineHeight = 17.sp)
            }
            if (LocalSettingCards.current) Text("›", color = p.fg3, fontSize = 20.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** A solid pill button. */
@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, primary: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (primary) p.fg else p.cardHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (primary) p.bg else p.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
