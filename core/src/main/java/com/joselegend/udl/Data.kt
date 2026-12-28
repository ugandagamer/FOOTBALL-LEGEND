package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import java.util.WeakHashMap
import kotlin.random.Random

data class Player(
    val name: String, val position: String, val rating: Int, val number: Int,
    var form: Int = 0
) {
    val price: Int get() = rating * 100_000
    val effectiveRating: Int get() = (rating + form).coerceIn(40, 99)
}

data class Team(
    val league: String, val country: String, val name: String, val short: String,
    val primary: Color, val secondary: Color,
    val overall: Int, val attack: Int, val midfield: Int, val defense: Int,
    var players: MutableList<Player> = mutableListOf()
)

data class FormPos(val x: Float, val y: Float, val role: String)
data class Formation(val name: String, val positions: List<FormPos>)

enum class MatchContext { QUICK, LEAGUE, TOURNAMENT, MASTER_LEAGUE }

data class GoalEvent(val scorer: String, val team: Int, val minute: Int)

data class MatchResult(
    val homeTeam: Team, val awayTeam: Team,
    val homeScore: Int, val awayScore: Int,
    val goals: List<GoalEvent>,
    val homeShots: Int, val awayShots: Int,
    val homePossession: Float
) {
    fun scoreForTeam(team: Team): Int = when {
        homeTeam == team -> homeScore
        awayTeam == team -> awayScore
        else -> 0
    }
    val playerScore: Int get() = homeScore
    val oppScore: Int get() = awayScore
}

data class StandingsRow(
    val teamIdx: Int, val team: Team,
    var played: Int = 0, var won: Int = 0, var drawn: Int = 0, var lost: Int = 0,
    var gf: Int = 0, var ga: Int = 0
) {
    val points: Int get() = won * 3 + drawn
    val gd: Int get() = gf - ga
}

class LeagueState(
    val name: String,
    val teams: List<Team>,
    val standings: MutableList<StandingsRow>,
    val fixtures: MutableList<List<Pair<Int, Int>>>,
    var currentRound: Int,
    val playerTeamIdx: Int
) {
    fun playerFixture(): Pair<Int, Int>? {
        if (currentRound >= fixtures.size) return null
        return fixtures[currentRound].firstOrNull { it.first == playerTeamIdx || it.second == playerTeamIdx }
    }
    fun isComplete(): Boolean = currentRound >= fixtures.size
}

class MasterLeagueState(
    var league: LeagueState,
    var budget: Int,
    val playerTeam: Team,
    var seasonNumber: Int = 1
)

data class CareerStats(
    var matches: Int = 0,
    var wins: Int = 0, var draws: Int = 0, var losses: Int = 0,
    var goalsFor: Int = 0, var goalsAgainst: Int = 0,
    var leagueTitles: Int = 0, var cupTitles: Int = 0, var tournamentTitles: Int = 0
) {
    fun recordMatch(playerScore: Int, oppScore: Int) {
        matches++
        goalsFor += playerScore
        goalsAgainst += oppScore
        when {
            playerScore > oppScore -> wins++
            playerScore < oppScore -> losses++
            else -> draws++
        }
    }
}

data class MatchScorer(val minute: Int, val playerName: String)

class BracketMatch(
    var home: Team, var away: Team,
    var homeScore: Int = -1, var awayScore: Int = -1,
    var played: Boolean = false,
    val homeScorers: MutableList<MatchScorer> = mutableListOf(),
    val awayScorers: MutableList<MatchScorer> = mutableListOf()
) {
    val winner: Team? get() = when {
        !played -> null
        homeScore > awayScore -> home
        awayScore > homeScore -> away
        else -> home
    }
}

enum class TournamentStage { GROUP, KNOCKOUT, FINISHED }

enum class TournamentFormat { KNOCKOUT, GROUP_KNOCKOUT }

data class GroupEntry(val team: Team) {
    var played: Int = 0
    var won: Int = 0
    var drawn: Int = 0
    var lost: Int = 0
    var gf: Int = 0
    var ga: Int = 0
    val points: Int get() = won * 3 + drawn
    val gd: Int get() = gf - ga
}

