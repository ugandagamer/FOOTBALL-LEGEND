package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue

object PLData {

    private val KNOWN_LEAGUES = listOf(
        "Premier League", "La Liga", "Bundesliga", "Serie A", "Ligue 1"
    )

    private val TEAM_SHORTS: Map<String, String> = mapOf(
        "Arsenal" to "ARS", "Chelsea" to "CHE", "Liverpool" to "LIV",
        "Manchester United" to "MUN", "Manchester City" to "MCI",
        "Tottenham Hotspur" to "TOT", "Leeds United" to "LEE",
        "Newcastle United" to "NEW", "Brighton & Hove Albion" to "BHA",
        "AFC Bournemouth" to "BOU", "Aston Villa" to "AVL",
        "West Ham United" to "WHU", "Crystal Palace" to "CRY",
        "Everton" to "EVE", "Fulham" to "FUL", "Nottingham Forest" to "NFO",
        "Wolverhampton Wanderers" to "WOL", "Sunderland" to "SUN",
        "Brentford" to "BRE", "Burnley" to "BUR"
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

    private fun normClub(n: String): String {
        var s = n.lowercase().trim().replace("&", "and")
        s = s.replace(Regex("[^a-z0-9 ]"), " ")
        val skip = setOf(
            "fc", "afc", "cf", "sc", "ac", "as", "ss", "us", "club",
            "de", "futbol", "calcio", "1909", "04", "05", "07", "1899",
            "1846", "1907", "1913", "01", "29"
        )
        return s.split(" ").filter { it.isNotEmpty() && it !in skip }.joinToString(" ")
    }

    private fun findBase(name: String, base: List<Team>): Team? {
        val n = normClub(name)
        base.firstOrNull { normClub(it.name) == n }?.let { return it }
        if (n.isNotEmpty()) {
            base.firstOrNull {
                val b = normClub(it.name)
                b.isNotEmpty() && (b.contains(n) || n.contains(b))
            }?.let { return it }
        }
        return null
    }

    private fun autoShort(name: String): String {
        val words = name.split(" ").filter { it.isNotEmpty() }
        if (words.size >= 2) {
            val s = words.take(3).map { it.first().uppercaseChar() }.joinToString("")
            if (s.length == 3) return s
        }
        return name.filter { it.isLetter() }.take(3).uppercase().ifEmpty { "UNK" }
    }

    private fun hashColors(name: String): Pair<Color, Color> {
        val h = name.hashCode()
        val r = (((h shr 16) and 0xFF) / 255f) * 0.5f + 0.3f
        val g = (((h shr 8) and 0xFF) / 255f) * 0.5f + 0.3f
        val b = ((h and 0xFF) / 255f) * 0.5f + 0.3f
        return Color(r, g, b, 1f) to Color.WHITE
    }

    private fun findJson(name: String): JsonValue? {
        val upper = name.uppercase()
        val underscore = upper.replace(" ", "_")
        val names = listOf(upper, underscore).distinct()
        val dirs = listOf("", "dataset/")
        for (dir in dirs) {
            for (n in names) {
                val path = "$dir$n.json"
                val f = try { Gdx.files.internal(path) } catch (e: Exception) { continue }
                val ex = try { f.exists() } catch (e: Exception) { false }
                if (ex) {
                    try {
                        Gdx.app?.log("PLData", "Found JSON $path")
                        return JsonReader().parse(f)
                    } catch (e: Exception) {
                        Gdx.app?.log("PLData", "Parse error $path: ${e.message}")
                    }
                }
            }
        }
        return null
    }

    /**
     * Extracts team entries from ANY supported JSON structure:
     *   1. { "teams": [ { ... }, { ... } ] }         (league file)
     *   2. { "team": { "name": "...", "players": [...] } }   (nested single team)
     *   3. { "team": "Name", "players": [...] }      (flat single team)
     */
    private fun extractEntries(root: JsonValue): List<JsonValue> {
        val teamsArr = root.get("teams")
        if (teamsArr != null && teamsArr.isArray) {
            val l = mutableListOf<JsonValue>()
            for (v in teamsArr) l.add(v)
            return l
        }
        val teamNode = root.get("team")
        if (teamNode != null && teamNode.isObject) {
            return listOf(teamNode)
        }
        if (root.has("players")) {
            return listOf(root)
        }
        return emptyList()
    }

    /** Reads team name from any of the common field layouts. */
    private fun extractTeamName(tv: JsonValue): String {
        val t = tv.get("team")
        if (t != null && t.isString) return tv.getString("team", "")
        val n = tv.get("name")
        if (n != null && n.isString) return tv.getString("name", "")
        return ""
    }

    private fun extractManager(tv: JsonValue): String {
        val m = tv.getString("manager", "")
        if (m.isNotBlank()) return m
        return tv.getString("coach", "")
    }

    private fun extractStadium(tv: JsonValue): String {
        val s = tv.get("stadium")
        if (s == null || s.isNull) return ""
        if (s.isString) return s.asString()
        if (s.isArray) {
            val list = mutableListOf<String>()
            for (v in s) if (v.isString) list.add(v.asString())
            return list.joinToString(", ")
        }
        return ""
    }

    private fun extractPlayerRating(p: JsonValue): Int = when {
        p.has("random_rating") -> p.getInt("random_rating", 75)
        p.has("rating") -> p.getInt("rating", 75)
        else -> 75
    }

    private fun parseTeams(
        root: JsonValue,
        leagueName: String,
        base: List<Team>,
        forcedCountry: String?,
        forcedShort: String? = null,
        forcedPri: Color? = null,
        forcedSec: Color? = null
    ): List<Team> {
        val out = mutableListOf<Team>()
        val rootCountry = root.getString("country", "")
        val entries = extractEntries(root)

        for (tv in entries) {
            val rawName = extractTeamName(tv)
            val name = rawName.ifBlank { forcedCountry ?: "" }
            if (name.isBlank()) continue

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
                    } else shirtVal.asInt()
                    usedNumbers.add(shirtNum)
                    val pos = mapPosition(pname, p.getString("position", "Midfielder"))
                    val rating = extractPlayerRating(p)
                    players.add(Player(pname, pos, rating, shirtNum))
                }
            }
            if (players.size < 11) {
                Gdx.app?.log("PLData", "Skip $name (only ${players.size} players)")
                continue
            }

