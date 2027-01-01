package ca.amandeep.playernumber

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ca.amandeep.playernumber.data.AnyTeam
import ca.amandeep.playernumber.data.JerseyNumber
import ca.amandeep.playernumber.data.LeagueCatalog
import ca.amandeep.playernumber.data.Matchup
import ca.amandeep.playernumber.data.api.EspnRosterApi
import ca.amandeep.playernumber.data.api.EspnRosterRepository
import ca.amandeep.playernumber.data.api.EspnRosterService
import ca.amandeep.playernumber.data.api.RosterRepository
import ca.amandeep.playernumber.data.api.RosterSource
import ca.amandeep.playernumber.data.api.RosterState
import ca.amandeep.playernumber.data.api.TodayGamesStore
import ca.amandeep.playernumber.data.cache.FileRosterCacheStore
import ca.amandeep.playernumber.data.teamId
import ca.amandeep.playernumber.ui.jersey.PlayerNumberUiState
import ca.amandeep.playernumber.ui.jersey.RosterStatus
import ca.amandeep.playernumber.ui.jersey.TeamRosterUiState
import ca.amandeep.playernumber.ui.jersey.toStatus
import ca.amandeep.playernumber.ui.matchup.TeamSearchEngineStore
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerNumberViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val sharedPreferences = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val rosterRepository: RosterRepository by lazy { createRosterRepository() }

    private val jerseyInputFlow = MutableStateFlow("")
    private val matchupFlow =
        MutableStateFlow(
            Matchup.restore(
                loadSavedTeam(KEY_AWAY_LEAGUE, KEY_AWAY_ABBR),
                loadSavedTeam(KEY_HOME_LEAGUE, KEY_HOME_ABBR),
            ),
        )

    val jerseyInput: StateFlow<String> = jerseyInputFlow.asStateFlow()
    internal val matchup = matchupFlow.asStateFlow()

    private val awayRosterFlow: Flow<RosterState> =
        matchupFlow.map { it.away }.distinctUntilChanged().flatMapLatest { team ->
            rosterRepository.rosterState(team).onStart { rosterRepository.refresh(team) }
        }

    private val homeRosterFlow: Flow<RosterState> =
        matchupFlow.map { it.home }.distinctUntilChanged().flatMapLatest { team ->
            rosterRepository.rosterState(team).onStart { rosterRepository.refresh(team) }
        }

    val uiState: StateFlow<PlayerNumberUiState> =
        combine(
            jerseyInputFlow,
            matchupFlow,
            awayRosterFlow,
            homeRosterFlow,
        ) { jerseyInput, matchup, awayRosterState, homeRosterState ->
            val (awayTeam, homeTeam) = matchup
            val jerseyNumber = JerseyNumber.from(jerseyInput)
            val awayTeamId = awayTeam.teamId()
            val homeTeamId = homeTeam.teamId()
            PlayerNumberUiState(
                jerseyNumber = jerseyInput,
                away =
                    TeamRosterUiState(
                        team = awayTeam,
                        player = jerseyNumber?.let { rosterRepository.findPlayer(awayTeamId, it) },
                        rosterStatus = awayRosterState.toStatus(),
                    ),
                home =
                    TeamRosterUiState(
                        team = homeTeam,
                        player = jerseyNumber?.let { rosterRepository.findPlayer(homeTeamId, it) },
                        rosterStatus = homeRosterState.toStatus(),
                    ),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyUiState(),
        )

    init {
        TeamSearchEngineStore.prewarm(
            scope = viewModelScope,
            delayMs = PREWARM_DELAY_MS,
            dispatcher = Dispatchers.Default,
        )
        TodayGamesStore.prewarm(
            scope = viewModelScope,
            delayMs = PREWARM_DELAY_MS,
            dispatcher = Dispatchers.IO,
        )
    }

    fun onJerseyInputChange(updated: String) {
        jerseyInputFlow.value = updated.filter(Char::isDigit).take(2)
    }

    internal fun updateMatchup(matchup: Matchup) {
        if (matchupFlow.value == matchup) return
        sharedPreferences
            .edit()
            .putString(KEY_AWAY_LEAGUE, matchup.away.league.name)
            .putString(KEY_AWAY_ABBR, matchup.away.abbreviation)
            .putString(KEY_HOME_LEAGUE, matchup.home.league.name)
            .putString(KEY_HOME_ABBR, matchup.home.abbreviation)
            .apply()
        matchupFlow.value = matchup
    }

    private fun emptyUiState(): PlayerNumberUiState =
        PlayerNumberUiState(
            jerseyNumber = "",
            away =
                TeamRosterUiState(
                    team = matchupFlow.value.away,
                    player = null,
                    rosterStatus =
                        RosterStatus(
                            source = RosterSource.STATIC,
                            lastUpdatedMillis = null,
                        ),
                ),
            home =
                TeamRosterUiState(
                    team = matchupFlow.value.home,
                    player = null,
                    rosterStatus =
                        RosterStatus(
                            source = RosterSource.STATIC,
                            lastUpdatedMillis = null,
                        ),
                ),
        )

    private fun createRosterRepository(): RosterRepository {
        val moshi = Moshi.Builder().build()
        val okHttpClient = OkHttpClient.Builder().build()
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl("https://site.api.espn.com/")
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()

        val service = retrofit.create(EspnRosterService::class.java)
        val api = EspnRosterApi(service, Dispatchers.IO)
        val cacheStore = FileRosterCacheStore(getApplication(), moshi, Dispatchers.IO)
        return EspnRosterRepository(
            api = api,
            cache = cacheStore,
            scope = viewModelScope,
            ioDispatcher = Dispatchers.IO,
        )
    }

    private companion object {
        private const val PREFS_NAME = "player_number_prefs"
        private const val KEY_AWAY_LEAGUE = "matchup_away_league"
        private const val KEY_AWAY_ABBR = "matchup_away_abbr"
        private const val KEY_HOME_LEAGUE = "matchup_home_league"
        private const val KEY_HOME_ABBR = "matchup_home_abbr"
        private const val PREWARM_DELAY_MS = 1_000L
    }

    private fun loadSavedTeam(
        leagueKey: String,
        abbrKey: String,
    ): AnyTeam? {
        val leagueId = sharedPreferences.getString(leagueKey, null) ?: return null
        val abbreviation = sharedPreferences.getString(abbrKey, null) ?: return null
        return LeagueCatalog
            .firstOrNull { it.id == leagueId }
            ?.teams
            ?.firstOrNull { it.abbreviation == abbreviation }
    }
}
