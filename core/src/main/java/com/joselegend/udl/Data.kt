package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import kotlin.math.sqrt

enum class CameraMode(val label: String) {
    TOP_DOWN("Tactical Top-Down"),
    BROADCAST("Broadcast Side"),
    GOAL_TO_GOAL("Goal to Goal"),
    DYNAMIC("Dynamic TV")
}

enum class Role(val short: String) { GK("GK"), DEF("DEF"), MID("MID"), FWD("FWD") }

enum class MatchState {
    KICKOFF, PLAY, THROW_IN, CORNER, GOAL_KICK, FREE_KICK, PENALTY, HALFTIME, FULLTIME
}

data class PlayerInfo(
    val name: String,
    val number: Int,
    val rating: Int,
    val role: Role,
    val pace: Float,
    val shooting: Float,
    val passing: Float,
    val tackling: Float,
    val skin: Color
)

data class TeamInfo(
    val id: String,
    val name: String,
    val shortName: String,
    val league: String,
    val primary: Color,
    val secondary: Color,
    val formation: String,
    val players: List<PlayerInfo>
) {
    val rating: Int get() = (players.map { it.rating }.average()).toInt()
    val stars: Int get() = ((rating - 60) / 8).coerceIn(1, 5)
}

data class StadiumInfo(
    val name: String,
    val grassA: Color,
    val grassB: Color,
    val line: Color,
    val crowd: Color
)

data class BallStyle(val name: String, val base: Color, val accent: Color)

data class TransferTarget(val info: PlayerInfo, val price: Int)

object GameDatabase {
    val leagues = listOf("Premier League", "La Liga", "Bundesliga")

    val formations = listOf("4-3-3", "4-4-2", "4-2-3-1", "3-5-2")

    val formationSlots: Map<String, List<Pair<Role, Pair<Float, Float>>>> = mapOf(
        "4-3-3" to listOf(
            Role.GK to Pair(0.05f, 0.50f),
            Role.DEF to Pair(0.20f, 0.14f), Role.DEF to Pair(0.17f, 0.38f),
            Role.DEF to Pair(0.17f, 0.62f), Role.DEF to Pair(0.20f, 0.86f),
            Role.MID to Pair(0.42f, 0.26f), Role.MID to Pair(0.37f, 0.50f), Role.MID to Pair(0.42f, 0.74f),
            Role.FWD to Pair(0.78f, 0.18f), Role.FWD to Pair(0.84f, 0.50f), Role.FWD to Pair(0.78f, 0.82f)
        ),
        "4-4-2" to listOf(
            Role.GK to Pair(0.05f, 0.50f),
            Role.DEF to Pair(0.20f, 0.14f), Role.DEF to Pair(0.17f, 0.38f),
            Role.DEF to Pair(0.17f, 0.62f), Role.DEF to Pair(0.20f, 0.86f),
            Role.MID to Pair(0.42f, 0.14f), Role.MID to Pair(0.38f, 0.38f),
            Role.MID to Pair(0.38f, 0.62f), Role.MID to Pair(0.42f, 0.86f),
            Role.FWD to Pair(0.80f, 0.38f), Role.FWD to Pair(0.80f, 0.62f)
        ),
        "4-2-3-1" to listOf(
            Role.GK to Pair(0.05f, 0.50f),
            Role.DEF to Pair(0.20f, 0.14f), Role.DEF to Pair(0.17f, 0.38f),
            Role.DEF to Pair(0.17f, 0.62f), Role.DEF to Pair(0.20f, 0.86f),
            Role.MID to Pair(0.34f, 0.36f), Role.MID to Pair(0.34f, 0.64f),
            Role.MID to Pair(0.58f, 0.18f), Role.MID to Pair(0.56f, 0.50f), Role.MID to Pair(0.58f, 0.82f),
            Role.FWD to Pair(0.84f, 0.50f)
        ),
        "3-5-2" to listOf(
            Role.GK to Pair(0.05f, 0.50f),
            Role.DEF to Pair(0.18f, 0.26f), Role.DEF to Pair(0.16f, 0.50f), Role.DEF to Pair(0.18f, 0.74f),
            Role.MID to Pair(0.42f, 0.12f), Role.MID to Pair(0.40f, 0.32f), Role.MID to Pair(0.36f, 0.50f),
            Role.MID to Pair(0.40f, 0.68f), Role.MID to Pair(0.42f, 0.88f),
            Role.FWD to Pair(0.80f, 0.38f), Role.FWD to Pair(0.80f, 0.62f)
        )
    )

    val stadiums = listOf(
        StadiumInfo("Wembley Night", Color(0.10f, 0.45f, 0.12f, 1f), Color(0.08f, 0.40f, 0.10f, 1f), Color.WHITE, Color(0.12f, 0.15f, 0.25f, 1f)),
        StadiumInfo("Santiago Sun", Color(0.14f, 0.52f, 0.14f, 1f), Color(0.11f, 0.46f, 0.12f, 1f), Color.WHITE, Color(0.20f, 0.35f, 0.65f, 1f)),
        StadiumInfo("Allianz Arena", Color(0.10f, 0.42f, 0.16f, 1f), Color(0.08f, 0.36f, 0.13f, 1f), Color.WHITE, Color(0.75f, 0.12f, 0.15f, 1f)),
        StadiumInfo("Stade de Africa", Color(0.16f, 0.50f, 0.15f, 1f), Color(0.12f, 0.44f, 0.12f, 1f), Color.WHITE, Color(0.85f, 0.65f, 0.10f, 1f))
    )

    val balls = listOf(
        BallStyle("Classic White", Color.WHITE, Color(0.1f, 0.1f, 0.1f, 1f)),
        BallStyle("Neon Yellow", Color(0.95f, 0.95f, 0.15f, 1f), Color(0.1f, 0.1f, 0.1f, 1f)),
        BallStyle("Champions Blue", Color(0.2f, 0.65f, 1f, 1f), Color.WHITE),
        BallStyle("Sunset Orange", Color(1f, 0.45f, 0.1f, 1f), Color(0.12f, 0.05f, 0.05f, 1f)),
        BallStyle("Carbon Black", Color(0.18f, 0.18f, 0.20f, 1f), Color.WHITE)
    )

    private fun c(hex: String): Color = Color.valueOf(hex)
    private val sk1 = Color(0.80f, 0.60f, 0.45f, 1f)
    private val sk2 = Color(0.60f, 0.43f, 0.30f, 1f)
    private val sk3 = Color(0.42f, 0.28f, 0.18f, 1f)

    private fun p(name: String, num: Int, rat: Int, role: Role, pace: Float, shot: Float, pass: Float, tack: Float, skin: Color = sk2) =
        PlayerInfo(name, num, rat, role, pace, shot, pass, tack, skin)

    private fun mkTeam(
        id: String, name: String, short: String, league: String,
        c1: String, c2: String, form: String,
        vararg ps: PlayerInfo
    ) = TeamInfo(id, name, short, league, c(c1), c(c2), form, ps.toList())

