package ca.amandeep.playernumber.ui.matchup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import ca.amandeep.playernumber.R
import ca.amandeep.playernumber.data.AnyTeam
import ca.amandeep.playernumber.data.LeagueCatalog
import ca.amandeep.playernumber.data.Matchup
import ca.amandeep.playernumber.data.MlbTeamRefs
import ca.amandeep.playernumber.data.NbaTeamRefs
import ca.amandeep.playernumber.data.NhlTeamRefs
import ca.amandeep.playernumber.data.api.LeagueGames
import ca.amandeep.playernumber.data.api.TodayGame
import ca.amandeep.playernumber.data.api.TodayGamesResult
import ca.amandeep.playernumber.data.api.TodayGamesStore
import ca.amandeep.playernumber.data.canPlayAgainst
import ca.amandeep.playernumber.data.location.AndroidLocationRepository
import ca.amandeep.playernumber.data.location.LocationFetchResult
import ca.amandeep.playernumber.data.location.LocationRepository
import ca.amandeep.playernumber.ui.theme.FontWidth
import ca.amandeep.playernumber.ui.theme.PlayerNumberTheme
import ca.amandeep.playernumber.ui.theme.withFontWidth
import ca.amandeep.playernumber.ui.utils.SingleLineHeightStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

internal sealed interface TodayGamesUiState {
    data object Loading : TodayGamesUiState

    data class Loaded(
        val date: LocalDate,
        val leagues: List<LeagueGames>,
    ) : TodayGamesUiState

    data class Error(
        val message: String? = null,
    ) : TodayGamesUiState
}

private val TeamSelectionBadgeSize = 54.dp
private val NearbyGamesLocationPermissions =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
private const val ACTIVE_BORDER_ALPHA = 0.6f
private const val LOG_TAG = "TeamSelection"

internal data class TeamSelectionActions(
    val dispatch: (TeamSelectionViewModel.Intent) -> Unit,
    val onTeamSelect: (AnyTeam) -> Unit,
    val onGameSelect: (TodayGame) -> Unit,
)

private data class TeamSelectionBarEntry(
    val slot: TeamSlot,
    val labelRes: Int,
    val team: AnyTeam,
    val query: String,
    val isActive: Boolean,
)

