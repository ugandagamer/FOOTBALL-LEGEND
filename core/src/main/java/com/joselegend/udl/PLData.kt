package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue

object PLData {

    // Real PL kit colors (fallback hashed if a team is missing)
    private val TEAM_COLORS: Map<String, Pair<Color, Color>> = mapOf(
        "Arsenal" to (Color(0.94f, 0.13f, 0.14f, 1f) to Color.WHITE),
        "Chelsea" to (Color(0.03f, 0.20f, 0.55f, 1f) to Color.WHITE),
        "Liverpool" to (Color(0.78f, 0.05f, 0.05f, 1f) to Color.WHITE),
        "Manchester United" to (Color(0.85f, 0.05f, 0.05f, 1f) to Color.WHITE),
        "Manchester City" to (Color(0.40f, 0.75f, 0.90f, 1f) to Color(0.05f, 0.05f, 0.20f, 1f)),
        "Tottenham Hotspur" to (Color.WHITE to Color(0.05f, 0.05f, 0.20f, 1f)),
        "Leeds United" to (Color.WHITE to Color(0.10f, 0.25f, 0.55f, 1f)),
        "Newcastle United" to (Color(0.05f, 0.05f, 0.05f, 1f) to Color.WHITE),
        "Brighton & Hove Albion" to (Color(0.05f, 0.35f, 0.60f, 1f) to Color.WHITE),
        "AFC Bournemouth" to (Color(0.78f, 0.05f, 0.05f, 1f) to Color.BLACK),
        "Aston Villa" to (Color(0.60f, 0.08f, 0.15f, 1f) to Color(0.40f, 0.60f, 0.85f, 1f)),
        "West Ham United" to (Color(0.50f, 0.08f, 0.10f, 1f) to Color(0.55f, 0.75f, 0.95f, 1f)),
        "Crystal Palace" to (Color(0.15f, 0.40f, 0.65f, 1f) to Color(0.85f, 0.05f, 0.10f, 1f)),
        "Everton" to (Color(0.10f, 0.20f, 0.50f, 1f) to Color.WHITE),
        "Fulham" to (Color.WHITE to Color.BLACK),
        "Nottingham Forest" to (Color(0.80f, 0.05f, 0.10f, 1f) to Color.WHITE),
        "Wolverhampton Wanderers" to (Color(0.95f, 0.75f, 0.05f, 1f) to Color.BLACK),
        "Sunderland" to (Color(0.90f, 0.10f, 0.15f, 1f) to Color.WHITE),
        "Brentford" to (Color(0.90f, 0.10f, 0.10f, 1f) to Color.WHITE),
        "Burnley" to (Color(0.50f, 0.05f, 0.10f, 1f) to Color(0.50f, 0.75f, 0.95f, 1f))
    )

    // Short codes matching RAW_TEAMS in Data.kt — so applyRealPLData() finds the right slot
    private val TEAM_SHORTS: Map<String, String> = mapOf(
        "Arsenal" to "ARS",
        "Chelsea" to "CHE",
        "Liverpool" to "LIV",
        "Manchester United" to "MUN",
        "Manchester City" to "MCI",
        "Tottenham Hotspur" to "TOT",
        "Leeds United" to "LEE",
        "Newcastle United" to "NEW",
        "Brighton & Hove Albion" to "BHA",
        "AFC Bournemouth" to "BOU",
        "Aston Villa" to "AVL",
        "West Ham United" to "WHU",
        "Crystal Palace" to "CRY",
        "Everton" to "EVE",
        "Fulham" to "FUL",
        "Nottingham Forest" to "NFO",
        "Wolverhampton Wanderers" to "WOL",
        "Sunderland" to "SUN",
        "Brentford" to "BRE",
        "Burnley" to "BUR"
    )