class TournamentState(
    val name: String,
    val playerTeam: Team,
    val bracket: MutableList<MutableList<BracketMatch>> = mutableListOf(),
    var currentRound: Int = 0,
    var playerMatchIndex: Int = -1,
    var finished: Boolean = false,
    var playerWon: Boolean = false,
    var needsAdvance: Boolean = false,
    val format: TournamentFormat = TournamentFormat.KNOCKOUT,
    var stage: TournamentStage = TournamentStage.KNOCKOUT,
    val groupA: MutableList<Team>? = null,
    val groupB: MutableList<Team>? = null,
    val groupMatches: MutableList<BracketMatch>? = null,
    val playerMatchIndices: MutableList<Int>? = null,
    var currentGroupRound: Int = 0
)

data class TournamentDef(
    val name: String,
    val teamCount: Int,
    val pool: List<Team>,
    val hasGroupStage: Boolean = false
)

object Db {
    private fun hexToColor(hex: String): Color {
        val h = hex.trim().removePrefix("#")
        val padded = when (h.length) {
            6 -> "${h}FF"
            8 -> h
            else -> "FFFFFFFF"
        }
        return Color.valueOf(padded)
    }

    private const val RAW_TEAMS = """
Premier League|England|Manchester City|MCI|#6CABDD|#FFFFFF|91|90|90|88
Premier League|England|Arsenal|ARS|#EF0107|#FFFFFF|88|88|87|87
Premier League|England|Liverpool|LIV|#C8102E|#FFFFFF|87|88|85|86
Premier League|England|Manchester United|MUN|#DA291C|#FBE122|84|85|83|83
Premier League|England|Chelsea|CHE|#034694|#FFFFFF|84|84|84|83
Premier League|England|Tottenham Hotspur|TOT|#132257|#FFFFFF|83|84|82|82
Premier League|England|Newcastle United|NEW|#241F20|#FFFFFF|82|82|80|82
Premier League|England|Aston Villa|AVL|#670E36|#95BFE5|81|82|80|80
Premier League|England|Brighton|BHA|#0057B8|#FFFFFF|79|79|80|77
Premier League|England|West Ham United|WHU|#7A263A|#1BB1E7|78|77|78|79
Premier League|England|Everton|EVE|#003399|#FFFFFF|76|74|75|77
Premier League|England|Wolverhampton|WOL|#FDB913|#231F20|75|75|75|75
Premier League|England|Crystal Palace|CRY|#1B458F|#C4122E|75|76|74|75
Premier League|England|Leicester City|LEI|#003090|#FDBE11|73|74|72|74
La Liga|Spain|Real Madrid|RMA|#FEBE10|#FFFFFF|92|91|90|89
La Liga|Spain|Barcelona|BAR|#A50044|#004D98|89|90|88|87
La Liga|Spain|Atletico Madrid|ATM|#CB3524|#FFFFFF|86|85|86|87
La Liga|Spain|Sevilla|SEV|#D40024|#FFFFFF|80|79|80|81
La Liga|Spain|Real Sociedad|RSO|#0067B1|#FFFFFF|80|80|81|79
La Liga|Spain|Villarreal|VIL|#FFE667|#005187|78|79|79|76
La Liga|Spain|Valencia|VAL|#F18E00|#000000|76|75|76|76
La Liga|Spain|Athletic Bilbao|ATH|#EE2523|#FFFFFF|77|76|77|77
La Liga|Spain|Real Betis|BET|#00954C|#FFFFFF|77|77|78|76
La Liga|Spain|Girona|GIR|#D4001A|#FFFFFF|76|78|75|73
La Liga|Spain|Osasuna|OSA|#DA291C|#0A346F|74|74|74|74
La Liga|Spain|Celta Vigo|CEL|#8AC3EE|#FFFFFF|73|73|73|73
Bundesliga|Germany|Bayern Munich|FCB|#DC052D|#FFFFFF|90|91|89|88
Bundesliga|Germany|Borussia Dortmund|BVB|#FDE100|#000000|85|86|84|84
Bundesliga|Germany|RB Leipzig|RBL|#DD0741|#FFFFFF|83|84|83|82
Bundesliga|Germany|Bayer Leverkusen|B04|#E32221|#000000|86|87|86|85
Bundesliga|Germany|Eintracht Frankfurt|SGE|#E1000F|#000000|78|79|77|78
Bundesliga|Germany|Wolfsburg|WOB|#65B32E|#FFFFFF|76|76|76|76
Bundesliga|Germany|Freiburg|SCF|#5D1A1F|#000000|76|75|76|77
Bundesliga|Germany|Union Berlin|FCU|#EB1923|#FFFFFF|74|73|74|76
Bundesliga|Germany|Mainz|M05|#C3141E|#FFFFFF|74|74|74|74
Bundesliga|Germany|Hoffenheim|TSG|#1961B5|#FFFFFF|75|76|75|74
Bundesliga|Germany|Werder Bremen|SVW|#1D9053|#FFFFFF|74|75|74|74
Bundesliga|Germany|Stuttgart|VFB|#FFFFFF|#E32219|77|78|77|76
Serie A|Italy|Inter|INT|#0068A8|#000000|87|88|87|87
Serie A|Italy|AC Milan|MIL|#FB090B|#000000|85|85|85|85
Serie A|Italy|Juventus|JUV|#000000|#FFFFFF|84|84|84|85
Serie A|Italy|Napoli|NAP|#12A0D7|#FFFFFF|83|84|83|82
Serie A|Italy|Roma|ROM|#8E1F2F|#F0BC42|82|82|82|82
Serie A|Italy|Lazio|LAZ|#87D8F7|#FFFFFF|81|82|81|80
Serie A|Italy|Atalanta|ATA|#1D71B8|#000000|82|84|81|79
Serie A|Italy|Fiorentina|FIO|#4D2C8B|#FFFFFF|78|79|78|77
Serie A|Italy|Bologna|BOL|#A21C25|#1E2A55|78|78|79|77
Serie A|Italy|Torino|TOR|#A6192E|#FFFFFF|75|74|75|76
Serie A|Italy|Udinese|UDI|#000000|#FFFFFF|73|73|73|74
Serie A|Italy|Genoa|GEN|#B71F2E|#00265D|73|73|73|73
Ligue 1|France|Paris Saint-Germain|PSG|#004170|#DA291C|88|89|88|86
Ligue 1|France|Monaco|ASM|#E20E0E|#FFFFFF|82|83|81|81
Ligue 1|France|Marseille|OM|#2FAEE0|#FFFFFF|81|82|80|80
Ligue 1|France|Lyon|OL|#DA001A|#004B8D|79|80|79|78
Ligue 1|France|Lille|LIL|#E01E13|#FFFFFF|79|79|79|79
Ligue 1|France|Nice|NIC|#ED1C24|#000000|77|77|77|77
Ligue 1|France|Rennes|REN|#E23A2E|#000000|77|78|77|76
Ligue 1|France|Lens|RCL|#E71D25|#FFE500|76|76|76|76
Ligue 1|France|Strasbourg|RCS|#009AE4|#FFFFFF|74|74|74|74
Ligue 1|France|Nantes|NAN|#FDC300|#00864D|73|73|73|73
Ligue 1|France|Reims|SDR|#EE2223|#FFFFFF|73|73|73|73
Ligue 1|France|Montpellier|MHSC|#003B7E|#F5761A|73|73|73|73
National|Brazil|Brazil|BRA|#009C3B|#FFDF00|92|92|91|90
National|Argentina|Argentina|ARG|#74ACDF|#FFFFFF|91|92|90|89
National|France|France NT|FRA|#0055A4|#FFFFFF|90|90|89|89
National|England|England NT|ENG|#FFFFFF|#CE1124|88|88|87|87
National|Spain|Spain NT|ESP|#AA151B|#F1BF00|88|88|88|87
National|Germany|Germany NT|GER|#000000|#DD0000|87|87|87|86
National|Portugal|Portugal NT|POR|#006600|#FF0000|87|88|86|86
National|Netherlands|Netherlands NT|NED|#F36C21|#FFFFFF|86|87|85|86
National|Uganda|Uganda|UGA|#000000|#FCDC04|74|74|73|74
National|Nigeria|Nigeria|NGA|#008751|#FFFFFF|80|80|79|80
National|Senegal|Senegal|SEN|#00853F|#FDEF42|82|82|81|82
National|Egypt|Egypt|EGY|#CE1126|#FFFFFF|79|79|79|79
National|Morocco|Morocco|MAR|#C1272D|#006233|82|82|81|82
National|Cameroon|Cameroon|CMR|#007A5E|#CE1126|78|78|77|78
National|Ghana|Ghana|GHA|#006B3F|#FCD116|77|77|77|77
National|Ivory Coast|Ivory Coast|CIV|#F77F00|#FFFFFF|78|79|77|77
"""

