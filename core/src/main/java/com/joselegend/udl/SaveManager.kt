package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.utils.Json
import com.badlogic.gdx.utils.JsonWriter

object SaveManager {
    private const val PREFS_NAME = "udl_save_v1"
    private const val KEY_LEAGUE_JSON = "league_state_json"
    private const val KEY_PLAYER_SQUAD = "player_squad_csv"
    private const val KEY_FORMATION_NAME = "player_formation_name"
    private const val KEY_CAREER_TITLES = "career_league_titles"
    private const val KEY_CAREER_JSON = "career_json"

    private val json = Json().apply {
        setOutputType(JsonWriter.OutputType.json)
        setIgnoreUnknownFields(true)
    }

    private fun prefs(): Preferences = Gdx.app.getPreferences(PREFS_NAME)

    data class SavedStanding(
        var teamShort: String = "",
        var teamIdx: Int = 0,
        var played: Int = 0,
        var won: Int = 0,
        var drawn: Int = 0,
        var lost: Int = 0,
        var gf: Int = 0,
        var ga: Int = 0
    )

    data class SavedFixture(
        var first: Int = 0,
        var second: Int = 0
    )

    data class SavedLeague(
        var name: String = "",
        var playerTeamIdx: Int = 0,
        var currentRound: Int = 0,
        var teamShorts: ArrayList<String> = arrayListOf(),
        var standings: ArrayList<SavedStanding> = arrayListOf(),
        var rounds: ArrayList<ArrayList<SavedFixture>> = arrayListOf()
    )

    fun saveAll(game: UdlGame) {
        saveCareer(game)
        saveSquad(game)
        saveLeague(game)
        prefs().flush()
    }

    fun loadAll(game: UdlGame) {
        loadCareer(game)
        loadSquad(game)
        loadLeague(game)
    }

    fun saveCareer(game: UdlGame) {
        val p = prefs()
        p.putInteger(KEY_CAREER_TITLES, game.career.leagueTitles)
        try {
            p.putString(KEY_CAREER_JSON, json.toJson(game.career))
        } catch (_: Throwable) {
            // leagueTitles integer fallback is already stored
        }
        p.flush()
    }

    fun loadCareer(game: UdlGame) {
        val p = prefs()
        val raw = p.getString(KEY_CAREER_JSON, "")
        if (raw.isNotBlank()) {
            try {
                val loaded: CareerStats? = json.fromJson(CareerStats::class.java, raw)
                if (loaded != null) {
                    game.career = loaded
                    return
                }
            } catch (_: Throwable) {
                // Fall back to integer field below
            }
        }
        if (p.contains(KEY_CAREER_TITLES)) {
            game.career.leagueTitles = p.getInteger(KEY_CAREER_TITLES, game.career.leagueTitles)
        }
    }

    fun saveSquad(game: UdlGame) {
        val p = prefs()
        val squad = game.playerSquad
        if (squad != null && squad.isNotEmpty()) {
            p.putString(KEY_PLAYER_SQUAD, squad.joinToString(","))
        } else {
            p.remove(KEY_PLAYER_SQUAD)
        }

        val formationName = game.playerFormation?.name
        if (!formationName.isNullOrBlank()) {
            p.putString(KEY_FORMATION_NAME, formationName)
        } else {
            p.remove(KEY_FORMATION_NAME)
        }
        p.flush()
    }

    fun loadSquad(game: UdlGame) {
        val p = prefs()
        val csv = p.getString(KEY_PLAYER_SQUAD, "")
        if (csv.isNotBlank()) {
            val parsed = csv.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .toMutableList()
            if (parsed.isNotEmpty()) {
                game.playerSquad = parsed
            }
        }

        val formationName = p.getString(KEY_FORMATION_NAME, "")
        if (formationName.isNotBlank()) {
            Db.formations.firstOrNull { it.name == formationName }?.let {
                game.playerFormation = it
            }
        }
    }

    fun saveLeague(game: UdlGame) {
        val p = prefs()
        val league = game.leagueState
        if (league == null) {
            p.remove(KEY_LEAGUE_JSON)
            p.flush()
            return
        }

        val payload = SavedLeague(
            name = league.name,
            playerTeamIdx = league.playerTeamIdx,
            currentRound = league.currentRound,
            teamShorts = ArrayList(league.teams.map { it.short }),
            standings = ArrayList(league.standings.map { row ->
                SavedStanding(
                    teamShort = row.team.short,
                    teamIdx = row.teamIdx,
                    played = row.played,
                    won = row.won,
                    drawn = row.drawn,
                    lost = row.lost,
                    gf = row.gf,
                    ga = row.ga
                )
            }),
            rounds = ArrayList(league.fixtures.map { round ->
                ArrayList(round.map { (a, b) -> SavedFixture(a, b) })
            })
        )

        p.putString(KEY_LEAGUE_JSON, json.toJson(payload))
        p.flush()
    }

    fun loadLeague(game: UdlGame) {
        val p = prefs()
        val raw = p.getString(KEY_LEAGUE_JSON, "")
        if (raw.isBlank()) return

        try {
            val payload: SavedLeague = json.fromJson(SavedLeague::class.java, raw) ?: return
            if (payload.teamShorts.isEmpty()) return

            val allTeams = Db.allTeams()
            val fallbackTeam = allTeams.firstOrNull() ?: return
            val teams = payload.teamShorts.map { shortCode ->
                Db.teamByShort(shortCode)
                    ?: allTeams.firstOrNull { it.short.equals(shortCode, ignoreCase = true) }
                    ?: fallbackTeam
            }

            val standings = payload.standings.mapIndexed { idx, s ->
                val resolvedIdx = s.teamIdx.coerceIn(0, teams.lastIndex)
                val team = teams.getOrNull(resolvedIdx)
                    ?: Db.teamByShort(s.teamShort)
                    ?: fallbackTeam
                StandingsRow(team = team, teamIdx = resolvedIdx).apply {
                    played = s.played
                    won = s.won
                    drawn = s.drawn
                    lost = s.lost
                    gf = s.gf
                    ga = s.ga
                }
            }.toMutableList()

            val fixtures: MutableList<List<Pair<Int, Int>>> = payload.rounds.map { round ->
                round.map { fx -> fx.first to fx.second }
            }.toMutableList()

            val safePlayerIdx = payload.playerTeamIdx.coerceIn(0, teams.lastIndex)
            val safeRound = payload.currentRound.coerceIn(0, fixtures.size)
            val state = LeagueState(
                name = payload.name,
                teams = teams,
                playerTeamIdx = safePlayerIdx,
                currentRound = safeRound,
                standings = standings,
                fixtures = fixtures
            )

            game.leagueState = state
            game.playerTeam = teams[safePlayerIdx]
        } catch (_: Throwable) {
            // Ignore malformed legacy saves rather than crashing startup
        }
    }

    fun clearLeague() {
        val p = prefs()
        p.remove(KEY_LEAGUE_JSON)
        p.flush()
    }

    fun clearAll() {
        val p = prefs()
        p.clear()
        p.flush()
    }
}
