package ca.amandeep.playernumber.ui.matchup

import androidx.compose.animation.core.animate
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberMatchupScrollState(editingTeam: Boolean): MatchupScrollState {
    val games = rememberLazyListState()
    val editing by rememberUpdatedState(editingTeam)
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { !editing })
    val scope = rememberCoroutineScope()
    LaunchedEffect(editingTeam, behavior) {
        if (editingTeam) behavior.state.heightOffset = 0f
    }
    return remember(games, behavior, scope) {
        MatchupScrollState(games, behavior, scope)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class MatchupScrollState(
    val games: LazyListState,
    behavior: TopAppBarScrollBehavior,
    private val scope: CoroutineScope,
) {
    val header = behavior.state
    val connection = behavior.nestedScrollConnection

    fun expand() {
        scope.launch {
            games.animateScrollToItem(0)
            animate(header.heightOffset, 0f) { value, _ -> header.heightOffset = value }
        }
    }
}
