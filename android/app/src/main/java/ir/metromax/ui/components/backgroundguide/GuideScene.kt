package ir.metromax.ui.components.backgroundguide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.components.backgroundguide.GuidePhase.phase

/** Scales one fixed English phone layout; animated reads stay in drawing and layer callbacks. */
@Composable
internal fun PhoneScene(progress: () -> Float) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(GuideGeometry.WIDTH / GuideGeometry.HEIGHT)
    ) {
        val density = Density(
            LocalDensity.current.density * maxWidth.value / GuideGeometry.WIDTH,
            fontScale = 1f
        )
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Ltr,
            LocalDensity provides density
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(GuideColors.Screen)
                    .graphicsLayer { alpha = phase(progress(), 0f, GuideTimeline.FADE_END) },
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = GuideGeometry.INSET.dp)
                        .graphicsLayer {
                            alpha = 1f - GuideGeometry.DIM_ALPHA *
                                    phase(
                                        progress(),
                                        GuideTimeline.SHEET_START,
                                        GuideTimeline.SHEET_END
                                    )
                        },
                ) {
                    TopBar()
                    SearchPill()
                    Spacer(Modifier.height(GuideGeometry.CAPTIONS.dp))
                    Descriptions()
                    Spacer(Modifier.height(GuideGeometry.CARD_GAP.dp))
                    AppList(progress)
                }
                BottomSheet(
                    progress,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(GuideGeometry.INSET.dp)
                )
                StepCaptions(progress)
                TouchIndicator(progress)
            }
        }
    }
}

/** Matches the Honor back arrow, English title and vertical overflow menu. */
@Composable
private fun TopBar() {
    Row(
        Modifier
            .fillMaxWidth()
            .height(GuideGeometry.TOP_BAR.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            null,
            Modifier.size(23.dp),
            tint = GuideColors.Text
        )
        Spacer(Modifier.width(16.dp))
        ScreenText(R.string.oem_app_launch_title, Modifier.weight(1f), fontSize = 18)
        Icon(Icons.Filled.MoreVert, null, Modifier.size(23.dp), tint = GuideColors.Text)
    }
}

/** A rounded search field anchors the scene to the real settings screen. */
@Composable
private fun SearchPill() {
    Row(
        Modifier
            .fillMaxWidth()
            .height(GuideGeometry.SEARCH.dp)
            .background(GuideColors.Search, RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(16.dp), tint = GuideColors.Muted)
        Spacer(Modifier.width(8.dp))
        ScreenText(R.string.oem_search, color = GuideColors.Muted, fontSize = 14)
    }
}

/** Keeps both instructions above the dimmed list and the sheet through the final frame. */
@Composable
private fun StepCaptions(progress: () -> Float) {
    Column(
        Modifier
            .fillMaxWidth()
            .offset(y = (GuideGeometry.TOP_BAR + GuideGeometry.SEARCH + 6f).dp)
            .padding(horizontal = 14.dp),
    ) {
        ScreenText(
            R.string.oem_guide_step1_title,
            Modifier
                .fillMaxWidth()
                .height(22.dp)
                .graphicsLayer {
                    alpha =
                        phase(progress(), GuideTimeline.STEP_ONE_START, GuideTimeline.STEP_ONE_END)
                },
            GuideColors.Red, fontSize = 13, persian = true,
        )
        ScreenText(
            R.string.oem_guide_step2_title,
            Modifier
                .fillMaxWidth()
                .height(22.dp)
                .graphicsLayer {
                    alpha = phase(progress(), GuideTimeline.SHEET_END, GuideTimeline.STEP_TWO_END)
                },
            GuideColors.Green, fontSize = 13, persian = true,
        )
    }
}

/** Shortened English paragraphs preserve the real screen's spacing and grey text. */
@Composable
private fun Descriptions() {
    Column(
        Modifier
            .fillMaxWidth()
            .height(GuideGeometry.DESCRIPTION.dp)
            .padding(horizontal = 10.dp)
    ) {
        ScreenText(R.string.oem_launch_description, color = GuideColors.Muted, fontSize = 12)
        Spacer(Modifier.height(8.dp))
        ScreenText(R.string.oem_manual_description, color = GuideColors.Muted, fontSize = 12)
    }
}

/** The global switch remains off; only MetroMax changes while the neighbouring apps remain on. */
@Composable
private fun AppList(progress: () -> Float) {
    Column(Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(GuideColors.Card)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(GuideGeometry.CARD_HEADER.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenText(R.string.oem_manage_all_automatically, Modifier.weight(1f), fontSize = 14)
            SwitchView(on = { 0f })
        }
        SceneDivider(12f)
        AppRow(R.string.oem_app_name, GuideColors.Yellow, progress, metro = true)
        AppRow(R.string.oem_achareh_name, GuideColors.Teal, progress)
        AppRow(R.string.oem_adm_name, Color(0xFFF5F5F5), progress)
        AppRow(R.string.oem_adobe_name, GuideColors.Adobe, progress)
    }
}

/** Draws the icon, two-line label and right-hand Honor switch with a stable row height. */
@Composable
private fun AppRow(name: Int, iconColor: Color, progress: () -> Float, metro: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(GuideGeometry.APP_ROW.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .background(iconColor, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (metro) Icon(Icons.Filled.Train, null, Modifier.size(24.dp), tint = Color.Black)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            ScreenText(name, fontSize = 14, persian = metro)
            Spacer(Modifier.height(4.dp))
            Box {
                ScreenText(
                    R.string.oem_manage_automatically,
                    Modifier.graphicsLayer {
                        alpha = if (metro) 1f - phase(
                            progress(),
                            GuideTimeline.APP_OFF_START,
                            GuideTimeline.APP_OFF_END
                        ) else 1f
                    },
                    GuideColors.Muted, fontSize = 12,
                )
                if (metro) ScreenText(
                    R.string.oem_manage_manually_english,
                    Modifier.graphicsLayer {
                        alpha = phase(
                            progress(),
                            GuideTimeline.APP_OFF_START,
                            GuideTimeline.APP_OFF_END
                        )
                    },
                    GuideColors.Muted, fontSize = 12,
                )
            }
        }
        SwitchView(
            on = {
                if (metro) 1f - phase(
                    progress(),
                    GuideTimeline.APP_OFF_START,
                    GuideTimeline.APP_OFF_END
                ) else 1f
            },
            ring = {
                if (metro) phase(
                    progress(),
                    GuideTimeline.APPROACH_END,
                    GuideTimeline.APP_OFF_START
                ) else 0f
            },
            ringColor = GuideColors.Red,
        )
    }
    SceneDivider(60f)
}
