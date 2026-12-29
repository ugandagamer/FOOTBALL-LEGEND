package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue

object PLData {

    private enum class FileKind { LEAGUE, NATIONAL, TEAM, COMPETITION, UNKNOWN }

    data class CompetitionInfo(
        val name: String,
        val format: String,
        val teams: List<String>
    )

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

    private val competitionsMap = LinkedHashMap<String, CompetitionInfo>()

    fun competitions(): Map<String, CompetitionInfo> = competitionsMap.toMap()

    private fun mapPosition(playerName: String, rawPos: String): String {
    POSITION_OVERRIDES[playerName]?.let { return it }
    val p = rawPos.trim().lowercase()
    return when (p) {
        "goalkeeper", "goalie", "gk", "keeper" -> "GK"
        "defender", "centre-back", "center-back", "cb", "cb/lb", "cb/rb" -> "CB"
        "left-back", "left back", "lb", "lwb", "left wing-back" -> "LB"
        "right-back", "right back", "rb", "rwb", "right wing-back" -> "RB"
        "midfielder", "midfield", "cm", "centre mid", "center mid" -> "CM"
        "defensive mid", "defensive midfielder", "cdm", "dm", "holding mid" -> "CDM"
        "attacking mid", "attacking midfielder", "cam", "am", "playmaker" -> "CAM"
        "left mid", "left midfielder", "lm", "left wing" -> "LM"
        "right mid", "right midfielder", "rm" -> "RM"
        "winger", "lw", "left winger" -> "LW"
        "rw", "right winger" -> "RW"
        "forward", "striker", "st", "cf", "centre forward", "center forward", "fw" -> "ST"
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

    private fun normalizeKey(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun normPlayerName(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private val countryByKey: Map<String, CountryInfo> by lazy {
        val m = HashMap<String, CountryInfo>()
        for (c in CountryDb.all) {
            m[normalizeKey(c.name)] = c
            m[normalizeKey(c.code)] = c
        }
        m
    }

    private fun countryForName(raw: String): CountryInfo? {
        if (raw.isBlank()) return null
        val key = normalizeKey(raw)
        countryByKey[key]?.let { return it }
        // Try partial match for names like "Uganda Cranes"
        return CountryDb.all.firstOrNull {
            val n = normalizeKey(it.name)
            n.isNotEmpty() && (key.contains(n) || n.contains(key))
        }
    }

    private fun collectJsonFiles(handle: FileHandle, depth: Int, out: MutableMap<String, FileHandle>) {
        if (depth > 4) return
        try {
            if (!handle.exists() || !handle.isDirectory) return
            val children = handle.list() ?: return
            for (f in children) {
                if (f.isDirectory) {
                    collectJsonFiles(f, depth + 1, out)
                } else if (f.extension().equals("json", true)) {
                    out[f.path().lowercase().replace('\\', '/')] = f
                }
            }
        } catch (e: Exception) {
            Gdx.app?.log("PLData", "list err ${handle.path()}: ${e.message}")
        }
    }

    private fun listJsonFiles(): List<FileHandle> {
        val out = LinkedHashMap<String, FileHandle>()
        val roots = listOf(
            "", "dataset", "dataset/leagues", "dataset/teams",
            "dataset/national", "dataset/competitions"
        )
        for (r in roots) {
            val h = if (r.isBlank()) Gdx.files.internal("") else Gdx.files.internal(r)
            collectJsonFiles(h, 0, out)
        }
        return out.values.toList()
    }

    private fun fileBaseName(f: FileHandle): String =
        f.nameWithoutExtension().replace("_", " ").trim()

    private fun classify(f: FileHandle, root: JsonValue): FileKind {
        val path = f.path().lowercase().replace('\\', '/')
        val base = fileBaseName(f)
        val type = root.getString("type", "").lowercase()
        val leagueField = root.getString("league", "")

        if (type == "competition" || root.has("competition") || path.contains("/competitions/"))
            return FileKind.COMPETITION

        if (type == "national" || root.getBoolean("national", false) || path.contains("/national/"))
            return FileKind.NATIONAL

        if (type == "team" || type == "club" || path.contains("/teams/") || path.contains("/clubs/"))
            return FileKind.TEAM

        if (type == "league")
            return FileKind.LEAGUE

        if (leagueField.equals("National", true))
            return FileKind.NATIONAL

        val teamsArr = root.get("teams")
        if (teamsArr != null && teamsArr.isArray) {
            // A teams array is a league/competition unless explicitly national.
            return FileKind.LEAGUE
        }

        val teamNode = root.get("team")
        val hasTeam = teamNode != null && (teamNode.isObject || teamNode.isString)
        val hasPlayers = root.has("players")

        if (hasTeam || hasPlayers) {
            val rawName = when {
                teamNode != null && teamNode.isObject -> teamNode.getString("name", "")
                teamNode != null && teamNode.isString -> root.getString("team", "")
                else -> root.getString("team", "")
            }
            val country = countryForName(base)
                ?: countryForName(rawName)
                ?: countryForName(root.getString("country", ""))
            if (country != null) return FileKind.NATIONAL
            return FileKind.TEAM
        }

        return FileKind.UNKNOWN
    }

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
        forcedSec: Color? = null,
        minPlayers: Int = 11,
        nationPool: MutableMap<String, MutableList<Player>>? = null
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
                    val player = Player(pname, pos, rating, shirtNum)
                    players.add(player)

                    val natRaw = p.getString("nationality", "")
                    if (natRaw.isNotBlank() && nationPool != null) {
                        val ci = countryForName(natRaw)
                        if (ci != null) {
                            nationPool.getOrPut(ci.code) { mutableListOf() }.add(player)
                        }
                    }
                }
            }
            if (players.size < minPlayers) {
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

    private fun normalizeNumbers(players: List<Player>): MutableList<Player> {
        val used = mutableSetOf<Int>()
        var next = 1
        val out = mutableListOf<Player>()
        for (p in players) {
            var num = p.number
            if (num <= 0 || used.contains(num)) {
                while (used.contains(next)) next++
                num = next
                next++
            }
            used.add(num)
            out.add(Player(p.name, p.position, p.rating, num))
        }
        return out
    }

    private fun mergePlayers(existing: List<Player>, extra: List<Player>, max: Int): MutableList<Player> {
        val map = LinkedHashMap<String, Player>()
        for (p in existing) map[normPlayerName(p.name)] = p
        for (p in extra) {
            val k = normPlayerName(p.name)
            val old = map[k]
            if (old == null) {
                map[k] = p
            } else if (p.rating > old.rating) {
                map[k] = Player(p.name, p.position, p.rating, old.number)
            }
        }
        return normalizeNumbers(map.values.sortedByDescending { it.rating }.take(max))
    }

    private fun addTeamsToMap(out: MutableMap<String, MutableList<Team>>, lg: String, list: List<Team>) {
        if (list.isEmpty()) return
        out.getOrPut(lg) { mutableListOf() }.addAll(list)
    }

    private fun applyNationalPool(
        out: MutableMap<String, MutableList<Team>>,
        pool: Map<String, MutableList<Player>>
    ) {
        val natList = out.getOrPut("National") { mutableListOf() }

        for ((code, rawPlayers) in pool) {
            val country = CountryDb.byCode(code) ?: continue
            val extra = rawPlayers.distinctBy { normPlayerName(it.name) }

            val idx = natList.indexOfFirst {
                it.short.equals(code, true) ||
                        normalizeKey(it.country) == normalizeKey(country.name) ||
                        countryForName(it.name)?.code == code
            }

            if (idx >= 0) {
                val existing = natList[idx]
                val merged = mergePlayers(existing.players, extra, 30)
                if (merged.size >= 11) {
                    val r = computeRatings(merged)
                    natList[idx] = Team(
                        league = "National",
                        country = country.name,
                        name = existing.name,
                        short = existing.short.ifBlank { country.code },
                        primary = existing.primary,
                        secondary = existing.secondary,
                        overall = r.overall,
                        attack = r.attack,
                        midfield = r.midfield,
                        defense = r.defense,
                        players = merged,
                        manager = existing.manager,
                        stadium = existing.stadium
                    )
                }
            } else {
                val merged = mergePlayers(emptyList(), extra, 26)
                if (merged.size >= 11) {
                    val (pri, sec) = CountryDb.colorPair(country)
                    val r = computeRatings(merged)
                    natList.add(
                        Team(
                            league = "National",
                            country = country.name,
                            name = country.name,
                            short = country.code,
                            primary = pri,
                            secondary = sec,
                            overall = r.overall,
                            attack = r.attack,
                            midfield = r.midfield,
                            defense = r.defense,
                            players = merged,
                            manager = "",
                            stadium = ""
                        )
                    )
                }
            }
        }

        if (natList.isEmpty()) out.remove("National")
    }

    private fun findTeamLocation(
        out: Map<String, MutableList<Team>>,
        target: Team
    ): Pair<MutableList<Team>, Int>? {
        val n = normClub(target.name)
        for ((_, list) in out) {
            val idx = list.indexOfFirst {
                normClub(it.name) == n ||
                        (target.short.length == 3 && it.short.equals(target.short, true))
            }
            if (idx >= 0) return list to idx
        }
        return null
    }

    private fun applyTeamOverride(
        out: MutableMap<String, MutableList<Team>>,
        ov: Team
    ) {
        val loc = findTeamLocation(out, ov)
        if (loc != null) {
            val list = loc.first
            val idx = loc.second
            val existing = list[idx]
            val players = if (ov.players.size >= 11) {
                ov.players
            } else {
                mergePlayers(existing.players, ov.players, 40)
            }
            val r = computeRatings(players)
            list[idx] = Team(
                league = existing.league,
                country = existing.country.ifBlank { ov.country },
                name = existing.name,
                short = existing.short,
                primary = existing.primary,
                secondary = existing.secondary,
                overall = r.overall,
                attack = r.attack,
                midfield = r.midfield,
                defense = r.defense,
                players = players,
                manager = ov.manager.ifBlank { existing.manager },
                stadium = ov.stadium.ifBlank { existing.stadium }
            )
            Gdx.app?.log("PLData", "Updated team ${existing.name}")
        } else {
            val lg = ov.league.ifBlank { "Custom" }
            out.getOrPut(lg) { mutableListOf() }.add(ov)
            Gdx.app?.log("PLData", "Added team ${ov.name} to $lg")
        }
    }

    private fun parseCompetition(root: JsonValue, baseName: String): CompetitionInfo? {
        val name = root.getString("competition", root.getString("name", baseName))
            .ifBlank { baseName }
        val format = root.getString("format", root.getString("type", "cup"))
        val teams = mutableListOf<String>()

        val arr = root.get("teams")
        if (arr != null && arr.isArray) {
            for (v in arr) {
                if (v.isString) teams.add(v.asString())
                else if (v.isObject) {
                    val tn = v.getString("team", v.getString("name", ""))
                    if (tn.isNotBlank()) teams.add(tn)
                }
            }
        }
        return CompetitionInfo(name, format, teams)
    }

    /** Loads ALL JSON files present in assets root + dataset/. */
    fun loadAll(baseTeams: List<Team>): Map<String, List<Team>> {
        val out = LinkedHashMap<String, MutableList<Team>>()
        competitionsMap.clear()

        val files = listJsonFiles()
        val nationPool = LinkedHashMap<String, MutableList<Player>>()

        val leagueFiles = mutableListOf<Pair<FileHandle, JsonValue>>()
        val nationalFiles = mutableListOf<Pair<FileHandle, JsonValue>>()
        val teamFiles = mutableListOf<Pair<FileHandle, JsonValue>>()
        val competitionFiles = mutableListOf<Pair<FileHandle, JsonValue>>()

        Gdx.app?.log("PLData", "Discovered ${files.size} JSON files")

        for (f in files) {
            val root = try {
                JsonReader().parse(f)
            } catch (e: Exception) {
                Gdx.app?.log("PLData", "Parse error ${f.path()}: ${e.message}")
                continue
            }
            when (classify(f, root)) {
                FileKind.LEAGUE -> leagueFiles.add(f to root)
                FileKind.NATIONAL -> nationalFiles.add(f to root)
                FileKind.TEAM -> teamFiles.add(f to root)
                FileKind.COMPETITION -> competitionFiles.add(f to root)
                FileKind.UNKNOWN -> {
                    Gdx.app?.log("PLData", "Skip ${f.name()} (unknown type)")
                }
            }
        }

        // 1. Leagues
        for ((f, root) in leagueFiles) {
            val baseName = fileBaseName(f)
            val leagueFromJson = root.getString("league", baseName).ifBlank { baseName }
            val list = parseTeams(
                root, leagueFromJson, baseTeams,
                forcedCountry = null,
                minPlayers = 11,
                nationPool = nationPool
            )
            addTeamsToMap(out, leagueFromJson, list)
            Gdx.app?.log("PLData", "League $leagueFromJson: ${list.size} teams (${f.name()})")
        }

        // 2. National files
        for ((f, root) in nationalFiles) {
            val baseName = fileBaseName(f)
            val entries = extractEntries(root)
            if (entries.size <= 1) {
                val teamNode = root.get("team")
                val rawName = when {
                    teamNode != null && teamNode.isObject -> teamNode.getString("name", "")
                    teamNode != null && teamNode.isString -> root.getString("team", "")
                    else -> root.getString("team", "")
                }
                val country = countryForName(baseName)
                    ?: countryForName(rawName)
                    ?: countryForName(root.getString("country", ""))
                val (pri, sec) = country?.let { CountryDb.colorPair(it) } ?: (null to null)
                val list = parseTeams(
                    root, "National", baseTeams,
                    forcedCountry = country?.name,
                    forcedShort = country?.code,
                    forcedPri = pri,
                    forcedSec = sec,
                    minPlayers = 11,
                    nationPool = nationPool
                )
                addTeamsToMap(out, "National", list)
                Gdx.app?.log("PLData", "National ${country?.name ?: baseName}: ${list.size}")
            } else {
                val list = parseTeams(
                    root, "National", baseTeams,
                    forcedCountry = null,
                    minPlayers = 11,
                    nationPool = nationPool
                )
                addTeamsToMap(out, "National", list)
                Gdx.app?.log("PLData", "National pack ${f.name()}: ${list.size}")
            }
        }

        // 3. Team overrides
        for ((f, root) in teamFiles) {
            val baseName = fileBaseName(f)
            val leagueField = root.getString("league", "Custom").ifBlank { "Custom" }
            val list = parseTeams(
                root, leagueField, baseTeams,
                forcedCountry = null,
                minPlayers = 1,
                nationPool = nationPool
            )
            for (ov in list) applyTeamOverride(out, ov)
        }

        // 4. Competitions
        for ((f, root) in competitionFiles) {
            val info = parseCompetition(root, fileBaseName(f))
            if (info != null) {
                competitionsMap[info.name] = info
                Gdx.app?.log("PLData", "Competition ${info.name}: ${info.teams.size} teams")
            }
        }

        // 5. Nationality sync -> national teams
        applyNationalPool(out, nationPool)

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