    // Position overrides — only players whose real position differs from the
    // default category bucket (Defender→CB, Midfielder→CM, Forward→ST).
    private val POSITION_OVERRIDES: Map<String, String> = buildMap {
        // ----- Wingers -----
        put("Bukayo Saka", "RW")
        put("Noni Madueke", "RW")
        put("Christos Tzolis", "LW")
        put("Pedro Neto", "LW")
        put("Estêvão", "RW")
        put("Jamie Gittens", "LW")
        put("Geovany Quenda", "RW")
        put("Cody Gakpo", "LW")
        put("Federico Chiesa", "RW")
        put("Bradley Barcola", "LW")
        put("Marcus Rashford", "LW")
        put("Bryan Mbeumo", "RW")
        put("Amad Diallo", "RW")
        put("Mohammed Kudus", "RW")
        put("Sávio", "RW")
        put("Wilson Odobert", "LW")
        put("Mykhailo Mudryk", "LW")
        put("Daniel James", "RW")
        put("Harry Wilson", "RW")
        put("Noah Okafor", "LW")
        put("Wilfried Gnonto", "RW")
        put("Harvey Barnes", "LW")
        put("Jacob Murphy", "RW")
        put("Anthony Elanga", "RW")
        put("Kaoru Mitoma", "LW")
        put("Yankuba Minteh", "RW")
        put("Femi Azeez", "RW")
        put("Ibrahim Osman", "LW")
        put("David Brooks", "RW")
        put("Justin Kluivert", "LW")
        put("Amine Adli", "LW")
        put("Ben Gannon-Doak", "RW")
        put("Rayan", "RW")
        put("Phil Foden", "LW")
        put("Víctor Muñoz", "LW")
        put("Rio Ngumoha", "LW")
        put("Shea Lacey", "LW")
        put("Bazoumana Touré", "RW")
        put("Matias Fernandez-Pardo", "LW")

        // ----- Fullbacks -----
        put("Ben White", "RB")
        put("Jurriën Timber", "RB")
        put("Riccardo Calafiori", "LB")
        put("Myles Lewis-Skelly", "LB")
        put("Reece James", "RB")
        put("Malo Gusto", "RB")
        put("Marc Cucurella", "LB")
        put("Milos Kerkez", "LB")
        put("Jeremie Frimpong", "RB")
        put("Conor Bradley", "RB")
        put("Kostas Tsimikas", "LB")
        put("Diogo Dalot", "RB")
        put("Noussair Mazraoui", "RB")
        put("Patrick Dorgu", "LB")
        put("Luke Shaw", "LB")
        put("Pedro Porro", "RB")
        put("Destiny Udogie", "LB")
        put("Andy Robertson", "LB")
        put("Ben Davies", "LB")
        put("Jayden Bogle", "RB")
        put("Gabriel Gudmundsson", "LB")
        put("Tino Livramento", "RB")
        put("Lewis Hall", "LB")
        put("Ferdi Kadıoğlu", "RB")
        put("Maxim De Cuyper", "LB")
        put("Adrien Truffert", "LB")
        put("Julián Araujo", "RB")
        put("Joško Gvardiol", "LB")
        put("Rayan Aït-Nouri", "LB")
        put("Rico Lewis", "RB")
        put("Matheus Nunes", "RB")
        put("Valentín Barco", "LB")
        put("Juanlu Sánchez", "RB")
        put("Julio Soler", "LB")
        put("Max Aarons", "RB")
        put("Adam Smith", "RB")

        // ----- CDMs and CAMs -----
        put("Declan Rice", "CDM")
        put("Martín Zubimendi", "CDM")
        put("Martin Ødegaard", "CAM")
        put("Eberechi Eze", "CAM")
        put("Moisés Caicedo", "CDM")
        put("Roméo Lavia", "CDM")
        put("Cole Palmer", "CAM")
        put("Morgan Rogers", "CAM")
        put("Florian Wirtz", "CAM")
        put("Ryan Gravenberch", "CDM")
        put("Bruno Fernandes", "CAM")
        put("Manuel Ugarte", "CDM")
        put("Carlos Baleba", "CDM")
        put("Mason Mount", "CAM")
        put("Xavi Simons", "CAM")
        put("James Maddison", "CAM")
        put("Sandro Tonali", "CDM")
        put("Rodrigo Bentancur", "CDM")
        put("Ethan Ampadu", "CDM")
        put("Anton Stach", "CDM")
        put("Mats Wieffer", "CDM")
        put("Lewis Cook", "CDM")
        put("Tyler Adams", "CDM")
        put("Rayan Cherki", "CAM")
        put("Mateo Kovačić", "CM")
        put("Brenden Aaronson", "CAM")
        put("Matt O'Riley", "CAM")
        put("Pascal Groß", "CM")
        put("Ryan Christie", "CM")
        put("Marcus Tavernier", "CM")
        put("Alex Scott", "CM")
        put("Jordan Henderson", "CM")
        put("Wataru Endo", "CDM")

        // ----- Notable strikers -----
        put("Viktor Gyökeres", "ST")
        put("Kai Havertz", "ST")
        put("João Pedro", "ST")
        put("Danny Welbeck", "ST")
        put("Emmanuel Emegha", "ST")
        put("Alexander Isak", "ST")
        put("Hugo Ekitiké", "ST")
        put("Matheus Cunha", "ST")
        put("Benjamin Šeško", "ST")
        put("Joshua Zirkzee", "ST")
        put("Richarlison", "ST")
        put("Dominic Solanke", "ST")
        put("Omar Marmoush", "ST")
        put("Dominic Calvert-Lewin", "ST")
        put("Yoane Wissa", "ST")
        put("William Osula", "ST")
        put("Georginio Rutter", "ST")
        put("Evan Ferguson", "ST")
        put("Stefanos Tzimas", "ST")
        put("Evanilson", "ST")
        put("Lukas Nmecha", "ST")
        put("Mathys Tel", "ST")
        put("Vakhtang Salia", "ST")
        put("Afner Cá", "ST")
        put("Michael Mills", "ST")
    }

    private data class Ratings(
        val overall: Int, val attack: Int, val midfield: Int, val defense: Int
    )