    val leagues: List<String> get() = rawTeams.map { it.league }.distinct()

    val clubLeagues: List<String> get() = listOf("Premier League", "La Liga", "Bundesliga", "Serie A", "Ligue 1")

    private val rawTeams: List<Team> by lazy {
        RAW_TEAMS.trim().lines().map { line ->
            val p = line.split("|")
            val team = Team(
                league = p[0], country = p[1], name = p[2], short = p[3],
                primary = hexToColor(p[4]), secondary = hexToColor(p[5]),
                overall = p[6].toInt(), attack = p[7].toInt(),
                midfield = p[8].toInt(), defense = p[9].toInt()
            )
            team.players = generateSquad(team)
            team
        }
    }

    fun teamsInLeague(league: String): List<Team> = rawTeams.filter { it.league == league }
    fun allTeams(): List<Team> = rawTeams
    fun teamByShort(short: String): Team? = rawTeams.firstOrNull { it.short == short }

    fun leagueTeams(leagueName: String, count: Int = 8): List<Team> =
        teamsInLeague(leagueName).sortedByDescending { it.overall }.take(count)

    private val namePools = mapOf(
        "England" to listOf("Smith", "Walker", "Price", "Bennett", "Hayes", "Cole", "Wright", "Hall"),
        "Spain" to listOf("Garcia", "Lopez", "Sanchez", "Torres", "Ruiz", "Navarro", "Vidal", "Serrano"),
        "Germany" to listOf("Müller", "Schmidt", "Weber", "Fischer", "Wagner", "Becker", "Hoffmann", "Koch"),
        "Italy" to listOf("Rossi", "Russo", "Ferrari", "Esposito", "Bianchi", "Romano", "Colombo", "Ricci"),
        "France" to listOf("Dubois", "Leroy", "Moreau", "Simon", "Laurent", "Lefebvre", "Mercier", "Blanc"),
        "Brazil" to listOf("Silva", "Santos", "Oliveira", "Souza", "Costa", "Pereira", "Almeida", "Lima"),
        "Argentina" to listOf("Gonzalez", "Rodriguez", "Fernandez", "Lopez", "Diaz", "Perez", "Alvarez", "Romero"),
        "Portugal" to listOf("Silva", "Santos", "Ferreira", "Pereira", "Costa", "Ribeiro", "Carvalho", "Almeida"),
        "Netherlands" to listOf("de Jong", "van Dijk", "Bakker", "Visser", "Smit", "Meijer", "de Boer", "Mulder"),
        "Uganda" to listOf("Okello", "Ssekabira", "Mukasa", "Kizito", "Sserwadda", "Byaruhanga", "Wasswa", "Kyambadde"),
        "Nigeria" to listOf("Okafor", "Adeyemi", "Okonkwo", "Balogun", "Eze", "Nwosu", "Chukwu", "Obi"),
        "Senegal" to listOf("Diallo", "Sarr", "Ndiaye", "Gueye", "Cisse", "Faye", "Ndoye", "Seck"),
        "Egypt" to listOf("Hassan", "Ibrahim", "Mahmoud", "Ali", "Said", "Mostafa", "Fathy", "Gomaa"),
        "Morocco" to listOf("Benali", "El Amrani", "Hakimi", "Ziyech", "Benzia", "Ait Taleb", "Said", "Idrissi"),
        "Cameroon" to listOf("Etoo", "Mbia", "Nkoulou", "Onana", "Aboubakar", "Choupo", "Fai", "Ngadeu"),
        "Ghana" to listOf("Asamoah", "Mensah", "Kouassi", "Ayew", "Boateng", "Wakaso", "Agyemang", "Sarpong"),
        "Ivory Coast" to listOf("Kone", "Toure", "Bamba", "Gervinho", "Zaha", "Serey", "Gradel", "Kessie")
    )
    private val firstNames = listOf(
        "Marco", "Andrea", "Luca", "Diego", "Carlos", "Joao", "Pierre", "Thomas", "James", "Ryan",
        "Ollie", "Karim", "Yussuf", "Rafael", "Sergio", "Bruno", "Kevin", "Leon", "Nico", "Alex",
        "Mohamed", "Sadio", "Victor", "Sami", "Hakim", "Andre", "Jordan", "Mateo"
    )
    private val positions = listOf(
        "GK", "RB", "CB", "CB", "LB", "CDM", "CM", "CM", "RW", "ST", "LW",
        "GK", "CB", "LB", "CM", "ST", "RW", "LW"
    )

