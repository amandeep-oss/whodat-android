package ca.amandeep.playernumber.ui.matchup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ca.amandeep.playernumber.R
import ca.amandeep.playernumber.data.AnyTeam
import ca.amandeep.playernumber.data.MlsTeamRefs
import ca.amandeep.playernumber.data.NhlTeamRefs
import ca.amandeep.playernumber.ui.theme.PlayerNumberTheme
import kotlin.math.roundToInt

// Fractions of the measured collapse distance, independent of scroll speed.
private const val COMPACT_FADE_START = 0.25f
private const val CROSSFADE_END = 0.55f
private const val COMPACT_FADE_RANGE = CROSSFADE_END - COMPACT_FADE_START
private const val SELECTOR_SCALE_REDUCTION = 0.4f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollapsingMatchupHeader(
    awayTeam: AnyTeam,
    homeTeam: AnyTeam,
    state: TopAppBarState,
    onExpand: () -> Unit,
    expanded: @Composable () -> Unit,
) {
    Layout(
        modifier = Modifier.fillMaxWidth().clipToBounds(),
        content = {
            Box { expanded() }
            CompactMatchup(awayTeam, homeTeam, onExpand)
        },
    ) { (selectors, summary), constraints ->
        val large = selectors.measure(constraints)
        val small = summary.measure(constraints)
        // Derive the scroll range from the actual selectors, including font scaling.
        state.heightOffsetLimit = (small.height - large.height).coerceAtMost(0).toFloat()
        val offset = state.heightOffset.coerceAtLeast(state.heightOffsetLimit).roundToInt()
        val height = large.height + offset
        val progress = state.collapsedFraction
        layout(large.width, height) {
            if (progress < CROSSFADE_END) {
                large.placeWithLayer(0, offset / 2) {
                    scaleX = 1f - progress * SELECTOR_SCALE_REDUCTION
                    scaleY = scaleX
                    alpha = (1f - progress / CROSSFADE_END).coerceIn(0f, 1f)
                }
            }
            if (progress > COMPACT_FADE_START) {
                small.placeWithLayer(0, (height - small.height) / 2) {
                    alpha = ((progress - COMPACT_FADE_START) / COMPACT_FADE_RANGE).coerceIn(0f, 1f)
                }
            }
        }
    }
}

@Composable
private fun CompactMatchup(
    awayTeam: AnyTeam,
    homeTeam: AnyTeam,
    onExpand: () -> Unit,
) {
    val description = stringResource(R.string.expand_matchup, awayTeam.name, homeTeam.name)
    Surface(
        onClick = onExpand,
        modifier = Modifier.padding(horizontal = 16.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 12.dp)
                    .clearAndSetSemantics { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactTeam(awayTeam, Modifier.weight(1f))
            Text(stringResource(R.string.matchup_at_separator), color = MaterialTheme.colorScheme.onSurfaceVariant)
            CompactTeam(homeTeam, Modifier.weight(1f))
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
        }
    }
}

@Composable
private fun CompactTeam(
    team: AnyTeam,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TeamAbbreviationBadge(team = team, size = 32.dp)
        Text(
            text = team.nickname(),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@PreviewLightDark
@Preview(name = "Narrow screen", widthDp = 320)
@Preview(name = "Large text", widthDp = 390, fontScale = 1.5f)
@Composable
private fun CompactMatchupPreview() {
    PlayerNumberTheme {
        CompactMatchup(NhlTeamRefs.TOR, NhlTeamRefs.VGK, onExpand = {})
    }
}

@Preview(name = "MLS", widthDp = 360)
@Composable
private fun CompactMlsMatchupPreview() {
    PlayerNumberTheme {
        CompactMatchup(MlsTeamRefs.ATL, MlsTeamRefs.SEA, onExpand = {})
    }
}
