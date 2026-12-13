package com.opencloudgaming.opennow

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.OpenNowPalette

@Composable
internal fun PhoneBrandTitle(page: AppPage) {
    val config = LocalConfiguration.current
    // Protect the profile, filter and music controls when the user enlarges text.
    if (config.screenWidthDp < 340 || config.fontScale > 1.45f) return
    val title = when (page) {
        AppPage.Library -> stringResource(R.string.nav_library)
        AppPage.Settings -> stringResource(R.string.nav_settings)
        else -> stringResource(R.string.app_name)
    }
    val note = buildAnnotatedString {
        if (page == AppPage.Home && title.endsWith("NOW")) {
            append(title.dropLast(3))
            withStyle(SpanStyle(color = OpenNowPalette.Brand, fontWeight = FontWeight.ExtraBold)) { append("NOW") }
        } else append(title)
    }
    Text(
        text = note,
        color = OpenNowPalette.TextPrimary,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        letterSpacing = (-0.55).sp,
        modifier = Modifier.widthIn(max = (config.screenWidthDp * 0.41f).dp).semantics { heading() },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Keep room for two posters and for focus outlines beside the hero on a wide phone. */
internal fun splitHomeSpotlight(
    availableDp: Float, heightDp: Int, posterDp: Float, fontScale: Float,
    personalGameCount: Int, collapsed: Boolean,
): Boolean = !collapsed && personalGameCount > 0 && heightDp >= 300 && fontScale <= 1.4f &&
    availableDp >= maxOf(578f, (posterDp * 2f + 24f) / 0.42f)

internal fun phoneHeroHeightDp(widthDp: Float, heightDp: Int, landscape: Boolean): Float =
    if (landscape) (widthDp * 0.44f).coerceIn(132f, (heightDp * 0.44f).coerceIn(132f, 244f))
    else (widthDp / 2.18f).coerceIn(138f, 236f)