    private fun generateSquad(team: Team): MutableList<Player> {
        val rnd = Random(team.short.hashCode())
        val pool = namePools[team.country] ?: namePools["England"]!!
        return positions.mapIndexed { i, pos ->
            val nm = "${firstNames[rnd.nextInt(firstNames.size)]} ${pool[rnd.nextInt(pool.size)]}"
            val rating = (team.overall + rnd.nextInt(-3, 4)).coerceIn(60, 95)
            Player(nm, pos, rating, i + 1)
        }.toMutableList()
    }

    private val RAW_FORMATIONS = """
4-4-2|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.85,LM;.45,.6,CM;.45,.4,CM;.45,.15,RM;.75,.62,ST;.75,.38,ST
4-4-2 Diamond|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.5,CDM;.45,.72,CM;.45,.28,CM;.62,.5,CAM;.78,.62,ST;.78,.38,ST
4-3-3|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.7,CM;.45,.5,CDM;.45,.3,CM;.78,.85,LW;.78,.5,ST;.78,.15,RW
4-3-3 Attack|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.7,CM;.45,.5,CM;.45,.3,CM;.82,.85,LW;.82,.5,ST;.82,.15,RW
4-2-3-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.42,.65,CDM;.42,.35,CDM;.65,.85,LW;.65,.5,CAM;.65,.15,RW;.85,.5,ST
4-1-4-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.38,.5,CDM;.55,.85,LM;.55,.6,CM;.55,.4,CM;.55,.15,RM;.82,.5,ST
4-3-2-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.7,CM;.45,.5,CDM;.45,.3,CM;.68,.65,CAM;.68,.35,CAM;.88,.5,ST
3-5-2|.05,.5,GK;.22,.75,CB;.22,.5,CB;.22,.25,CB;.45,.88,LM;.45,.65,CM;.45,.5,CDM;.45,.35,CM;.45,.12,RM;.78,.62,ST;.78,.38,ST
3-4-3|.05,.5,GK;.22,.78,CB;.22,.5,CB;.22,.22,CB;.42,.85,LM;.42,.6,CM;.42,.4,CM;.42,.15,RM;.78,.85,LW;.78,.5,ST;.78,.15,RW
3-4-2-1|.05,.5,GK;.22,.78,CB;.22,.5,CB;.22,.22,CB;.42,.85,LM;.42,.62,CM;.42,.38,CM;.42,.15,RM;.68,.62,CAM;.68,.38,CAM;.88,.5,ST
5-3-2|.05,.5,GK;.22,.88,LWB;.22,.7,CB;.22,.5,CB;.22,.3,CB;.22,.12,RWB;.48,.7,CM;.48,.5,CM;.48,.3,CM;.78,.62,ST;.78,.38,ST
4-5-1|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.45,.88,LM;.45,.7,CM;.45,.5,CDM;.45,.3,CM;.45,.12,RM;.85,.5,ST
4-1-2-1-2|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.4,.5,CDM;.55,.75,CM;.55,.25,CM;.68,.5,CAM;.85,.62,ST;.85,.38,ST
4-2-2-2|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.42,.6,CDM;.42,.4,CDM;.65,.85,LW;.65,.15,RW;.85,.62,ST;.85,.38,ST
4-2-4|.05,.5,GK;.2,.85,LB;.2,.65,CB;.2,.35,CB;.2,.15,RB;.42,.6,CDM;.42,.4,CDM;.78,.85,LW;.78,.62,ST;.78,.38,ST;.78,.15,RW
3-6-1|.05,.5,GK;.22,.78,CB;.22,.5,CB;.22,.22,CB;.42,.88,LM;.42,.68,CM;.42,.55,CM;.42,.45,CM;.42,.32,CM;.42,.12,RM;.82,.5,ST
""".trimIndent()