    val teams: List<TeamInfo> = listOf(
        // PREMIER LEAGUE
        mkTeam("ars", "Arsenal", "ARS", "Premier League", "#EF0107", "#FFFFFF", "4-3-3",
            p("D. Raya", 22, 84, Role.GK, 55f, 25f, 70f, 50f),
            p("B. White", 4, 82, Role.DEF, 78f, 55f, 74f, 82f),
            p("W. Saliba", 2, 85, Role.DEF, 82f, 45f, 68f, 86f),
            p("Gabriel", 6, 84, Role.DEF, 78f, 55f, 66f, 85f),
            p("J. Timber", 12, 82, Role.DEF, 80f, 55f, 75f, 82f),
            p("M. Odegaard", 8, 86, Role.MID, 76f, 82f, 88f, 68f),
            p("D. Rice", 41, 86, Role.MID, 80f, 74f, 84f, 86f),
            p("M. Merino", 23, 83, Role.MID, 72f, 78f, 82f, 80f),
            p("B. Saka", 7, 86, Role.FWD, 86f, 85f, 84f, 60f),
            p("K. Havertz", 29, 84, Role.FWD, 80f, 84f, 78f, 62f),
            p("G. Martinelli", 11, 83, Role.FWD, 90f, 80f, 76f, 55f),
            p("L. Trossard", 19, 82, Role.FWD, 82f, 82f, 78f, 52f),
            p("J. Kiwior", 15, 79, Role.DEF, 76f, 45f, 66f, 80f),
            p("T. Partey", 5, 81, Role.MID, 74f, 72f, 80f, 82f)
        ),
        mkTeam("mci", "Manchester City", "MCI", "Premier League", "#6CABDD", "#1C2C5B", "4-3-3",
            p("Ederson", 31, 86, Role.GK, 60f, 30f, 82f, 50f),
            p("K. Walker", 2, 83, Role.DEF, 88f, 52f, 72f, 82f),
            p("R. Dias", 3, 87, Role.DEF, 78f, 50f, 74f, 88f),
            p("J. Gvardiol", 24, 84, Role.DEF, 82f, 58f, 76f, 85f),
            p("N. Ake", 6, 81, Role.DEF, 78f, 50f, 70f, 82f),
            p("Rodri", 16, 90, Role.MID, 76f, 80f, 88f, 88f),
            p("K. De Bruyne", 17, 89, Role.MID, 78f, 88f, 94f, 68f),
            p("B. Silva", 20, 86, Role.MID, 82f, 82f, 88f, 72f),
            p("P. Foden", 47, 87, Role.FWD, 86f, 86f, 84f, 58f),
            p("E. Haaland", 9, 91, Role.FWD, 88f, 94f, 72f, 55f),
            p("J. Doku", 11, 84, Role.FWD, 92f, 78f, 76f, 48f),
            p("S. Savinho", 26, 81, Role.FWD, 88f, 76f, 78f, 46f),
            p("M. Kovacic", 8, 83, Role.MID, 78f, 72f, 84f, 78f),
            p("R. Lewis", 82, 80, Role.DEF, 80f, 58f, 78f, 76f)
        ),
        mkTeam("liv", "Liverpool", "LIV", "Premier League", "#C8102E", "#F6EB61", "4-3-3",
            p("Alisson", 1, 88, Role.GK, 58f, 28f, 78f, 52f),
            p("T. Alexander-Arnold", 66, 86, Role.DEF, 82f, 70f, 90f, 78f),
            p("V. van Dijk", 4, 88, Role.DEF, 78f, 58f, 76f, 90f),
            p("I. Konate", 5, 85, Role.DEF, 84f, 48f, 68f, 86f),
            p("A. Robertson", 26, 84, Role.DEF, 84f, 56f, 80f, 80f),
            p("R. Gravenberch", 38, 83, Role.MID, 80f, 72f, 82f, 80f),
            p("A. Mac Allister", 10, 85, Role.MID, 76f, 78f, 86f, 82f),
            p("D. Szoboszlai", 8, 84, Role.MID, 84f, 82f, 82f, 72f),
            p("M. Salah", 11, 90, Role.FWD, 89f, 90f, 84f, 54f),
            p("D. Nunez", 9, 82, Role.FWD, 90f, 82f, 70f, 50f),
            p("L. Diaz", 7, 85, Role.FWD, 90f, 82f, 78f, 52f),
            p("C. Gakpo", 18, 83, Role.FWD, 84f, 82f, 78f, 50f),
            p("J. Gomez", 2, 80, Role.DEF, 82f, 44f, 68f, 80f),
            p("C. Bradley", 84, 79, Role.DEF, 82f, 52f, 74f, 76f)
        ),
        mkTeam("che", "Chelsea", "CHE", "Premier League", "#034694", "#FFFFFF", "4-2-3-1",
            p("R. Sanchez", 1, 82, Role.GK, 58f, 25f, 72f, 48f),
            p("M. Gusto", 27, 81, Role.DEF, 84f, 52f, 76f, 78f),
            p("W. Fofana", 29, 81, Role.DEF, 84f, 45f, 66f, 80f),
            p("L. Colwill", 6, 82, Role.DEF, 78f, 48f, 72f, 82f),
            p("M. Cucurella", 3, 82, Role.DEF, 82f, 50f, 78f, 80f),
            p("M. Caicedo", 25, 85, Role.MID, 82f, 68f, 80f, 86f),
            p("E. Fernandez", 8, 85, Role.MID, 78f, 78f, 88f, 78f),
            p("N. Madueke", 11, 81, Role.MID, 88f, 78f, 74f, 46f),
            p("C. Palmer", 20, 87, Role.MID, 82f, 86f, 86f, 60f),
            p("P. Neto", 7, 82, Role.MID, 90f, 78f, 78f, 48f),
            p("N. Jackson", 15, 81, Role.FWD, 88f, 80f, 70f, 48f),
            p("C. Nkunku", 18, 84, Role.FWD, 84f, 84f, 80f, 50f),
            p("R. James", 24, 84, Role.DEF, 84f, 68f, 80f, 82f),
            p("R. Lavia", 45, 79, Role.MID, 78f, 64f, 78f, 78f)
        ),
        mkTeam("mun", "Manchester United", "MUN", "Premier League", "#DA291C", "#FBE122", "4-3-3",
            p("A. Onana", 24, 83, Role.GK, 60f, 28f, 76f, 50f),
            p("D. Dalot", 20, 81, Role.DEF, 84f, 55f, 76f, 78f),
            p("M. de Ligt", 4, 83, Role.DEF, 78f, 50f, 70f, 84f),
            p("L. Martinez", 6, 84, Role.DEF, 78f, 45f, 74f, 86f),
            p("N. Mazraoui", 3, 82, Role.DEF, 82f, 52f, 78f, 80f),
            p("Casemiro", 18, 83, Role.MID, 70f, 76f, 80f, 84f),
            p("K. Mainoo", 37, 82, Role.MID, 80f, 72f, 82f, 76f),
            p("B. Fernandes", 8, 87, Role.MID, 78f, 86f, 90f, 68f),
            p("A. Garnacho", 17, 82, Role.FWD, 90f, 80f, 74f, 46f),
            p("R. Hojlund", 9, 81, Role.FWD, 86f, 80f, 68f, 48f),
            p("M. Rashford", 10, 82, Role.FWD, 90f, 82f, 74f, 46f),
            p("A. Diallo", 16, 81, Role.FWD, 86f, 78f, 78f, 50f),
            p("H. Maguire", 5, 80, Role.DEF, 68f, 55f, 64f, 84f),
            p("M. Ugarte", 25, 80, Role.MID, 80f, 62f, 76f, 84f)
        ),
        mkTeam("tot", "Tottenham Hotspur", "TOT", "Premier League", "#132257", "#FFFFFF", "4-3-3",
            p("G. Vicario", 1, 82, Role.GK, 58f, 25f, 70f, 48f),
            p("P. Porro", 23, 82, Role.DEF, 82f, 66f, 80f, 76f),
            p("C. Romero", 17, 85, Role.DEF, 80f, 55f, 72f, 86f),
            p("M. van de Ven", 37, 84, Role.DEF, 92f, 45f, 68f, 82f),
            p("D. Udogie", 13, 82, Role.DEF, 86f, 52f, 76f, 78f),
            p("Y. Bissouma", 38, 80, Role.MID, 80f, 68f, 78f, 80f),
            p("R. Bentancur", 30, 82, Role.MID, 76f, 72f, 82f, 80f),
            p("J. Maddison", 10, 84, Role.MID, 78f, 82f, 88f, 62f),
            p("D. Kulusevski", 21, 84, Role.FWD, 82f, 82f, 82f, 58f),
            p("D. Solanke", 19, 82, Role.FWD, 82f, 82f, 74f, 54f),
            p("H. Son", 7, 87, Role.FWD, 88f, 88f, 82f, 50f),
            p("B. Johnson", 22, 81, Role.FWD, 90f, 78f, 74f, 46f),
            p("M. Dragusin", 6, 79, Role.DEF, 78f, 42f, 62f, 80f),
            p("P. Sarr", 29, 80, Role.MID, 84f, 68f, 76f, 76f)
        ),
        mkTeam("new", "Newcastle United", "NEW", "Premier League", "#241F20", "#FFFFFF", "4-3-3",
            p("N. Pope", 22, 82, Role.GK, 58f, 25f, 68f, 50f),
            p("K. Trippier", 2, 82, Role.DEF, 76f, 66f, 84f, 78f),
            p("F. Schar", 5, 81, Role.DEF, 76f, 52f, 72f, 80f),
            p("S. Botman", 4, 83, Role.DEF, 76f, 45f, 70f, 85f),
            p("L. Hall", 20, 80, Role.DEF, 84f, 52f, 76f, 76f),
            p("B. Guimaraes", 39, 85, Role.MID, 80f, 78f, 86f, 82f),
            p("S. Tonali", 8, 83, Role.MID, 78f, 76f, 82f, 80f),
            p("J. Willock", 28, 80, Role.MID, 86f, 74f, 76f, 70f),
            p("A. Gordon", 10, 84, Role.FWD, 92f, 80f, 78f, 50f),
            p("A. Isak", 14, 86, Role.FWD, 88f, 87f, 76f, 48f),
            p("J. Murphy", 23, 80, Role.FWD, 84f, 78f, 78f, 52f),
            p("H. Barnes", 15, 81, Role.FWD, 86f, 80f, 74f, 46f),
            p("D. Burn", 33, 79, Role.DEF, 68f, 48f, 62f, 82f),
            p("J. Linton", 7, 80, Role.MID, 82f, 72f, 74f, 78f)
        ),
        mkTeam("avl", "Aston Villa", "AVL", "Premier League", "#670E36", "#95BFE5", "4-2-3-1",
            p("E. Martinez", 23, 85, Role.GK, 58f, 26f, 72f, 54f),
            p("M. Cash", 2, 79, Role.DEF, 82f, 50f, 72f, 76f),
            p("E. Konsa", 4, 82, Role.DEF, 80f, 45f, 70f, 84f),
            p("P. Torres", 14, 82, Role.DEF, 76f, 50f, 78f, 80f),
            p("L. Digne", 12, 79, Role.DEF, 78f, 60f, 80f, 74f),
            p("B. Kamara", 44, 82, Role.MID, 76f, 64f, 80f, 84f),
            p("Y. Tielemans", 8, 83, Role.MID, 72f, 78f, 86f, 74f),
            p("L. Bailey", 31, 82, Role.MID, 90f, 80f, 76f, 46f),
            p("J. McGinn", 7, 81, Role.MID, 74f, 78f, 82f, 76f),
            p("M. Rogers", 27, 82, Role.MID, 84f, 78f, 80f, 58f),
            p("O. Watkins", 11, 85, Role.FWD, 88f, 84f, 76f, 50f),
            p("J. Duran", 9, 81, Role.FWD, 88f, 82f, 66f, 46f),
            p("T. Mings", 5, 79, Role.DEF, 74f, 46f, 64f, 82f),
            p("R. Barkley", 6, 78, Role.MID, 72f, 74f, 78f, 68f)
        ),
        mkTeam("bha", "Brighton", "BHA", "Premier League", "#0057B8", "#FFFFFF", "4-2-3-1",
            p("B. Verbruggen", 1, 80, Role.GK, 60f, 25f, 72f, 46f),
            p("J. Veltman", 34, 79, Role.DEF, 76f, 44f, 68f, 80f),
            p("L. Dunk", 5, 81, Role.DEF, 74f, 52f, 74f, 82f),
            p("J. Van Hecke", 29, 79, Role.DEF, 76f, 42f, 68f, 80f),
            p("P. Estupinan", 30, 81, Role.DEF, 86f, 52f, 78f, 76f),
            p("C. Baleba", 20, 80, Role.MID, 82f, 64f, 76f, 82f),
            p("M. Wieffer", 27, 79, Role.MID, 76f, 66f, 78f, 78f),
            p("Y. Minteh", 17, 80, Role.MID, 92f, 76f, 72f, 44f),
            p("G. Rutter", 24, 81, Role.MID, 82f, 78f, 78f, 52f),
            p("K. Mitoma", 22, 84, Role.MID, 90f, 82f, 80f, 46f),
            p("D. Welbeck", 18, 80, Role.FWD, 82f, 80f, 74f, 50f),
            p("J. Pedro", 9, 82, Role.FWD, 84f, 82f, 78f, 52f),
            p("A. Webster", 4, 77, Role.DEF, 72f, 40f, 66f, 78f),
            p("S. Adingra", 11, 79, Role.FWD, 88f, 76f, 72f, 44f)
        ),

        // LA LIGA
        mkTeam("rma", "Real Madrid", "RMA", "La Liga", "#FFFFFF", "#FEBE10", "4-3-3",
            p("T. Courtois", 1, 89, Role.GK, 58f, 28f, 74f, 54f),
            p("D. Carvajal", 2, 85, Role.DEF, 82f, 58f, 80f, 84f),
            p("E. Militao", 3, 85, Role.DEF, 84f, 46f, 68f, 86f),
            p("A. Rudiger", 22, 85, Role.DEF, 80f, 52f, 68f, 86f),
            p("F. Mendy", 23, 83, Role.DEF, 86f, 46f, 72f, 84f),
            p("A. Tchouameni", 14, 84, Role.MID, 78f, 68f, 82f, 86f),
            p("F. Valverde", 15, 88, Role.MID, 86f, 82f, 86f, 82f),
            p("J. Bellingham", 5, 90, Role.MID, 84f, 86f, 86f, 76f),
            p("Rodrygo", 11, 86, Role.FWD, 90f, 84f, 82f, 46f),
            p("K. Mbappe", 9, 92, Role.FWD, 95f, 92f, 82f, 46f),
            p("Vinicius Jr", 7, 91, Role.FWD, 95f, 88f, 80f, 44f),
            p("C. Guler", 24, 82, Role.MID, 80f, 82f, 84f, 56f),
            p("B. Camavinga", 6, 84, Role.MID, 84f, 68f, 82f, 84f),
            p("L. Modric", 10, 84, Role.MID, 72f, 78f, 90f, 68f)
        ),
        mkTeam("bar", "FC Barcelona", "BAR", "La Liga", "#A50044", "#004D98", "4-3-3",
            p("M. ter Stegen", 1, 86, Role.GK, 58f, 28f, 76f, 50f),
            p("J. Kounde", 23, 85, Role.DEF, 84f, 52f, 76f, 86f),
            p("P. Cubarsi", 2, 84, Role.DEF, 80f, 44f, 80f, 84f),
            p("I. Martinez", 5, 84, Role.DEF, 78f, 50f, 74f, 85f),
            p("A. Balde", 3, 83, Role.DEF, 92f, 50f, 76f, 76f),
            p("F. de Jong", 21, 86, Role.MID, 80f, 74f, 90f, 76f),
            p("P. Pedri", 8, 88, Role.MID, 82f, 80f, 90f, 70f),
            p("D. Olmo", 20, 85, Role.MID, 84f, 84f, 84f, 62f),
            p("L. Yamal", 10, 87, Role.FWD, 88f, 85f, 86f, 44f),
            p("R. Lewandowski", 9, 87, Role.FWD, 78f, 90f, 78f, 46f),
            p("Raphinha", 11, 87, Role.FWD, 88f, 86f, 84f, 50f),
            p("F. Torres", 7, 83, Role.FWD, 88f, 82f, 76f, 44f),
            p("G. Martin", 6, 80, Role.DEF, 80f, 50f, 74f, 78f),
            p("M. Casado", 17, 81, Role.MID, 80f, 64f, 80f, 80f)
        ),
        mkTeam("atm", "Atletico Madrid", "ATM", "La Liga", "#CB3524", "#FFFFFF", "4-4-2",
            p("J. Oblak", 13, 87, Role.GK, 58f, 28f, 72f, 54f),
            p("N. Molina", 16, 82, Role.DEF, 84f, 58f, 76f, 80f),
            p("J. Gimenez", 2, 84, Role.DEF, 76f, 50f, 68f, 88f),
            p("C. Lenglet", 15, 80, Role.DEF, 74f, 46f, 72f, 80f),
            p("R. Mandava", 23, 81, Role.DEF, 84f, 52f, 74f, 80f),
            p("M. Llorente", 14, 84, Role.MID, 88f, 78f, 80f, 80f),
            p("Koke", 6, 83, Role.MID, 72f, 74f, 86f, 78f),
            p("R. De Paul", 5, 83, Role.MID, 80f, 78f, 84f, 78f),
            p("G. Simeone", 22, 82, Role.MID, 88f, 80f, 76f, 58f),
            p("A. Griezmann", 7, 86, Role.FWD, 80f, 86f, 86f, 58f),
            p("J. Alvarez", 19, 85, Role.FWD, 86f, 85f, 80f, 58f),
            p("A. Sorloth", 9, 83, Role.FWD, 84f, 84f, 68f, 46f),
            p("S. Lino", 12, 81, Role.MID, 86f, 76f, 78f, 60f),
            p("W. Gallager", 4, 80, Role.MID, 80f, 72f, 78f, 78f)
        ),
        mkTeam("sev", "Sevilla", "SEV", "La Liga", "#D00027", "#FFFFFF", "4-2-3-1",
            p("O. Nyland", 13, 79, Role.GK, 58f, 25f, 68f, 46f),
            p("J. Carmona", 22, 79, Role.DEF, 82f, 48f, 70f, 78f),
            p("L. Bade", 28, 80, Role.DEF, 82f, 42f, 66f, 82f),
            p("K. Salas", 23, 78, Role.DEF, 78f, 44f, 68f, 78f),
            p("K. Pedrosa", 3, 79, Role.DEF, 84f, 48f, 74f, 76f),
            p("L. Agoume", 18, 79, Role.MID, 78f, 64f, 78f, 78f),
            p("S. Sow", 20, 79, Role.MID, 80f, 68f, 74f, 78f),
            p("D. Lukebakio", 11, 81, Role.MID, 88f, 80f, 74f, 46f),
            p("P. Ejuke", 21, 79, Role.MID, 90f, 74f, 72f, 42f),
            p("I. Romero", 7, 80, Role.MID, 84f, 78f, 74f, 48f),
            p("I. Isaac", 12, 79, Role.FWD, 82f, 78f, 68f, 46f),
            p("A. Eyongo", 14, 77, Role.FWD, 86f, 74f, 64f, 44f),
            p("N. Gudelj", 6, 78, Role.MID, 70f, 62f, 74f, 78f),
            p("J. Montiel", 15, 80, Role.DEF, 82f, 52f, 74f, 78f)
        ),
        mkTeam("val", "Valencia", "VAL", "La Liga", "#FFFFFF", "#F18E00", "4-4-2",
            p("G. Mamardashvili", 25, 83, Role.GK, 60f, 26f, 70f, 48f),
            p("T. Correia", 2, 79, Role.DEF, 84f, 48f, 70f, 78f),
            p("C. Mosquera", 3, 79, Role.DEF, 82f, 42f, 64f, 80f),
            p("D. Diakhaby", 4, 79, Role.DEF, 78f, 44f, 64f, 80f),
            p("J. Gaya", 14, 82, Role.DEF, 82f, 52f, 78f, 80f),
            p("J. Guerra", 21, 80, Role.MID, 80f, 68f, 76f, 78f),
            p("P. Pepelu", 18, 80, Role.MID, 76f, 72f, 80f, 76f),
            p("D. Lopez", 16, 82, Role.MID, 86f, 78f, 80f, 60f),
            p("L. Rioja", 22, 79, Role.MID, 86f, 74f, 74f, 46f),
            p("H. Duro", 9, 80, Role.FWD, 80f, 80f, 68f, 48f),
            p("R. Sadiq", 15, 79, Role.FWD, 86f, 78f, 66f, 44f),
            p("A. Almeida", 10, 79, Role.MID, 84f, 74f, 76f, 48f),
            p("C. Tarrega", 5, 78, Role.DEF, 76f, 40f, 68f, 78f),
            p("S. Canos", 7, 78, Role.MID, 86f, 72f, 74f, 50f)
        ),
        mkTeam("ath", "Athletic Bilbao", "ATH", "La Liga", "#EE2523", "#FFFFFF", "4-2-3-1",
            p("U. Simon", 1, 83, Role.GK, 60f, 26f, 72f, 50f),
            p("D. Vivian", 3, 81, Role.DEF, 80f, 44f, 70f, 82f),
            p("A. Padilla", 4, 80, Role.DEF, 78f, 44f, 68f, 80f),
            p("Y. Lekue", 18, 79, Role.DEF, 84f, 48f, 74f, 76f),
            p("A. Berenguer", 7, 81, Role.DEF, 82f, 72f, 78f, 72f),
            p("O. Sancet", 8, 84, Role.MID, 80f, 82f, 82f, 72f),
            p("M. Vesga", 6, 79, Role.MID, 74f, 68f, 78f, 78f),
            p("I. Williams", 10, 85, Role.MID, 94f, 80f, 80f, 48f),
            p("N. Williams", 11, 86, Role.MID, 94f, 84f, 82f, 50f),
            p("G. Guruzeta", 12, 81, Role.MID, 78f, 80f, 72f, 48f),
            p("S. Inaki", 9, 81, Role.FWD, 90f, 80f, 68f, 44f),
            p("A. Villalibre", 20, 78, Role.FWD, 74f, 78f, 64f, 46f),
            p("M. Jauregizar", 23, 79, Role.MID, 78f, 64f, 76f, 78f),
            p("Y. Berchiche", 17, 79, Role.DEF, 80f, 50f, 72f, 78f)
        ),
        mkTeam("rso", "Real Sociedad", "RSO", "La Liga", "#0067B1", "#FFFFFF", "4-3-3",
            p("A. Remiro", 1, 82, Role.GK, 58f, 25f, 72f, 48f),
            p("A. Aramburu", 27, 79, Role.DEF, 84f, 46f, 72f, 78f),
            p("R. Pacheco", 5, 79, Role.DEF, 76f, 44f, 68f, 80f),
            p("A. Zubeldia", 6, 80, Role.DEF, 76f, 44f, 72f, 82f),
            p("J. Munoz", 3, 79, Role.DEF, 82f, 48f, 74f, 78f),
            p("M. Zubimendi", 4, 84, Role.MID, 76f, 70f, 86f, 84f),
            p("B. Turrientes", 22, 79, Role.MID, 80f, 68f, 78f, 76f),
            p("B. Mendez", 23, 83, Role.MID, 80f, 80f, 86f, 72f),
            p("T. Kubo", 14, 84, Role.FWD, 86f, 82f, 84f, 48f),
            p("M. Oyarzabal", 10, 85, Role.FWD, 82f, 85f, 84f, 54f),
            p("S. Becker", 11, 80, Role.FWD, 90f, 76f, 74f, 44f),
            p("A. Barrenetxea", 7, 82, Role.FWD, 88f, 80f, 78f, 46f),
            p("I. Zubeldia", 15, 78, Role.DEF, 76f, 42f, 68f, 78f),
            p("L. Sucio", 8, 79, Role.MID, 76f, 70f, 80f, 74f)
        ),
        mkTeam("vil", "Villarreal", "VIL", "La Liga", "#FFE667", "#005187", "4-4-2",
            p("D. Conde", 1, 80, Role.GK, 58f, 25f, 70f, 46f),
            p("K. Femenia", 17, 79, Role.DEF, 82f, 50f, 76f, 76f),
            p("L. Costa", 2, 79, Role.DEF, 80f, 44f, 70f, 78f),
            p("R. Albiol", 3, 80, Role.DEF, 70f, 46f, 68f, 82f),
            p("S. Cardona", 23, 78, Role.DEF, 82f, 50f, 72f, 76f),
            p("A. Baena", 16, 84, Role.MID, 80f, 82f, 86f, 68f),
            p("P. Gueye", 18, 80, Role.MID, 84f, 64f, 76f, 80f),
            p("D. Parejo", 5, 83, Role.MID, 70f, 78f, 88f, 72f),
            p("A. Yeremy", 21, 82, Role.MID, 86f, 80f, 78f, 48f),
            p("A. Gerard", 9, 82, Role.FWD, 82f, 82f, 74f, 48f),
            p("A. Barry", 15, 80, Role.FWD, 86f, 78f, 68f, 44f),
            p("T. Buchanan", 19, 78, Role.FWD, 88f, 74f, 70f, 44f),
            p("J. Foyth", 8, 79, Role.DEF, 80f, 48f, 72f, 80f),
            p("R. Terrats", 20, 78, Role.MID, 78f, 68f, 78f, 72f)
        ),
        mkTeam("bet", "Real Betis", "BET", "La Liga", "#00954C", "#FFFFFF", "4-2-3-1",
            p("R. Silva", 1, 80, Role.GK, 58f, 25f, 68f, 46f),
            p("H. Bellerin", 2, 79, Role.DEF, 86f, 50f, 76f, 74f),
            p("D. Llorente", 3, 79, Role.DEF, 78f, 44f, 68f, 80f),
            p("N. Bartra", 5, 79, Role.DEF, 74f, 44f, 68f, 80f),
            p("R. Perraud", 15, 78, Role.DEF, 82f, 50f, 74f, 76f),
            p("M. Roca", 21, 80, Role.MID, 74f, 68f, 80f, 78f),
            p("J. Altimira", 6, 78, Role.MID, 78f, 64f, 76f, 76f),
            p("P. Fornals", 18, 82, Role.MID, 80f, 78f, 84f, 68f),
            p("I. Isco", 22, 84, Role.MID, 74f, 82f, 88f, 58f),
            p("A. Ezzalzouli", 10, 81, Role.MID, 90f, 78f, 74f, 46f),
            p("V. Roque", 9, 80, Role.FWD, 86f, 78f, 68f, 44f),
            p("C. Bakambu", 11, 79, Role.FWD, 84f, 78f, 68f, 44f),
            p("C. Bartra", 4, 77, Role.DEF, 74f, 40f, 66f, 78f),
            p("P. Lainez", 7, 78, Role.MID, 88f, 74f, 72f, 44f)
        ),

        // BUNDESLIGA
        mkTeam("bay", "Bayern Munich", "BAY", "Bundesliga", "#DC052D", "#0066B2", "4-2-3-1",
            p("M. Neuer", 1, 87, Role.GK, 60f, 30f, 78f, 50f),
            p("K. Laimer", 27, 82, Role.DEF, 86f, 60f, 78f, 82f),
            p("D. Upamecano", 2, 85, Role.DEF, 84f, 46f, 70f, 86f),
            p("Kim Min-jae", 3, 84, Role.DEF, 82f, 44f, 68f, 85f),
            p("A. Davies", 19, 85, Role.DEF, 94f, 58f, 80f, 80f),
            p("J. Kimmich", 6, 88, Role.MID, 78f, 82f, 90f, 82f),
            p("L. Goretzka", 8, 83, Role.MID, 80f, 80f, 80f, 78f),
            p("M. Olise", 17, 86, Role.MID, 88f, 84f, 84f, 46f),
            p("J. Musiala", 42, 87, Role.MID, 86f, 84f, 86f, 52f),
            p("L. Sane", 10, 85, Role.MID, 92f, 84f, 80f, 44f),
            p("H. Kane", 9, 90, Role.FWD, 82f, 92f, 86f, 52f),
            p("S. Gnabry", 7, 83, Role.FWD, 88f, 82f, 78f, 46f),
            p("L. Sané", 11, 83, Role.FWD, 90f, 80f, 76f, 44f),
            p("E. Dier", 15, 79, Role.DEF, 76f, 48f, 68f, 80f)
        ),
        mkTeam("bvb", "Borussia Dortmund", "BVB", "Bundesliga", "#FDE100", "#000000", "4-2-3-1",
            p("G. Kobel", 1, 85, Role.GK, 58f, 26f, 70f, 50f),
            p("J. Ryerson", 26, 79, Role.DEF, 82f, 48f, 72f, 78f),
            p("N. Schlotterbeck", 4, 84, Role.DEF, 82f, 50f, 76f, 84f),
            p("A. Anton", 2, 81, Role.DEF, 78f, 44f, 68f, 82f),
            p("R. Bensebaini", 5, 81, Role.DEF, 82f, 50f, 72f, 80f),
            p("E. Can", 23, 82, Role.MID, 78f, 74f, 78f, 82f),
            p("P. Gross", 13, 82, Role.MID, 74f, 78f, 86f, 76f),
            p("J. Brandt", 10, 83, Role.MID, 80f, 80f, 84f, 60f),
            p("J. Bynoe-Gittens", 43, 81, Role.MID, 92f, 78f, 74f, 44f),
            p("K. Adeyemi", 27, 82, Role.MID, 94f, 78f, 74f, 44f),
            p("S. Guirassy", 9, 85, Role.FWD, 84f, 86f, 74f, 50f),
            p("M. Beier", 14, 81, Role.FWD, 88f, 78f, 74f, 46f),
            p("N. Sule", 25, 80, Role.DEF, 78f, 46f, 68f, 82f),
            p("S. Ozcan", 6, 78, Role.MID, 76f, 64f, 76f, 78f)
        ),
        mkTeam("lev", "Bayer Leverkusen", "LEV", "Bundesliga", "#E32221", "#000000", "4-3-3",
            p("L. Hradecky", 1, 84, Role.GK, 58f, 26f, 72f, 50f),
            p("J. Frimpong", 30, 83, Role.DEF, 92f, 66f, 78f, 76f),
            p("J. Tah", 4, 84, Role.DEF, 82f, 48f, 70f, 85f),
            p("E. Tapsoba", 12, 83, Role.DEF, 80f, 46f, 72f, 84f),
            p("P. Hincapie", 3, 82, Role.DEF, 84f, 48f, 74f, 82f),
            p("G. Xhaka", 34, 85, Role.MID, 72f, 78f, 88f, 80f),
            p("E. Palacios", 25, 84, Role.MID, 76f, 76f, 84f, 82f),
            p("F. Wirtz", 10, 89, Role.MID, 84f, 86f, 90f, 62f),
            p("V. Boniface", 22, 82, Role.FWD, 86f, 82f, 74f, 46f),
            p("P. Schick", 14, 83, Role.FWD, 80f, 85f, 74f, 46f),
            p("A. Grimaldo", 20, 84, Role.DEF, 84f, 74f, 86f, 74f),
            p("N. Tella", 19, 81, Role.FWD, 90f, 78f, 74f, 44f),
            p("N. Andrich", 8, 80, Role.MID, 76f, 68f, 76f, 80f),
            p("A. Adli", 21, 80, Role.MID, 86f, 76f, 76f, 46f)
        ),
        mkTeam("rbl", "RB Leipzig", "RBL", "Bundesliga", "#DD0741", "#FFFFFF", "4-2-3-1",
            p("P. Gulacsi", 1, 83, Role.GK, 58f, 26f, 72f, 48f),
            p("L. Klostermann", 16, 80, Role.DEF, 86f, 48f, 72f, 78f),
            p("W. Orban", 4, 83, Role.DEF, 78f, 48f, 68f, 84f),
            p("C. Lukeba", 23, 82, Role.DEF, 82f, 44f, 70f, 82f),
            p("D. Raum", 22, 82, Role.DEF, 84f, 56f, 82f, 78f),
            p("X. Simons", 10, 84, Role.MID, 86f, 80f, 84f, 58f),
            p("A. Haidara", 8, 80, Role.MID, 80f, 70f, 78f, 78f),
            p("C. Baumgartner", 14, 82, Role.MID, 84f, 80f, 80f, 60f),
            p("B. Openda", 17, 83, Role.FWD, 92f, 82f, 72f, 46f),
            p("L. Sesko", 30, 82, Role.FWD, 86f, 82f, 68f, 46f),
            p("S. Nusa", 7, 81, Role.MID, 92f, 76f, 74f, 44f),
            p("A. Poulsen", 9, 78, Role.FWD, 78f, 76f, 68f, 48f),
            p("N. Seiwald", 6, 79, Role.MID, 78f, 62f, 76f, 80f),
            p("B. Henrichs", 39, 79, Role.DEF, 84f, 50f, 74f, 76f)
        ),
        mkTeam("sge", "Eintracht Frankfurt", "SGE", "Bundesliga", "#E1000F", "#000000", "4-4-2",
            p("K. Trapp", 1, 83, Role.GK, 58f, 26f, 72f, 50f),
            p("R. Kristensen", 4, 80, Role.DEF, 82f, 46f, 70f, 80f),
            p("R. Koch", 25, 81, Role.DEF, 78f, 44f, 68f, 82f),
            p("W. Pacho", 3, 80, Role.DEF, 82f, 42f, 68f, 80f),
            p("N. Brown", 37, 79, Role.DEF, 86f, 48f, 74f, 76f),
            p("E. Skhiri", 15, 81, Role.MID, 78f, 68f, 80f, 80f),
            p("H. Larsson", 16, 80, Role.MID, 80f, 72f, 78f, 76f),
            p("M. Goetze", 27, 80, Role.MID, 76f, 76f, 84f, 62f),
            p("O. Marmoush", 7, 85, Role.FWD, 88f, 84f, 82f, 54f),
            p("H. Ekitike", 11, 82, Role.FWD, 86f, 80f, 74f, 46f),
            p("M. Bahoya", 19, 78, Role.MID, 90f, 74f, 70f, 42f),
            p("I. Matanovic", 9, 78, Role.FWD, 80f, 76f, 64f, 44f),
            p("T. Chandler", 22, 76, Role.DEF, 78f, 46f, 68f, 76f),
            p("A. Theate", 13, 80, Role.DEF, 80f, 44f, 68f, 80f)
        ),
        mkTeam("vfb", "VfB Stuttgart", "VFB", "Bundesliga", "#E32219", "#FFFFFF", "4-3-3",
            p("A. Nubel", 33, 82, Role.GK, 58f, 25f, 72f, 48f),
            p("J. Vagnoman", 4, 80, Role.DEF, 86f, 50f, 74f, 76f),
            p("A. Chase", 23, 78, Role.DEF, 80f, 42f, 66f, 78f),
            p("D. Undav", 26, 83, Role.FWD, 80f, 84f, 78f, 48f),
            p("M. Mittelstadt", 18, 80, Role.DEF, 84f, 54f, 78f, 76f),
            p("A. Karazor", 16, 80, Role.MID, 76f, 64f, 78f, 80f),
            p("A. Stiller", 6, 82, Role.MID, 74f, 70f, 86f, 76f),
            p("C. Fuhrich", 27, 82, Role.MID, 88f, 80f, 80f, 50f),
            p("E. Millot", 8, 82, Role.MID, 84f, 78f, 82f, 58f),
            p("S. Guirassy", 9, 83, Role.FWD, 82f, 84f, 70f, 46f),
            p("J. Leweling", 21, 81, Role.MID, 88f, 78f, 76f, 48f),
            p("F. Rieder", 32, 79, Role.MID, 80f, 72f, 80f, 66f),
            p("L. Stergiou", 15, 78, Role.DEF, 82f, 44f, 68f, 78f),
            p("Y. Keitel", 5, 78, Role.MID, 76f, 62f, 76f, 78f)
        ),
        mkTeam("wob", "VfL Wolfsburg", "WOB", "Bundesliga", "#65B32E", "#FFFFFF", "4-2-3-1",
            p("K. Casteels", 1, 82, Role.GK, 58f, 25f, 70f, 48f),
            p("K. Fischer", 2, 78, Role.DEF, 80f, 46f, 70f, 76f),
            p("M. Jenz", 5, 79, Role.DEF, 78f, 44f, 66f, 80f),
            p("C. Zesiger", 4, 79, Role.DEF, 80f, 42f, 66f, 80f),
            p("R. Rogerio", 13, 79, Role.DEF, 84f, 50f, 74f, 76f),
            p("M. Arnold", 27, 82, Role.MID, 76f, 78f, 84f, 76f),
            p("A. Svanberg", 32, 80, Role.MID, 78f, 74f, 80f, 74f),
            p("P. Wimmer", 39, 81, Role.MID, 86f, 78f, 78f, 50f),
            p("K. Cerny", 7, 80, Role.MID, 86f, 78f, 74f, 46f),
            p("L. Majer", 10, 82, Role.MID, 80f, 80f, 84f, 58f),
            p("J. Wind", 23, 81, Role.FWD, 82f, 82f, 70f, 46f),
            p("M. Amoura", 9, 80, Role.FWD, 88f, 78f, 68f, 44f),
            p("S. Bornauw", 3, 78, Role.DEF, 78f, 40f, 64f, 78f),
            p("T. Tomas", 6, 78, Role.MID, 82f, 68f, 74f, 76f)
        ),
        mkTeam("bmg", "Borussia Monchengladbach", "BMG", "Bundesliga", "#000000", "#FFFFFF", "4-4-2",
            p("J. Omlin", 1, 80, Role.GK, 58f, 25f, 68f, 46f),
            p("J. Scally", 29, 78, Role.DEF, 84f, 46f, 72f, 76f),
            p("K. Itakura", 3, 80, Role.DEF, 80f, 44f, 72f, 80f),
            p("N. Elvedi", 30, 81, Role.DEF, 80f, 44f, 70f, 82f),
            p("L. Netz", 20, 78, Role.DEF, 84f, 48f, 74f, 76f),
            p("J. Weigl", 8, 80, Role.MID, 74f, 64f, 82f, 78f),
            p("R. Reitz", 27, 80, Role.MID, 80f, 70f, 80f, 76f),
            p("F. Honorat", 9, 81, Role.MID, 88f, 78f, 80f, 50f),
            p("A. Plea", 14, 82, Role.FWD, 82f, 82f, 78f, 48f),
            p("T. Kleindienst", 11, 80, Role.FWD, 80f, 80f, 68f, 46f),
            p("K. Stoger", 7, 80, Role.MID, 84f, 78f, 76f, 48f),
            p("P. Ngoumou", 19, 79, Role.FWD, 90f, 74f, 70f, 42f),
            p("M. Friedrich", 5, 78, Role.DEF, 76f, 42f, 64f, 78f),
            p("C. Kramer", 6, 78, Role.MID, 74f, 62f, 74f, 78f)
        ),
        mkTeam("scf", "SC Freiburg", "SCF", "Bundesliga", "#5B5B5B", "#FFFFFF", "4-4-2",
            p("N. Atubolu", 1, 79, Role.GK, 58f, 25f, 68f, 46f),
            p("L. Kubler", 17, 79, Role.DEF, 82f, 48f, 74f, 78f),
            p("M. Ginter", 28, 81, Role.DEF, 76f, 46f, 72f, 82f),
            p("P. Lienhart", 3, 80, Role.DEF, 78f, 44f, 68f, 80f),
            p("C. Gunter", 30, 79, Role.DEF, 82f, 50f, 74f, 76f),
            p("M. Eggestein", 8, 80, Role.MID, 78f, 70f, 80f, 78f),
            p("R. Doan", 21, 82, Role.MID, 86f, 78f, 80f, 54f),
            p("V. Grifo", 32, 83, Role.MID, 78f, 82f, 86f, 58f),
            p("J. Adamu", 7, 78, Role.FWD, 86f, 76f, 66f, 44f),
            p("L. Holer", 9, 80, Role.FWD, 82f, 80f, 72f, 48f),
            p("M. Gregoritsch", 38, 79, Role.FWD, 76f, 78f, 72f, 46f),
            p("N. Sildillia", 25, 78, Role.DEF, 82f, 46f, 70f, 78f),
            p("M. Rohl", 34, 78, Role.MID, 80f, 68f, 76f, 76f),
            p("K. Adamu", 11, 76, Role.FWD, 84f, 72f, 64f, 42f)
        )
    )

