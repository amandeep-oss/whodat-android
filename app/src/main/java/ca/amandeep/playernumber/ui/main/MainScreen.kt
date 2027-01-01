package ca.amandeep.playernumber.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import ca.amandeep.playernumber.PlayerNumberViewModel
import ca.amandeep.playernumber.R
import ca.amandeep.playernumber.data.AnyTeam
import ca.amandeep.playernumber.data.Matchup
import ca.amandeep.playernumber.ui.jersey.PlayerNumberScreen
import ca.amandeep.playernumber.ui.matchup.TeamSelectionActions
import ca.amandeep.playernumber.ui.matchup.TeamSelectionScreenContent
import ca.amandeep.playernumber.ui.matchup.TeamSelectionViewModel
import ca.amandeep.playernumber.ui.matchup.rememberTeamSelectionActions
import ca.amandeep.playernumber.ui.matchup.rememberTeamSelectionViewModel
import ca.amandeep.playernumber.ui.utils.SingleLineHeightStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
fun MainScreen(
    viewModel: PlayerNumberViewModel,
    modifier: Modifier = Modifier,
) {
    val backStack = remember { mutableStateListOf<MainDestination>(MainDestination.Jersey) }
    val popBackStack =
        remember(backStack) {
            {
                if (backStack.size > 1) {
                    backStack.removeAt(backStack.lastIndex)
                }
            }
        }
    val openMatchup =
        remember(backStack) {
            {
                if (backStack.lastOrNull() != MainDestination.Matchup) {
                    backStack.add(MainDestination.Matchup)
                }
            }
        }
    val closeMatchup = popBackStack
    val openAbout =
        remember(backStack) {
            {
                if (backStack.lastOrNull() == MainDestination.Jersey) {
                    backStack.add(MainDestination.About)
                }
            }
        }
    val playerNumberState by viewModel.uiState.collectAsStateWithLifecycle()
    val matchup by viewModel.matchup.collectAsStateWithLifecycle()

    NavDisplay(
        backStack = backStack,
        onBack = popBackStack,
        modifier = modifier.fillMaxSize(),
        entryProvider =
            entryProvider {
                entry<MainDestination.Matchup> {
                    MatchupDestination(
                        matchup = matchup,
                        onMatchupSelect = viewModel::updateMatchup,
                        onDismiss = closeMatchup,
                    )
                }
                entry<MainDestination.Jersey> {
                    PlayerNumberScreen(
                        state = playerNumberState,
                        onJerseyInputChange = viewModel::onJerseyInputChange,
                        onTeamSelectorClick = openMatchup,
                        onAboutClick = openAbout,
                    )
                }
                entry<MainDestination.About> {
                    AboutScreen(onBack = popBackStack)
                }
            },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatchupDestination(
    matchup: Matchup,
    onMatchupSelect: (Matchup) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initial = remember { matchup }
    val viewModel = rememberTeamSelectionViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = rememberTeamSelectionActions(viewModel, matchup, onMatchupSelect, onDismiss)
    val cancelEdit = { viewModel.dispatch(TeamSelectionViewModel.Intent.CancelEdit) }
    DisposableEffect(viewModel) {
        onDispose { cancelEdit() }
    }
    BackHandler(enabled = state.activeSlot != null, onBack = cancelEdit)
    MatchupDestinationScaffold(
        onDismiss = if (state.activeSlot != null) cancelEdit else onDismiss,
        onResetTeams = {
            cancelEdit()
            onMatchupSelect(initial)
        },
        modifier = modifier,
    ) { innerPadding ->
        TeamSelectionScreenContent(
            awayTeam = matchup.away,
            homeTeam = matchup.home,
            state = state,
            actions = actions,
            onDone = onDismiss.takeIf { matchup != initial },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MatchupDestinationPreview(
    awayTeam: AnyTeam,
    homeTeam: AnyTeam,
    state: TeamSelectionViewModel.State,
    modifier: Modifier = Modifier,
) {
    val previewActions =
        remember {
            TeamSelectionActions(
                dispatch = {},
                onTeamSelect = {},
                onGameSelect = {},
            )
        }
    MatchupDestinationScaffold(
        onDismiss = {},
        onResetTeams = {},
        modifier = modifier,
    ) { innerPadding ->
        TeamSelectionScreenContent(
            awayTeam = awayTeam,
            homeTeam = homeTeam,
            state = state,
            actions = previewActions,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatchupDestinationScaffold(
    onDismiss: () -> Unit,
    onResetTeams: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.select_matchup_title),
                        style =
                            MaterialTheme.typography.titleLarge.copy(
                                lineHeightStyle = SingleLineHeightStyle,
                            ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_content_description),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onResetTeams) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.reset_matchup_content_description),
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
            )
        },
        content = content,
    )
}

private sealed interface MainDestination {
    data object Jersey : MainDestination

    data object Matchup : MainDestination

    data object About : MainDestination
}