    private fun mapPosition(playerName: String, rawPos: String): String {
        POSITION_OVERRIDES[playerName]?.let { return it }
        return when (rawPos.lowercase()) {
            "goalkeeper" -> "GK"
            "defender" -> "CB"
            "midfielder" -> "CM"
            "forward" -> "ST"
            else -> "CM"
        }
    }

    private fun shortCode(name: String): String =
        TEAM_SHORTS[name] ?: name.take(3).uppercase()

    private fun colors(name: String): Pair<Color, Color> {
        TEAM_COLORS[name]?.let { return it }
        val h = name.hashCode()
        val r = (((h shr 16) and 0xFF) / 255f) * 0.5f + 0.3f
        val g = (((h shr 8) and 0xFF) / 255f) * 0.5f + 0.3f
        val b = ((h and 0xFF) / 255f) * 0.5f + 0.3f
        return Color(r, g, b, 1f) to Color.WHITE
    }

    private fun avgOrFallback(list: List<Player>, take: Int, fallback: Int): Int {
        if (list.isEmpty()) return fallback
        return list.sortedByDescending { it.rating }
            .take(take).map { it.rating }.average().toInt().coerceIn(60, 95)
    }

    private fun computeRatings(players: List<Player>): Ratings {
        if (players.isEmpty()) return Ratings(75, 75, 75, 75)
        val overall = players.sortedByDescending { it.rating }
            .take(11).map { it.rating }.average().toInt().coerceIn(60, 95)
        val atk = avgOrFallback(
            players.filter { it.position in setOf("ST", "CF", "LW", "RW") }, 3, overall)
        val mid = avgOrFallback(
            players.filter { it.position in setOf("CM", "CDM", "CAM", "LM", "RM") }, 3, overall)
        val def = avgOrFallback(
            players.filter { it.position in setOf("CB", "RB", "LB", "LWB", "RWB") }, 4, overall)
        return Ratings(overall, atk, mid, def)
    }

    /**
     * Searches all asset paths where the JSON might have been uploaded.
     * Handles both "PREMIER_LEAGUE.json" and "PREMIER LEAGUE.json" (with space),
     * and looks in assets root, dataset/ (where your CSV files live), and data/.
     */
    private fun loadRoot(): JsonValue? {
        val paths = listOf(
            "PREMIER_LEAGUE.json",
            "PREMIER LEAGUE.json",
            "dataset/PREMIER_LEAGUE.json",
            "dataset/PREMIER LEAGUE.json",
            "data/PREMIER_LEAGUE.json",
            "data/PREMIER LEAGUE.json"
        )
        for (p in paths) {
            val f = try { Gdx.files.internal(p) } catch (e: Exception) { continue }
            val exists = try { f.exists() } catch (e: Exception) { false }
            if (exists) {
                try {
                    Gdx.app?.log("PLData", "Found JSON at $p")
                    return JsonReader().parse(f)
                } catch (e: Exception) {
                    Gdx.app?.log("PLData", "Parse error in $p: ${e.message}")
                }
            }
        }
        Gdx.app?.log("PLData", "No PL JSON found in assets")
        return null
    }

    fun load(): List<Team> {
        val root = loadRoot() ?: return emptyList()
        val teamsArr = root.get("teams") ?: return emptyList()
        val result = mutableListOf<Team>()

        for (t in teamsArr) {
            val name = t.getString("team", "")
            if (name.isEmpty()) continue

            val players = mutableListOf<Player>()
            val usedNumbers = mutableSetOf<Int>()
            var autoNum = 90

            val pArr = t.get("players")
            if (pArr != null) {
                for (p in pArr) {
                    val pname = p.getString("name", "")
                    if (pname.isEmpty()) continue

                    val shirtVal = p.get("shirt_number")
                    val shirtNum: Int = if (shirtVal == null || shirtVal.isNull) {
                        while (usedNumbers.contains(autoNum)) autoNum++
                        autoNum++
                    } else {
                        shirtVal.asInt()
                    }
                    usedNumbers.add(shirtNum)

                    val pos = mapPosition(pname, p.getString("position", "Midfielder"))
                    val rating = p.getInt("random_rating", 75)

                    players.add(Player(pname, pos, rating, shirtNum))
                }
            }

            val (pri, sec) = colors(name)
            val r = computeRatings(players)

            result.add(
                Team(
                    league = "Premier League",
                    country = "England",
                    name = name,
                    short = shortCode(name),
                    primary = pri,
                    secondary = sec,
                    overall = r.overall,
                    attack = r.attack,
                    midfield = r.midfield,
                    defense = r.defense,
                    players = players
                )
            )
        }

        Gdx.app?.log("PLData",
            "Loaded ${result.size} teams, ${result.sumOf { it.players.size }} players")
        return result
    }

    /** Diagnostic string — shown in MenuScreen CSV bar and logs */
    fun diagnostic(): String = try {
        val teams = load()
        if (teams.isEmpty()) "PL: not loaded (using synthetic)"
        else "PL: OK — ${teams.size} teams, ${teams.sumOf { it.players.size }} players"
    } catch (e: Exception) {
        "PL: ERR ${e.message}"
    }
}