    val transferPool: List<TransferTarget> = listOf(
        TransferTarget(p("K. Mbappe", 9, 92, Role.FWD, 95f, 92f, 82f, 46f, sk3), 2500),
        TransferTarget(p("E. Haaland", 9, 91, Role.FWD, 88f, 94f, 72f, 55f, sk1), 2400),
        TransferTarget(p("Vinicius Jr", 7, 91, Role.FWD, 95f, 88f, 80f, 44f, sk3), 2200),
        TransferTarget(p("J. Bellingham", 5, 90, Role.MID, 84f, 86f, 86f, 76f, sk2), 2000),
        TransferTarget(p("M. Salah", 11, 90, Role.FWD, 89f, 90f, 84f, 54f, sk2), 1900),
        TransferTarget(p("H. Kane", 9, 90, Role.FWD, 82f, 92f, 86f, 52f, sk1), 1900),
        TransferTarget(p("Rodri", 16, 90, Role.MID, 76f, 80f, 88f, 88f, sk2), 1850),
        TransferTarget(p("F. Wirtz", 10, 89, Role.MID, 84f, 86f, 90f, 62f, sk1), 1800),
        TransferTarget(p("K. De Bruyne", 17, 89, Role.MID, 78f, 88f, 94f, 68f, sk1), 1750),
        TransferTarget(p("T. Courtois", 1, 89, Role.GK, 58f, 28f, 74f, 54f, sk1), 1500),
        TransferTarget(p("Lamine Yamal", 10, 88, Role.FWD, 88f, 85f, 86f, 44f, sk2), 2000),
        TransferTarget(p("P. Foden", 47, 87, Role.FWD, 86f, 86f, 84f, 58f, sk1), 1650)
    )