    val formations: List<Formation> by lazy {
        RAW_FORMATIONS.lines().filter { it.isNotBlank() }.map { line ->
            val parts = line.split("|")
            val name = parts[0]
            val posList = parts[1].split(";").map { p ->
                val bits = p.split(",")
                FormPos(bits[0].toFloat(), bits[1].toFloat(), bits[2])
            }
            Formation(name, posList)
        }
    }

    fun formationByName(name: String): Formation =
        formations.firstOrNull { it.name == name } ?: formations.first()

    fun generateLeague(name: String, teams: List<Team>, playerTeamIdx: Int): LeagueState {
        val n = teams.size
        val standings = teams.mapIndexed { i, t -> StandingsRow(i, t) }.toMutableList()
        val fixtures = mutableListOf<List<Pair<Int, Int>>>()
        val idx = (0 until n).toMutableList()
        for (round in 0 until n - 1) {
            val roundFixtures = mutableListOf<Pair<Int, Int>>()
            for (i in 0 until n / 2) {
                val a = idx[i]; val b = idx[n - 1 - i]
                if (round % 2 == 0) roundFixtures.add(a to b) else roundFixtures.add(b to a)
            }
            fixtures.add(roundFixtures)
            val last = idx.removeAt(n - 1)
            idx.add(1, last)
        }
        return LeagueState(name, teams, standings, fixtures, 0, playerTeamIdx)
    }
}