internal class TeamSelectionViewModel(
    private val locationRepository: LocationRepository,
    private val searchDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    internal data class State(
        val edit: MatchupEdit? = null,
        val activeQuery: String = "",
        val groupedMatches: List<TeamSearchEngine.LeagueMatches> = emptyList(),
        val todayGamesState: TodayGamesUiState = TodayGamesUiState.Loading,
        val locationPermissionGranted: Boolean = false,
        val locationFetchResult: LocationFetchResult = LocationFetchResult.MissingPermission,
        val nearbyGames: NearbyGames? = null,
    ) {
        val activeSlot: TeamSlot? get() = edit?.slot
    }

    internal sealed interface Intent {
        data class RequestOpponent(
            val edit: MatchupEdit,
        ) : Intent

        data class UpdateLocationPermission(
            val granted: Boolean,
        ) : Intent

        data object RefreshLocation : Intent

        data object CancelEdit : Intent

        data class Activate(
            val slot: TeamSlot,
        ) : Intent

        data class QueryChanged(
            val slot: TeamSlot,
            val query: String,
        ) : Intent
    }

    private val _uiState = MutableStateFlow(State())
    val uiState: StateFlow<State> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var todayGamesJob: Job? = null
    private var locationJob: Job? = null

    init {
        refreshTodayGames()
    }

    fun dispatch(intent: Intent) {
        when (intent) {
            is Intent.RequestOpponent -> {
                startEdit(intent.edit)
            }

            Intent.CancelEdit -> {
                startEdit(null)
            }

            is Intent.Activate -> {
                startEdit(MatchupEdit(intent.slot))
            }

            is Intent.QueryChanged -> {
                if (intent.slot == _uiState.value.activeSlot) {
                    _uiState.update { it.copy(activeQuery = intent.query) }
                    refreshSearch(_uiState.value)
                }
            }

            is Intent.UpdateLocationPermission -> {
                updateLocationPermission(intent.granted)
            }

            Intent.RefreshLocation -> {
                refreshLocation()
            }
        }
    }

    private fun startEdit(edit: MatchupEdit?) {
        _uiState.update { it.copy(edit = edit, activeQuery = "", groupedMatches = emptyList()) }
        refreshSearch(_uiState.value)
    }

    private fun updateLocationPermission(granted: Boolean) {
        if (_uiState.value.locationPermissionGranted == granted) return
        _uiState.update { it.copy(locationPermissionGranted = granted) }
        if (granted) {
            refreshLocation()
        } else {
            locationJob?.cancel()
            locationJob = null
            updateLocationResult(LocationFetchResult.MissingPermission)
        }
    }

    private fun refreshLocation() {
        if (locationJob?.isActive == true) return
        locationJob?.cancel()
        locationJob =
            viewModelScope.launch {
                locationRepository.locationFlow().collect { result ->
                    updateLocationResult(result)
                }
            }
    }

    private fun updateLocationResult(result: LocationFetchResult) {
        val todayGamesState = _uiState.value.todayGamesState
        val nearbyGames =
            if (todayGamesState is TodayGamesUiState.Loaded && result is LocationFetchResult.Available) {
                computeNearbyGames(todayGamesState.leagues, result.location)
            } else {
                null
            }
        _uiState.update {
            it.copy(
                locationFetchResult = result,
                nearbyGames = nearbyGames,
            )
        }
    }

    private fun refreshSearch(state: State) {
        searchJob?.cancel()
        val opponent = state.edit?.pendingOpponent
        val query = state.activeQuery
        if (query.isBlank()) {
            val results =
                if (opponent == null) {
                    emptyList()
                } else {
                    val league = LeagueCatalog.first { it.id == opponent.league.name }
                    listOf(TeamSearchEngine.LeagueMatches(league.displayName, league.teams.filter { it.canPlayAgainst(opponent) }))
                }
            _uiState.update { it.copy(groupedMatches = results) }
            return
        }
        searchJob =
            viewModelScope.launch {
                val results = runSearch(query, opponent?.name.orEmpty())
                val matches = if (opponent == null) results else results.filter { it.teams.first().league == opponent.league }
                _uiState.update { it.copy(groupedMatches = matches) }
            }
    }

    private fun refreshTodayGames() {
        if (todayGamesJob?.isActive == true) return
        todayGamesJob?.cancel()
        updateTodayGamesState(TodayGamesUiState.Loading)
        todayGamesJob =
            viewModelScope.launch {
                try {
                    val result = TodayGamesStore.await(ioDispatcher)
                    updateTodayGamesState(result.toUiState())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e(LOG_TAG, "Failed to load today's games", error)
                    updateTodayGamesState(TodayGamesUiState.Error())
                }
            }
    }

    private suspend fun runSearch(
        query: String,
        selectedName: String,
    ): List<TeamSearchEngine.LeagueMatches> =
        withContext(searchDispatcher) {
            TeamSearchEngineStore.await(searchDispatcher).search(query, selectedName)
        }

    private fun updateTodayGamesState(state: TodayGamesUiState) {
        _uiState.update { current ->
            val nearbyGames =
                if (state is TodayGamesUiState.Loaded) {
                    val location = (current.locationFetchResult as? LocationFetchResult.Available)?.location
                    if (location != null) {
                        computeNearbyGames(state.leagues, location)
                    } else {
                        null
                    }
                } else {
                    null
                }
            current.copy(
                todayGamesState = state,
                nearbyGames = nearbyGames,
            )
        }
    }
}

private fun TodayGamesResult.toUiState(): TodayGamesUiState =
    TodayGamesUiState.Loaded(
        date = date,
        leagues = leagues,
    )