    fun teamsInLeague(league: String): List<TeamInfo> = teams.filter { it.league == league }

    fun teamById(id: String): TeamInfo = teams.firstOrNull { it.id == id } ?: teams.first()

    fun formationHomePositions(formName: String, isHome: Boolean): List<Pair<Float, Float>> {
        val slots = formationSlots[formName] ?: formationSlots["4-3-3"]!!
        return slots.map { (_, pos) ->
            if (isHome) Pair(pos.first, pos.second)
            else Pair(1f - pos.first, 1f - pos.second)
        }
    }

    fun buildStartingXI(squad: List<PlayerInfo>, formation: String): List<Pair<PlayerInfo, Role>> {
        val result = ArrayList<Pair<PlayerInfo, Role>>()
        val used = HashSet<PlayerInfo>()
        val slots = formationSlots[formation] ?: formationSlots["4-3-3"]!!
        for ((role, _) in slots) {
            val pick = squad
                .filter { it !in used && it.role == role }
                .maxByOrNull { it.rating }
                ?: squad.filter { it !in used && (role != Role.GK || it.role == Role.GK) }
                    .maxByOrNull { it.rating }
                ?: squad.firstOrNull { it !in used }
            if (pick != null) {
                used.add(pick)
                result.add(Pair(pick, role))
            }
        }
        return result
    }
}