            val baseMatch = if (forcedCountry != null) null else findBase(name, base)
            val short = forcedShort
                ?: TEAM_SHORTS[name]
                ?: baseMatch?.short
                ?: autoShort(name)

            val (pri, sec) = when {
                forcedPri != null && forcedSec != null -> forcedPri to forcedSec
                baseMatch != null -> baseMatch.primary to baseMatch.secondary
                else -> hashColors(name)
            }

            val country = when {
                forcedCountry != null -> tv.getString("country", forcedCountry)
                rootCountry.isNotEmpty() -> rootCountry
                baseMatch != null -> baseMatch.country
                else -> "Unknown"
            }

            val r = computeRatings(players)
            val manager = extractManager(tv)
            val stadium = extractStadium(tv)

            out.add(
                Team(
                    league = leagueName,
                    country = country,
                    name = name,
                    short = short,
                    primary = pri,
                    secondary = sec,
                    overall = r.overall,
                    attack = r.attack,
                    midfield = r.midfield,
                    defense = r.defense,
                    players = players,
                    manager = manager,
                    stadium = stadium
                )
            )
        }
        return out
    }

    // ---------- Auto-discovery of ALL JSON files ----------

    private fun listJsonFiles(): List<FileHandle> {
        val dirs = listOf("", "dataset", "dataset/")
        val out = LinkedHashMap<String, FileHandle>()

        for (d in dirs) {
            try {
                val dirHandle = if (d.isBlank()) Gdx.files.internal("") else Gdx.files.internal(d)
                if (!dirHandle.exists() || !dirHandle.isDirectory) continue
                val children = try { dirHandle.list() } catch (e: Exception) { continue }
                for (f in children) {
                    if (!f.isDirectory && f.extension().equals("json", true)) {
                        out[f.path().lowercase()] = f
                    }
                }
            } catch (e: Exception) {
                Gdx.app?.log("PLData", "listJsonFiles err $d: ${e.message}")
            }
        }
        return out.values.toList()
    }

    private fun fileBaseName(f: FileHandle): String =
        f.nameWithoutExtension().replace("_", " ").trim()

    private fun normalizeKey(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private val countryByKey: Map<String, CountryInfo> by lazy {
        val m = HashMap<String, CountryInfo>()
        for (c in CountryDb.all) {
            m[normalizeKey(c.name)] = c
            m[normalizeKey(c.code)] = c
        }
        m
    }

    private fun countryForFile(fileBase: String, root: JsonValue, teamName: String?): CountryInfo? {
        countryByKey[normalizeKey(fileBase)]?.let { return it }
        countryByKey[normalizeKey(root.getString("country", ""))]?.let { return it }
        if (!teamName.isNullOrBlank()) {
            countryByKey[normalizeKey(teamName)]?.let { return it }
        }
        return null
    }

    private fun addTeamsToMap(out: MutableMap<String, MutableList<Team>>, lg: String, list: List<Team>) {
        if (list.isEmpty()) return
        out.getOrPut(lg) { mutableListOf() }.addAll(list)
    }

    /** Loads ALL JSON files present in assets root + dataset/. */
    fun loadAll(baseTeams: List<Team>): Map<String, List<Team>> {
        val out = LinkedHashMap<String, MutableList<Team>>()
        val files = listJsonFiles()
        val processed = mutableSetOf<String>()

        Gdx.app?.log("PLData", "Discovered ${files.size} JSON files")

        for (f in files) {
            val pathKey = f.path().lowercase()
            if (!processed.add(pathKey)) continue

            val root = try {
                JsonReader().parse(f)
            } catch (e: Exception) {
                Gdx.app?.log("PLData", "Parse error ${f.path()}: ${e.message}")
                continue
            }

            val teamsArr = root.get("teams")
            val teamNode = root.get("team")
            val hasTeamsArray = teamsArr != null && teamsArr.isArray
            val hasTeamObject = teamNode != null && teamNode.isObject
            val hasPlayers = root.has("players")

            if (!hasTeamsArray && !hasTeamObject && !hasPlayers) {
                Gdx.app?.log("PLData", "Skip ${f.name()} (no teams/players/team object)")
                continue
            }

            val baseName = fileBaseName(f)
            val rawTeamName = when {
                hasTeamObject -> teamNode.getString("name", "")
                teamNode != null && teamNode.isString -> root.getString("team", "")
                else -> ""
            }
            val possibleCountry = countryForFile(baseName, root, rawTeamName)

            if (possibleCountry != null) {
                // National team file
                val (pri, sec) = CountryDb.colorPair(possibleCountry)
                val list = parseTeams(root, "National", baseTeams, possibleCountry.name,
                    possibleCountry.code, pri, sec)
                addTeamsToMap(out, "National", list)
                Gdx.app?.log("PLData", "National ${possibleCountry.name}: ${list.size} teams")
            } else {
                // Club league file
                val leagueFromJson = root.getString("league", baseName).ifBlank { baseName }
                val list = parseTeams(root, leagueFromJson, baseTeams, null)
                addTeamsToMap(out, leagueFromJson, list)
                Gdx.app?.log("PLData", "League $leagueFromJson: ${list.size} teams")
            }
        }

        // Fallback: try KNOWN_LEAGUES if discovery missed them
        for (lg in KNOWN_LEAGUES) {
            if (out.containsKey(lg)) continue
            val root = findJson(lg) ?: continue
            val leagueFromJson = root.getString("league", lg).ifBlank { lg }
            val list = parseTeams(root, leagueFromJson, baseTeams, null)
            addTeamsToMap(out, leagueFromJson, list)
        }

        // Fallback: try countries if discovery missed them
        if (!out.containsKey("National")) {
            val nat = mutableListOf<Team>()
            for (c in CountryDb.all) {
                val root = findJson(c.name) ?: continue
                val (pri, sec) = CountryDb.colorPair(c)
                val list = parseTeams(root, "National", baseTeams, c.name, c.code, pri, sec)
                nat.addAll(list)
            }
            addTeamsToMap(out, "National", nat)
        }

        return out
    }

    /** Compatibility — Premier League only */
    fun load(): List<Team> =
        try { loadAll(emptyList())["Premier League"] ?: emptyList() } catch (e: Exception) { emptyList() }

    fun diagnostic(): String = try {
        val m = loadAll(emptyList())
        if (m.isEmpty()) "JSON: none"
        else "JSON: " + m.entries.joinToString(" ") { "${it.key}=${it.value.size}" }
    } catch (e: Exception) {
        "JSON ERR ${e.message}"
    }
}