private class TeamSelectionViewModelFactory(
    private val appContext: Context,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TeamSelectionViewModel::class.java)) {
            val repository = AndroidLocationRepository(appContext)
            @Suppress("UNCHECKED_CAST")
            return TeamSelectionViewModel(
                locationRepository = repository,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
}

@Composable
internal fun rememberTeamSelectionViewModel(): TeamSelectionViewModel {
    val context = LocalContext.current
    val storeOwner =
        context as? ViewModelStoreOwner
            ?: error("ViewModelStoreOwner not found for TeamSelectionScreen")
    val appContext = remember(context) { context.applicationContext }
    val factory = remember(appContext) { TeamSelectionViewModelFactory(appContext) }
    return remember(storeOwner, factory) {
        ViewModelProvider(storeOwner, factory).get(TeamSelectionViewModel::class.java)
    }
}

@Composable
internal fun rememberTeamSelectionActions(
    viewModel: TeamSelectionViewModel,
    matchup: Matchup,
    onMatchupSelect: (Matchup) -> Unit,
    onDone: () -> Unit,
): TeamSelectionActions =
    remember(viewModel, matchup, onMatchupSelect, onDone) {
        TeamSelectionActions(
            dispatch = viewModel::dispatch,
            onTeamSelect = { team ->
                val edit = viewModel.uiState.value.edit
                if (edit != null) {
                    val selection = edit.complete(matchup, team)
                    if (selection != null) {
                        onMatchupSelect(selection)
                        viewModel.dispatch(TeamSelectionViewModel.Intent.CancelEdit)
                    } else if (edit.pendingOpponent == null) {
                        viewModel.dispatch(TeamSelectionViewModel.Intent.RequestOpponent(edit.switchLeague(team)))
                    }
                }
            },
            onGameSelect = { game ->
                if (game.away.canPlayAgainst(game.home)) {
                    onMatchupSelect(Matchup(game.away, game.home))
                    onDone()
                }
            },
        )
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeamSelectionScreenContent(
    awayTeam: AnyTeam,
    homeTeam: AnyTeam,
    state: TeamSelectionViewModel.State,
    actions: TeamSelectionActions,
    modifier: Modifier = Modifier,
    onDone: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val reportLocationPermission = {
        val granted =
            NearbyGamesLocationPermissions.any { permission ->
                ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
            }
        actions.dispatch(TeamSelectionViewModel.Intent.UpdateLocationPermission(granted))
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions(),
            onResult = { reportLocationPermission() },
        )
    val requestLocationPermission =
        remember(permissionLauncher) {
            {
                permissionLauncher.launch(NearbyGamesLocationPermissions)
            }
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reportLocationPermission() }
    val scrollState = rememberMatchupScrollState(editingTeam = state.activeSlot != null)
    val opponent = state.edit?.pendingOpponent
    val activeQuery = state.activeQuery
    val groupedMatches = state.groupedMatches
    val barEntries =
        remember(
            awayTeam,
            homeTeam,
            activeQuery,
            state.edit,
        ) {
            teamSelectionBarEntries(
                awayTeam = awayTeam,
                homeTeam = homeTeam,
                state = state,
            )
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .imePadding()
                .pointerInput(state.activeSlot) {
                    if (state.activeSlot != null) {
                        detectTapGestures { actions.dispatch(TeamSelectionViewModel.Intent.CancelEdit) }
                    }
                },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            CollapsingMatchupHeader(
                awayTeam = awayTeam,
                homeTeam = homeTeam,
                state = scrollState.header,
                onExpand = scrollState::expand,
            ) {
                TeamSelectionBars(entries = barEntries, actions = actions)
            }

            val contentPadding =
                PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 18.dp,
                    bottom = 160.dp,
                )
            if (opponent != null) {
                Text(
                    text = stringResource(R.string.choose_opponent, opponent.league.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 12.dp),
                )
            }
            val showSearchResults = state.activeSlot != null
            Crossfade(
                targetState = showSearchResults,
                modifier = Modifier.weight(1f),
                label = "MatchupResultsCrossfade",
            ) { showSearch ->
                if (showSearch) {
                    TeamSearchResults(
                        groupedMatches = groupedMatches,
                        query = activeQuery,
                        onTeamSelect = actions.onTeamSelect,
                        contentPadding = contentPadding,
                    )
                } else {
                    TodayGamesSection(
                        state = state.todayGamesState,
                        nearbyGames = state.nearbyGames,
                        locationPermissionGranted = state.locationPermissionGranted,
                        onRequestLocationPermission = requestLocationPermission,
                        onGameSelect = actions.onGameSelect,
                        listState = scrollState.games,
                        modifier = Modifier.nestedScroll(scrollState.connection),
                        contentPadding = contentPadding,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = onDone != null && state.activeSlot == null,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
        ) {
            val expanded by remember(scrollState) {
                derivedStateOf {
                    val games = scrollState.games
                    if (games.canScrollBackward) games.lastScrolledBackward else scrollState.header.collapsedFraction < 0.5f
                }
            }
            val description = stringResource(R.string.matchup_done_description)
            ExtendedFloatingActionButton(
                onClick = { onDone?.invoke() },
                modifier = Modifier.semantics { contentDescription = description },
                expanded = expanded,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Default.Check, contentDescription = null) },
                text = { Text(stringResource(R.string.matchup_done)) },
            )
        }
    }
}

@Composable
private fun TeamSelectionBars(
    entries: List<TeamSelectionBarEntry>,
    actions: TeamSelectionActions,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val background = colors.background
    val surface = colors.surfaceContainerHigh
    val textColor = colors.onSurface
    val barMinHeight = 96.dp
    val barSpacing = 12.dp
    val awayHeightPx = remember { mutableIntStateOf(0) }
    val homeHeightPx = remember { mutableIntStateOf(0) }
    val inspectionMode = LocalInspectionMode.current
    val density = LocalDensity.current
    val badgeSizePx = with(density) { TeamSelectionVsOuterSize.toPx() }
    val spacingPx = with(density) { barSpacing.toPx() }
    val fallbackBarHeightPx = with(density) { barMinHeight.toPx() }

    fun resolveBarHeight(measuredPx: Float): Float {
        val resolved = if (measuredPx > 0f) measuredPx else fallbackBarHeightPx
        return if (inspectionMode) minOf(resolved, fallbackBarHeightPx) else resolved
    }
    val resolvedAwayHeightPx = resolveBarHeight(awayHeightPx.intValue.toFloat())
    val resolvedHomeHeightPx = resolveBarHeight(homeHeightPx.intValue.toFloat())
    val columnHeightPx = resolvedAwayHeightPx + spacingPx + resolvedHomeHeightPx
    val badgeTop = (columnHeightPx - badgeSizePx) / 2f
    val badgeBounds =
        Rect(
            left = 0f,
            top = badgeTop,
            right = badgeSizePx,
            bottom = badgeTop + badgeSizePx,
        )
    val awayBounds =
        Rect(
            left = 0f,
            top = 0f,
            right = badgeSizePx,
            bottom = resolvedAwayHeightPx,
        )
    val homeTop = awayBounds.bottom + spacingPx
    val homeBounds =
        Rect(
            left = 0f,
            top = homeTop,
            right = badgeSizePx,
            bottom = homeTop + resolvedHomeHeightPx,
        )
    val activeSlot = entries.firstOrNull { it.isActive }?.slot
    val topBorderAlpha = if (activeSlot == TeamSlot.Away) ACTIVE_BORDER_ALPHA else 0f
    val bottomBorderAlpha = if (activeSlot == TeamSlot.Home) ACTIVE_BORDER_ALPHA else 0f
    val topBorderColor = primary.copy(alpha = topBorderAlpha)
    val bottomBorderColor = primary.copy(alpha = bottomBorderAlpha)
    val awayBadgeClip = badgeBorderClip(awayBounds, badgeBounds)
    val homeBadgeClip = badgeBorderClip(homeBounds, badgeBounds)
    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(barSpacing),
        ) {
            entries.forEach { entry ->
                val entryModifier =
                    when (entry.slot) {
                        TeamSlot.Away -> {
                            Modifier.onSizeChanged { size ->
                                if (awayHeightPx.intValue != size.height) {
                                    awayHeightPx.intValue = size.height
                                }
                            }
                        }

                        TeamSlot.Home -> {
                            Modifier.onSizeChanged { size ->
                                if (homeHeightPx.intValue != size.height) {
                                    homeHeightPx.intValue = size.height
                                }
                            }
                        }
                    }
                TeamSelectionBar(
                    entry = entry,
                    actions = actions,
                    minHeight = barMinHeight,
                    modifier = entryModifier,
                )
            }
        }
        if (entries.size >= 2) {
            MatchupVsBadge(
                background = surface,
                backgroundBorderColor = background,
                topBorderColor = topBorderColor,
                bottomBorderColor = bottomBorderColor,
                topBorderClip = awayBadgeClip,
                bottomBorderClip = homeBadgeClip,
                textColor = textColor,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun TeamSelectionBar(
    entry: TeamSelectionBarEntry,
    actions: TeamSelectionActions,
    minHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val surface = colors.surfaceContainerHigh
    val muted = colors.onSurfaceVariant
    val team = entry.team
    val label = stringResource(entry.labelRes)
    val query = entry.query
    val isActive = entry.isActive
    val slot = entry.slot
    val onQueryChange =
        remember(actions, slot) {
            { updated: String -> actions.dispatch(TeamSelectionViewModel.Intent.QueryChanged(slot, updated)) }
        }
    val onActivate =
        remember(actions, slot) {
            { actions.dispatch(TeamSelectionViewModel.Intent.Activate(slot)) }
        }
    val focusRequester = remember { FocusRequester() }
    val trailingIconModifier = remember { Modifier.size(32.dp) }

    val cardColor = if (isActive) surface else surface.copy(alpha = 0.92f)
    val activeBorder =
        if (isActive) {
            BorderStroke(TeamSelectionActiveBorderWidth, primary.copy(alpha = ACTIVE_BORDER_ALPHA))
        } else {
            null
        }

    Surface(
        onClick = onActivate,
        enabled = !isActive,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = minHeight),
        shape = RoundedCornerShape(30.dp),
        color = cardColor,
        border = activeBorder,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        PaddingValues(
                            horizontal = 20.dp,
                            vertical = 18.dp,
                        ),
                    ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TeamBarLabel(
                label = label,
                color = muted,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                    val textStyleBase = teamSelectionInputTextStyle()
                    val textMaxWidth = maxWidth - TeamSelectionBadgeSize - 14.dp
                    val fontWidth =
                        rememberFittingFontWidth(
                            textStyle = textStyleBase,
                            maxWidth = textMaxWidth,
                        )
                    val textStyle = textStyleBase.withFontWidth(fontWidth)

                    if (isActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TeamAbbreviationBadge(
                                team = team,
                                size = TeamSelectionBadgeSize,
                                isEmpty = true,
                            )
                            TeamSearchField(
                                query = query,
                                textStyle = textStyle,
                                placeholder = stringResource(R.string.team_search_placeholder),
                                placeholderColor = muted.copy(alpha = 0.7f),
                                fontWidth = fontWidth,
                                onQueryChange = onQueryChange,
                                focusRequester = focusRequester,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Crossfade(
                            targetState = team,
                            label = "TeamSelectionSummaryCrossfade",
                        ) { selectedTeam ->
                            TeamSelectionSummary(
                                team = selectedTeam,
                                textStyle = textStyle,
                                fontWidth = fontWidth,
                            )
                        }
                    }
                }
                when {
                    isActive -> {
                        CloseIconButton(
                            contentDescription = stringResource(R.string.cancel_team_search),
                            tint = primary,
                            onClick = { actions.dispatch(TeamSelectionViewModel.Intent.CancelEdit) },
                            background = primary.copy(alpha = 0.16f),
                            modifier = trailingIconModifier,
                        )
                    }

                    else -> {
                        Box(
                            modifier = trailingIconModifier,
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = muted.copy(alpha = 0.7f),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamBarLabel(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalContentColor provides color) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label.uppercase(Locale.ROOT),
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                        lineHeightStyle = SingleLineHeightStyle,
                    ),
            )
        }
    }
}

@Composable
private fun TeamSearchField(
    query: String,
    textStyle: TextStyle,
    placeholder: String,
    placeholderColor: Color,
    fontWidth: FontWidth?,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(query, selection = TextRange(query.length)))
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    BasicTextField(
        value = fieldValue,
        onValueChange = { updated ->
            fieldValue = updated
            onQueryChange(updated.text)
        },
        singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        modifier = modifier.focusRequester(focusRequester),
        decorationBox = { innerTextField ->
            Box(
                contentAlignment = Alignment.CenterStart,
            ) {
                if (fieldValue.text.isEmpty()) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val placeholderStyle =
                            reduceFontWidthIfNeeded(
                                text = placeholder,
                                textStyle = textStyle,
                                fontWidth = fontWidth,
                            )
                        Text(
                            text = placeholder,
                            color = placeholderColor,
                            style = placeholderStyle,
                            maxLines = 1,
                            autoSize = TextAutoSize.StepBased(maxFontSize = placeholderStyle.fontSize),
                        )
                    }
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun CloseIconButton(
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color? = null,
) {
    Box(
        modifier =
            modifier
                .clip(CircleShape)
                .then(if (background != null) Modifier.background(background) else Modifier)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = contentDescription,
            tint = tint,
        )
    }
}

@Composable
private fun TeamSelectionSummary(
    team: AnyTeam,
    textStyle: TextStyle,
    fontWidth: FontWidth?,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TeamAbbreviationBadge(
                team = team,
                size = TeamSelectionBadgeSize,
            )
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val textStyle =
                    reduceFontWidthIfNeeded(
                        text = team.name,
                        textStyle = textStyle,
                        fontWidth = fontWidth,
                    )
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = team.name,
                    style = textStyle,
                    autoSize = TextAutoSize.StepBased(maxFontSize = textStyle.fontSize),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun teamSelectionInputTextStyle(): TextStyle {
    val baseStyle = MaterialTheme.typography.headlineSmall
    return remember(baseStyle) {
        baseStyle.copy(
            fontWeight = FontWeight.Medium,
            lineHeight = baseStyle.fontSize,
            lineHeightStyle = SingleLineHeightStyle,
        )
    }
}

@Composable
internal fun rememberFittingFontWidth(
    textStyle: TextStyle,
    maxWidth: Dp,
): FontWidth? {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxWidthPx =
        remember(maxWidth, density) {
            with(density) { maxWidth.toPx() }.roundToInt().toFloat().coerceAtLeast(0f)
        }
    return remember(textStyle, maxWidthPx) {
        computeFittingFontWidth(
            textMeasurer = textMeasurer,
            textStyle = textStyle,
            maxWidthPx = maxWidthPx,
        )
    }
}

private val PreviewTeamSelectionActions =
    TeamSelectionActions(
        dispatch = {},
        onTeamSelect = {},
        onGameSelect = {},
    )

@PreviewLightDark
@Composable
private fun TeamSelectionPreviewBothSelected() {
    PlayerNumberTheme {
        TeamSelectionBarsPreviewContent(
            awayTeam = NhlTeamRefs.UTAH,
            homeTeam = NhlTeamRefs.NSH,
            activeSlot = null,
        )
    }
}

@PreviewLightDark
@Composable
private fun TeamSelectionPreviewAwaySelectedSearchHome() {
    PlayerNumberTheme {
        TeamSelectionBarsPreviewContent(
            awayTeam = NbaTeamRefs.HOU,
            homeTeam = NbaTeamRefs.LAL,
            activeSlot = TeamSlot.Home,
        )
    }
}

@PreviewLightDark
@Composable
private fun TeamSelectionPreviewHomeSelectedSearchAway() {
    PlayerNumberTheme {
        TeamSelectionBarsPreviewContent(
            awayTeam = NbaTeamRefs.BOS,
            homeTeam = NbaTeamRefs.CHA,
            activeSlot = TeamSlot.Away,
        )
    }
}

@PreviewLightDark
@Composable
private fun TeamSelectionPreviewSearchingWithQuery() {
    PlayerNumberTheme {
        TeamSelectionBarsPreviewContent(
            awayTeam = MlbTeamRefs.TOR,
            homeTeam = MlbTeamRefs.NYY,
            activeSlot = TeamSlot.Away,
            query = "Tor",
        )
    }
}

@Composable
private fun TeamSelectionBarsPreviewContent(
    awayTeam: AnyTeam,
    homeTeam: AnyTeam,
    activeSlot: TeamSlot?,
    query: String = "",
) {
    val colors = MaterialTheme.colorScheme
    val state =
        TeamSelectionViewModel.State(
            edit = activeSlot?.let { MatchupEdit(it) },
            activeQuery = query,
        )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(colors.background),
    ) {
        val entries =
            teamSelectionBarEntries(
                awayTeam = awayTeam,
                homeTeam = homeTeam,
                state = state,
            )
        TeamSelectionBars(
            entries = entries,
            actions = PreviewTeamSelectionActions,
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}

private fun teamSelectionBarEntries(
    awayTeam: AnyTeam,
    homeTeam: AnyTeam,
    state: TeamSelectionViewModel.State,
): List<TeamSelectionBarEntry> =
    listOf(
        TeamSelectionBarEntry(
            slot = TeamSlot.Away,
            labelRes = R.string.away_team_label,
            team = state.edit?.pendingOpponent?.takeIf { state.activeSlot == TeamSlot.Home } ?: awayTeam,
            query = state.activeQuery,
            isActive = state.activeSlot == TeamSlot.Away,
        ),
        TeamSelectionBarEntry(
            slot = TeamSlot.Home,
            labelRes = R.string.home_team_label,
            team = state.edit?.pendingOpponent?.takeIf { state.activeSlot == TeamSlot.Away } ?: homeTeam,
            query = state.activeQuery,
            isActive = state.activeSlot == TeamSlot.Home,
        ),
    )
