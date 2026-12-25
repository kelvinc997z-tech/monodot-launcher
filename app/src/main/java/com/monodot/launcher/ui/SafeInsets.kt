@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.monodot.launcher.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable

/**
 * What must stay clear at the top: the status bar, and a camera notch or hole when it reaches lower.
 * Monodot draws behind the bars and the cutout, so every screen pads with these instead of the bars alone.
 */
val WindowInsets.Companion.statusSafe: WindowInsets
    @Composable get() = statusBarsIgnoringVisibility.union(displayCutout.only(WindowInsetsSides.Top))

/**
 * What must stay clear at the bottom and the sides: the navigation bar, and a notch or hole that sits at a
 * side or the bottom, as it does when the phone is turned either way.
 */
val WindowInsets.Companion.navSafe: WindowInsets
    @Composable get() = navigationBarsIgnoringVisibility.union(displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
