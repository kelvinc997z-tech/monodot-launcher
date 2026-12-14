package com.monodot.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shown while Monodot isn't the default home app, since swipe-up-to-home only works once it is. */
@Composable
fun Onboarding(onSetDefault: () -> Unit, onLater: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        DotMatrixText("MONODOT", dotPitch = 6.dp, color = p.fg, animate = true, introKey = 1)
        Spacer(Modifier.height(28.dp))
        Text(
            "Make Monodot your home screen",
            color = p.fg, fontSize = 22.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Swiping up from the bottom and the home button only come back here once Monodot is your default home app.",
            color = p.fg2, fontSize = 15.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        PillButton("Set as home screen", Modifier.fillMaxWidth(), onClick = onSetDefault)
        Spacer(Modifier.height(12.dp))
        PillButton("Not now", Modifier.fillMaxWidth(), primary = false, onClick = onLater)
    }
}