class SaveState {
    var coins: Int = 6000
    var gems: Int = 50
    var selectedTeamId: String = "ars"
    var formation: String = "4-3-3"
    var stadiumIndex: Int = 0
    var ballIndex: Int = 0
    var cameraMode: CameraMode = CameraMode.TOP_DOWN
    var halfLengthSeconds: Float = 45f
    var wins: Int = 0
    var draws: Int = 0
    var losses: Int = 0
    var goalsFor: Int = 0
    var goalsAgainst: Int = 0
    var bonusClaimed: Boolean = false
    var customPlayers: MutableList<PlayerInfo> = mutableListOf()

    fun currentTeam(): TeamInfo = GameDatabase.teamById(selectedTeamId)

    fun currentSquad(): MutableList<PlayerInfo> {
        val base = GameDatabase.teamById(selectedTeamId).players.toMutableList()
        val extra = customPlayers.filter { it.name !in base.map { b -> b.name } }
        base.addAll(extra)
        return base
    }

    fun addPlayer(pl: PlayerInfo) {
        if (customPlayers.none { it.name == pl.name }) {
            customPlayers.add(pl)
            // Replace weakest player in squad if > 14
            while (currentSquad().size > 14) {
                val weakest = currentSquad().minByOrNull { it.rating } ?: break
                if (weakest in customPlayers) customPlayers.remove(weakest)
                else {
                    // can't remove base easily; ignore limit
                    break
                }
            }
        }
    }

