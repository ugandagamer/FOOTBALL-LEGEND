package com.joselegend.udl

import com.badlogic.gdx.Gdx

enum class Position(val label: String) { GK("GK"), DF("DF"), MF("MF"), FW("FW") }

enum class Difficulty(val label: String, val aiSpeed: Float, val aiSkill: Float) {
    VERY_EASY("Very Easy", 0.72f, 0.65f),
    EASY("Easy", 0.84f, 0.78f),
    NORMAL("Normal", 0.94f, 0.88f),
    PROFESSIONAL("Professional", 1.04f, 0.97f),
    LEGEND("Legend", 1.15f, 1.05f)
}

enum class CameraMode(val label: String) {
    SIDE("Side View"),
    GOAL_TO_GOAL("Goal to Goal"),
    BROADCAST("Broadcast"),
    DYNAMIC("Dynamic")
}

data class Player(
    val id: Int,
    var teamId: Int,
    var name: String,
    var pos: Position,
    var number: Int,
    var pace: Int,
    var shooting: Int,
    var passing: Int,
    var defending: Int,
    var physical: Int,
    var form: Float = 1f,
    var isStarter: Boolean = false,
    var slotIndex: Int = -1,
    var goals: Int = 0,
    var assists: Int = 0,
    var matches: Int = 0,
    var yellow: Int = 0,
    var red: Int = 0
) {
    val overall: Int
        get() = (((pace + shooting + passing + defending + physical) / 5f) * form).toInt().coerceIn(35, 99)
}

data class Team(
    val id: Int,
    var name: String,
    var shortName: String,
    var leagueId: String,
    var attack: Int,
    var midfield: Int,
    var defense: Int,
    var primary: Int,
    var secondary: Int,
    var badgeSeed: Int = 0
) {
    val rating: Int get() = (attack + midfield + defense) / 3
}

data class League(val id: String, val name: String, val country: String, val teamCount: Int)

enum class CompetitionKind { LEAGUE, KNOCKOUT, GROUP_KNOCKOUT, LEAGUE_PHASE, WORLD_CUP, AFCON, CUSTOM }

data class CompetitionTemplate(
    val id: String,
    val name: String,
    val kind: CompetitionKind,
    val teamCount: Int,
    val groupCount: Int = 0,
    val teamsPerGroup: Int = 0,
    val advancePerGroup: Int = 2,
    val advanceBestThirds: Int = 0,
    val leaguePhaseMatches: Int = 8,
    val knockoutStart: String = "R16",
    val oldFormat: Boolean = false,
    val sourceLeague: String = ""
)

data class MatchEvent(
    val minute: Int,
    val type: String,
    val playerId: Int,
    val teamId: Int,
    val detail: String = ""
)

data class Fixture(
    val id: Int,
    val round: Int,
    val stage: String,
    var home: Int,
    var away: Int,
    var groupIndex: Int = -1,
    var homeGoals: Int = -1,
    var awayGoals: Int = -1,
    var penHome: Int = -1,
    var penAway: Int = -1,
    var played: Boolean = false,
    var isUser: Boolean = false
)

data class MatchResult(
    val fixtureId: Int,
    val home: Int,
    val away: Int,
    val homeGoals: Int,
    val awayGoals: Int,
    val penHome: Int = -1,
    val penAway: Int = -1,
    val events: List<MatchEvent> = emptyList(),
    val homePossession: Int = 50,
    val homeShots: Int = 0,
    val awayShots: Int = 0,
    val homeScorers: List<Pair<String, Int>> = emptyList(),
    val awayScorers: List<Pair<String, Int>> = emptyList(),
    val homeAssists: List<Pair<String, Int>> = emptyList(),
    val awayAssists: List<Pair<String, Int>> = emptyList()
)

data class StandingRow(val teamId: Int) {
    var played = 0
    var won = 0
    var drawn = 0
    var lost = 0
    var gf = 0
    var ga = 0
    var pts = 0
    val gd: Int get() = gf - ga
}

object GameState {
    var coins: Int = 500
    var difficulty: Difficulty = Difficulty.NORMAL
    var durationSeconds: Int = 120
    var cameraMode: CameraMode = CameraMode.SIDE
    var selectedTeamId: Int = -1
    var activeTournament: Tournament? = null
    val history = mutableListOf<MatchResult>()
    val lastRoundResults = mutableListOf<MatchResult>()
    var lastRoundNumber: Int = 0

    fun save() {
        try {
            val sb = StringBuilder()
            sb.appendLine("coins=$coins")
            sb.appendLine("diff=${difficulty.name}")
            sb.appendLine("dur=$durationSeconds")
            sb.appendLine("cam=${cameraMode.name}")
            sb.appendLine("team=$selectedTeamId")
            for (r in history.takeLast(30)) sb.appendLine("h=${r.home},${r.away},${r.homeGoals},${r.awayGoals}")
            Gdx.files.local("udl_save.txt").writeString(sb.toString(), false)
        } catch (_: Throwable) {}
    }

    fun load() {
        try {
            val f = Gdx.files.local("udl_save.txt")
            if (!f.exists()) return
            for (line in f.readString().split("\n")) {
                val p = line.split("=", limit = 2)
                if (p.size < 2) continue
                when (p[0]) {
                    "coins" -> coins = p[1].toIntOrNull() ?: coins
                    "diff" -> runCatching { Difficulty.valueOf(p[1]) }.getOrNull()?.let { difficulty = it }
                    "dur" -> durationSeconds = p[1].toIntOrNull() ?: durationSeconds
                    "cam" -> runCatching { CameraMode.valueOf(p[1]) }.getOrNull()?.let { cameraMode = it }
                    "team" -> selectedTeamId = p[1].toIntOrNull() ?: selectedTeamId
                }
            }
        } catch (_: Throwable) {}
    }
}