private object SquadStore {
    val squads = WeakHashMap<UdlGame, MutableList<Int>?>()
}

var UdlGame.playerSquad: MutableList<Int>?
    get() = SquadStore.squads[this]
    set(value) { SquadStore.squads[this] = value }

object SquadExtras {
    private const val STARTER_COUNT = 11

    fun starters(team: Team, playerSquad: MutableList<Int>?): List<Player> {
        val all = team.players
        if (playerSquad == null) return all.take(STARTER_COUNT)

        val byNumber = all.associateBy { it.number }
        val starters = playerSquad
            .mapNotNull { byNumber[it] }
            .distinctBy { it.number }

        if (starters.size >= STARTER_COUNT) return starters.take(STARTER_COUNT)

        val remaining = all.filter { p -> starters.none { it.number == p.number } }
        return (starters + remaining).take(STARTER_COUNT)
    }

    fun bench(team: Team, playerSquad: MutableList<Int>?): List<Player> {
        val starterNumbers = starters(team, playerSquad).map { it.number }.toSet()
        return team.players.filter { it.number !in starterNumbers }
    }
}

object Forms {
    fun stars(teamShort: String, playerNumber: Int): Int {
        val h = teamShort.hashCode() * 31 + playerNumber * 17
        return 2 + (h and 0x7fffffff) % 4
    }
}

enum class Difficulty(val label: String, val aiSpeedMul: Float, val aiKickMul: Float) {
    VERY_EASY("Very Easy", 0.6f, 0.7f),
    EASY("Easy", 0.75f, 0.85f),
    NORMAL("Normal", 1.0f, 1.0f),
    PROFESSIONAL("Professional", 1.2f, 1.15f),
    LEGEND("Legend", 1.4f, 1.3f)
}

enum class CameraAngle(val label: String) {
    SIDE("Side View"),
    GOAL_TO_GOAL("Goal to Goal")
}

data class GameSettings(
    var difficulty: Difficulty = Difficulty.NORMAL,
    var matchSeconds: Int = 90,
    var camera: CameraAngle = CameraAngle.SIDE,
    var ballColor: Color = Color.WHITE,
    var soundOn: Boolean = true
) {
    fun save() {
        val p = Gdx.app.getPreferences("udl")
        p.putString("difficulty", difficulty.name)
        p.putInteger("matchSeconds", matchSeconds)
        p.putString("camera", camera.name)
        p.putString("ballColor", ballColor.toString())
        p.putBoolean("soundOn", soundOn)
        p.flush()
    }
    companion object {
        fun load(): GameSettings {
            val p = Gdx.app.getPreferences("udl")
            val s = GameSettings()
            s.difficulty = try { Difficulty.valueOf(p.getString("difficulty", "NORMAL")) } catch (e: Exception) { Difficulty.NORMAL }
            s.matchSeconds = p.getInteger("matchSeconds", 90)
            s.camera = try { CameraAngle.valueOf(p.getString("camera", "SIDE")) } catch (e: Exception) { CameraAngle.SIDE }
            s.ballColor = try { Color.valueOf(p.getString("ballColor", "ffffffff")) } catch (e: Exception) { Color.WHITE }
            s.soundOn = p.getBoolean("soundOn", true)
            return s
        }
    }
}