    fun load() {
        try {
            val f = Gdx.files.local("udl_save.txt")
            if (!f.exists()) return
            val lines = f.readString().split("\n")
            for (line in lines) {
                val kv = line.split("=")
                if (kv.size < 2) continue
                when (kv[0]) {
                    "coins" -> coins = kv[1].toIntOrNull() ?: coins
                    "gems" -> gems = kv[1].toIntOrNull() ?: gems
                    "team" -> selectedTeamId = kv[1]
                    "formation" -> formation = kv[1]
                    "stadium" -> stadiumIndex = kv[1].toIntOrNull() ?: 0
                    "ball" -> ballIndex = kv[1].toIntOrNull() ?: 0
                    "camera" -> cameraMode = CameraMode.entries.getOrElse(kv[1].toIntOrNull() ?: 0) { CameraMode.TOP_DOWN }
                    "half" -> halfLengthSeconds = kv[1].toFloatOrNull() ?: 45f
                    "wins" -> wins = kv[1].toIntOrNull() ?: 0
                    "draws" -> draws = kv[1].toIntOrNull() ?: 0
                    "losses" -> losses = kv[1].toIntOrNull() ?: 0
                    "gf" -> goalsFor = kv[1].toIntOrNull() ?: 0
                    "ga" -> goalsAgainst = kv[1].toIntOrNull() ?: 0
                    "bonus" -> bonusClaimed = kv[1] == "1"
                }
            }
            // Rehydrate custom players if saved as names
            val customLine = lines.firstOrNull { it.startsWith("custom=") }?.substringAfter("custom=")
            if (!customLine.isNullOrBlank()) {
                customPlayers.clear()
                for (nm in customLine.split("|")) {
                    if (nm.isBlank()) continue
                    val found = GameDatabase.transferPool.firstOrNull { it.info.name == nm }?.info
                        ?: GameDatabase.teams.flatMap { it.players }.firstOrNull { it.name == nm }
                    if (found != null) customPlayers.add(found)
                }
            }
        } catch (_: Throwable) {}
    }

    fun save() {
        try {
            val sb = StringBuilder()
            sb.appendLine("coins=$coins")
            sb.appendLine("gems=$gems")
            sb.appendLine("team=$selectedTeamId")
            sb.appendLine("formation=$formation")
            sb.appendLine("stadium=$stadiumIndex")
            sb.appendLine("ball=$ballIndex")
            sb.appendLine("camera=${cameraMode.ordinal}")
            sb.appendLine("half=$halfLengthSeconds")
            sb.appendLine("wins=$wins")
            sb.appendLine("draws=$draws")
            sb.appendLine("losses=$losses")
            sb.appendLine("gf=$goalsFor")
            sb.appendLine("ga=$goalsAgainst")
            sb.appendLine("bonus=${if (bonusClaimed) 1 else 0}")
            sb.appendLine("custom=${customPlayers.joinToString("|") { it.name }}")
            Gdx.files.local("udl_save.txt").writeString(sb.toString(), false)
        } catch (_: Throwable) {}
    }
}

fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x1 - x2
    val dy = y1 - y2
    return sqrt(dx * dx + dy * dy)
}

fun clamp(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v
