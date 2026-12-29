package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue

object PLData {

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

    private val POSITION_OVERRIDES: Map<String, String> = buildMap {
        put("Bukayo Saka", "RW"); put("Noni Madueke", "RW"); put("Christos Tzolis", "LW")
        put("Pedro Neto", "LW"); put("Estêvão", "RW"); put("Jamie Gittens", "LW")
        put("Geovany Quenda", "RW"); put("Cody Gakpo", "LW"); put("Federico Chiesa", "RW")
        put("Bradley Barcola", "LW"); put("Marcus Rashford", "LW"); put("Bryan Mbeumo", "RW")
        put("Amad Diallo", "RW"); put("Mohammed Kudus", "RW"); put("Sávio", "RW")
        put("Wilson Odobert", "LW"); put("Mykhailo Mudryk", "LW"); put("Daniel James", "RW")
        put("Harry Wilson", "RW"); put("Noah Okafor", "LW"); put("Wilfried Gnonto", "RW")
        put("Harvey Barnes", "LW"); put("Jacob Murphy", "RW"); put("Anthony Elanga", "RW")
        put("Kaoru Mitoma", "LW"); put("Yankuba Minteh", "RW"); put("Femi Azeez", "RW")
        put("Ibrahim Osman", "LW"); put("David Brooks", "RW"); put("Justin Kluivert", "LW")
        put("Amine Adli", "LW"); put("Ben Gannon-Doak", "RW"); put("Rayan", "RW")
        put("Phil Foden", "LW"); put("Víctor Muñoz", "LW"); put("Rio Ngumoha", "LW")
        put("Shea Lacey", "LW"); put("Bazoumana Touré", "RW"); put("Matias Fernandez-Pardo", "LW")

        put("Ben White", "RB"); put("Jurriën Timber", "RB"); put("Riccardo Calafiori", "LB")
        put("Myles Lewis-Skelly", "LB"); put("Reece James", "RB"); put("Malo Gusto", "RB")
        put("Marc Cucurella", "LB"); put("Milos Kerkez", "LB"); put("Jeremie Frimpong", "RB")
        put("Conor Bradley", "RB"); put("Kostas Tsimikas", "LB"); put("Diogo Dalot", "RB")
        put("Noussair Mazraoui", "RB"); put("Patrick Dorgu", "LB"); put("Luke Shaw", "LB")
        put("Pedro Porro", "RB"); put("Destiny Udogie", "LB"); put("Andy Robertson", "LB")
        put("Ben Davies", "LB"); put("Jayden Bogle", "RB"); put("Gabriel Gudmundsson", "LB")
        put("Tino Livramento", "RB"); put("Lewis Hall", "LB"); put("Ferdi Kadıoğlu", "RB")
        put("Maxim De Cuyper", "LB"); put("Adrien Truffert", "LB"); put("Julián Araujo", "RB")
        put("Joško Gvardiol", "LB"); put("Rayan Aït-Nouri", "LB"); put("Rico Lewis", "RB")
        put("Matheus Nunes", "RB"); put("Valentín Barco", "LB"); put("Juanlu Sánchez", "RB")
        put("Julio Soler", "LB"); put("Max Aarons", "RB"); put("Adam Smith", "RB")

        put("Declan Rice", "CDM"); put("Martín Zubimendi", "CDM"); put("Martin Ødegaard", "CAM")
        put("Eberechi Eze", "CAM"); put("Moisés Caicedo", "CDM"); put("Roméo Lavia", "CDM")
        put("Cole Palmer", "CAM"); put("Morgan Rogers", "CAM"); put("Florian Wirtz", "CAM")
        put("Ryan Gravenberch", "CDM"); put("Bruno Fernandes", "CAM"); put("Manuel Ugarte", "CDM")
        put("Carlos Baleba", "CDM"); put("Mason Mount", "CAM"); put("Xavi Simons", "CAM")
        put("James Maddison", "CAM"); put("Sandro Tonali", "CDM"); put("Rodrigo Bentancur", "CDM")
        put("Ethan Ampadu", "CDM"); put("Anton Stach", "CDM"); put("Mats Wieffer", "CDM")
        put("Lewis Cook", "CDM"); put("Tyler Adams", "CDM"); put("Rayan Cherki", "CAM")
        put("Mateo Kovačić", "CM"); put("Brenden Aaronson", "CAM"); put("Matt O'Riley", "CAM")
        put("Pascal Groß", "CM"); put("Ryan Christie", "CM"); put("Marcus Tavernier", "CM")
        put("Alex Scott", "CM"); put("Jordan Henderson", "CM"); put("Wataru Endo", "CDM")

        put("Viktor Gyökeres", "ST"); put("Kai Havertz", "ST"); put("João Pedro", "ST")
        put("Danny Welbeck", "ST"); put("Emmanuel Emegha", "ST"); put("Alexander Isak", "ST")
        put("Hugo Ekitiké", "ST"); put("Matheus Cunha", "ST"); put("Benjamin Šeško", "ST")
        put("Joshua Zirkzee", "ST"); put("Richarlison", "ST"); put("Dominic Solanke", "ST")
        put("Omar Marmoush", "ST"); put("Dominic Calvert-Lewin", "ST"); put("Yoane Wissa", "ST")
        put("William Osula", "ST"); put("Georginio Rutter", "ST"); put("Evan Ferguson", "ST")
        put("Stefanos Tzimas", "ST"); put("Evanilson", "ST"); put("Lukas Nmecha", "ST")
        put("Mathys Tel", "ST"); put("Vakhtang Salia", "ST"); put("Afner Cá", "ST")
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

    private fun fallbackShort(name: String): String {
        val cleaned = name.replace("FC", "").replace("CF", "").replace("AFC", "").trim()
        val words = cleaned.split(" ", "-", "_").filter { it.isNotBlank() && it.length > 1 }
        if (words.size >= 2) {
            val initials = words.map { it.first().uppercaseChar() }.joinToString("")
            if (initials.length >= 3) return initials.take(3)
            if (initials.length == 2) {
                val last = words.last()
                val extra = if (last.length > 1) last[1] else last[0]
                return (initials + extra).uppercase().take(3)
            }
        }
        return cleaned.filter { it.isLetter() }.take(3).uppercase().ifEmpty { name.take(3).uppercase() }
    }

    private fun shortCode(name: String): String =
        TEAM_SHORTS[name] ?: fallbackShort(name)

    private fun colors(name: String): Pair<Color, Color> {
        TEAM_COLORS[name]?.let { return it }
        val h = name.hashCode()
        val r = (((h shr 16) and 0xFF) / 255f) * 0.5f + 0.3f
        val g = (((h shr 8) and 0xFF) / 255f) * 0.5f + 0.3f
        val b = ((h and 0xFF) / 255f) * 0.5f + 0.3f
        return Color(r, g, b, 1f) to Color.WHITE
    }

    private fun countryFallback(league: String): String = when (league.lowercase()) {
        "premier league" -> "England"
        "la liga" -> "Spain"
        "bundesliga" -> "Germany"
        "serie a" -> "Italy"
        "ligue 1" -> "France"
        "national" -> "International"
        else -> ""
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
        val atk = avgOrFallback(players.filter { it.position in setOf("ST", "CF", "LW", "RW") }, 3, overall)
        val mid = avgOrFallback(players.filter { it.position in setOf("CM", "CDM", "CAM", "LM", "RM") }, 3, overall)
        val def = avgOrFallback(players.filter { it.position in setOf("CB", "RB", "LB", "LWB", "RWB") }, 4, overall)
        return Ratings(overall, atk, mid, def)
    }

    private fun parseTeam(tv: JsonValue, leagueName: String, countryRoot: String, seasonRoot: String): Team? {
        val name = tv.getString("team", "")
        if (name.isEmpty()) return null

        val manager = tv.getString("manager", "")
        val stadium = tv.getString("stadium", "")
        val season = tv.getString("season", seasonRoot)

        val players = mutableListOf<Player>()
        val usedNumbers = mutableSetOf<Int>()
        var autoNum = 90

        val pArr = tv.get("players")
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
        val country = countryRoot.ifEmpty { countryFallback(leagueName) }

        return Team(
            league = leagueName,
            country = country,
            name = name,
            short = shortCode(name),
            primary = pri,
            secondary = sec,
            overall = r.overall,
            attack = r.attack,
            midfield = r.midfield,
            defense = r.defense,
            players = players,
            manager = manager,
            stadium = stadium,
            season = season
        )
    }

    /**
     * Loads every *.json file found in assets root, assets/dataset, assets/data.
     * Groups teams by the root "league" value. Last JSON wins per team short code.
     */
    fun loadAll(): Map<String, List<Team>> {
        val leagueMap = LinkedHashMap<String, LinkedHashMap<String, Team>>()
        val paths = LinkedHashSet<String>()

        for (d in listOf("dataset", "data")) {
            val dirHandle = try { Gdx.files.internal(d) } catch (e: Exception) { continue }
            if (dirHandle.exists() && dirHandle.isDirectory) {
                try {
                    dirHandle.list().forEach { fh ->
                        if (fh.name().endsWith(".json", ignoreCase = true)) {
                            paths.add("$d/${fh.name()}")
                        }
                    }
                } catch (_: Exception) { }
            }
        }

        val knownNames = listOf(
            "PREMIER_LEAGUE.json", "PREMIER LEAGUE.json",
            "LA_LIGA.json", "LA LIGA.json",
            "BUNDESLIGA.json",
            "SERIE_A.json", "SERIE A.json",
            "LIGUE_1.json", "LIGUE 1.json", "LIGUE1.json"
        )
        for (n in knownNames) {
            paths.add(n)
            paths.add("dataset/$n")
            paths.add("data/$n")
        }

        for (p in paths) {
            val f = try { Gdx.files.internal(p) } catch (e: Exception) { continue }
            val exists = try { f.exists() } catch (e: Exception) { false }
            if (!exists) continue
            try {
                val root = JsonReader().parse(f)
                val leagueName = root.getString("league", "Unknown League")
                val countryRoot = root.getString("country", "")
                val seasonRoot = root.getString("season", "")
                val teamsArr = root.get("teams") ?: continue
                val leagueTeams = leagueMap.getOrPut(leagueName) { LinkedHashMap() }
                for (tv in teamsArr) {
                    val team = parseTeam(tv, leagueName, countryRoot, seasonRoot) ?: continue
                    leagueTeams[team.short] = team
                }
                Gdx.app?.log("PLData", "Parsed $p -> $leagueName (${leagueTeams.size} teams)")
            } catch (e: Exception) {
                Gdx.app?.log("PLData", "Parse error in $p: ${e.message}")
            }
        }

        val result = LinkedHashMap<String, List<Team>>()
        for ((league, mapTeams) in leagueMap) {
            if (mapTeams.isNotEmpty()) result[league] = mapTeams.values.toList()
        }
        Gdx.app?.log("PLData", "Loaded leagues: ${result.entries.joinToString { "${it.key}=${it.value.size}" }}")
        return result
    }

    /** Convenience — flat list of all JSON-loaded teams */
    fun load(): List<Team> = loadAll().values.flatten()

    fun diagnostic(): String = try {
        val all = loadAll()
        if (all.isEmpty()) "JSON: none loaded"
        else "JSON: " + all.entries.joinToString { "${it.key}=${it.value.size}" }
    } catch (e: Exception) {
        "JSON ERR: ${e.message}"
    }
}
