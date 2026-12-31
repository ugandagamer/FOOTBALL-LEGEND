package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.JsonReader
import java.util.WeakHashMap
import kotlin.random.Random

// ==================== LOAN DATA ====================

data class LoanRecord(
    val playerName: String,
    val fromTeamName: String,
    val toTeamName: String,
    val startSeason: Int,
    val returnSeason: Int
)

// ==================== BACKING STORES ====================
// Global loans survive season rollover (new world shares them).
// Dev changes and market state are per-world (WeakHashMap) and persisted in ml_save.json.

private val globalLoans = mutableListOf<LoanRecord>()

private data class MarketWorldState(
    val customAskingPrices: MutableMap<String, Long> = LinkedHashMap(),
    val listedPlayers: MutableSet<String> = LinkedHashSet(),
    val freeAgents: MutableList<Player> = mutableListOf()
)

private object MasterLeagueExtraStore {
    private val changes = WeakHashMap<MasterLeagueState, MutableMap<String, Int>>()
    private val market = WeakHashMap<MasterLeagueState, MarketWorldState>()

    fun changes(ml: MasterLeagueState): MutableMap<String, Int> =
        changes.getOrPut(ml) { LinkedHashMap() }

    fun market(ml: MasterLeagueState): MarketWorldState =
        market.getOrPut(ml) { MarketWorldState() }

    fun clearAll() {
        changes.clear()
        market.clear()
    }
}

/** Global list — survives rollover so loans can return automatically at season end. */
val MasterLeagueState.activeLoans: MutableList<LoanRecord>
    get() = globalLoans

/** Per-world — cleared every week, filled by developPlayers(). */
val MasterLeagueState.lastWeekChanges: MutableMap<String, Int>
    get() = MasterLeagueExtraStore.changes(this)

/** Per-world custom asking prices keyed by "team:number:name". */
val MasterLeagueState.customAskingPrices: MutableMap<String, Long>
    get() = MasterLeagueExtraStore.market(this).customAskingPrices

/** Per-world player keys listed on the transfer market. */
val MasterLeagueState.listedPlayers: MutableSet<String>
    get() = MasterLeagueExtraStore.market(this).listedPlayers

/** Per-world free agents pool persisted across saves. */
val MasterLeagueState.freeAgents: MutableList<Player>
    get() = MasterLeagueExtraStore.market(this).freeAgents

// ==================== AI TRANSFERS ====================

fun MasterLeagueState.simulateAiTransfers() {
    if (currentWindow == TransferWindow.CLOSED) return
    if (allLeagues.size < 2) return

    val rng = Random(currentWeek * 31 + seasonNumber * 7 + 17)
    val allTeams = mutableListOf<Team>()
    for ((_, ls) in allLeagues) allTeams.addAll(ls.teams)
    if (allTeams.size < 4) return

    val target = 1 + rng.nextInt(3)
    var done = 0
    var tries = 0

    while (done < target && tries < 25) {
        tries++
        val buyer = allTeams[rng.nextInt(allTeams.size)]
        val seller = allTeams[rng.nextInt(allTeams.size)]
        if (buyer.name == seller.name) continue
        if (buyer.name == playerTeam.name || seller.name == playerTeam.name) continue
        if (seller.players.size <= 14) continue
        if (buyer.players.size >= 32) continue

        val candidates = seller.players.filter {
            it.rating >= 68 && it.rating <= buyer.overall + 8
        }
        if (candidates.isEmpty()) continue

        val sorted = candidates.sortedByDescending { it.rating }
        val player = sorted[rng.nextInt(minOf(3, sorted.size))]
        val fee = (player.price * (0.85f + rng.nextFloat() * 0.5f)).toInt()

        seller.players.removeAll { it.name == player.name }
        var num = player.number
        if (buyer.players.any { it.number == num }) {
            num = (1..99).firstOrNull { n -> buyer.players.none { it.number == n } } ?: 99
        }
        buyer.players.add(player.copy(number = num))

        transferLog.add(TransferRecord(
            currentWeek, seasonNumber, player.name,
            seller.name, buyer.name, fee
        ))
        news.add(NewsItem(
            currentWeek, seasonNumber, "transfer",
            "${buyer.name} sign ${player.name} from ${seller.name}",
            "Fee: $${"%,d".format(fee)}"
        ))
        done++
    }
}

// ==================== PLAYER DEVELOPMENT ====================

fun MasterLeagueState.developPlayers() {
    val scorers = mutableSetOf<String>()
    for ((_, rounds) in allResults) {
        rounds.lastOrNull()?.forEach { r ->
            for (g in r.goals) scorers.add(g.scorer)
        }
    }

    lastWeekChanges.clear()

    val rng = Random(currentWeek * 97 + seasonNumber * 13 + 5)

    for ((_, ls) in allLeagues) {
        for (team in ls.teams) {
            for (i in team.players.indices) {
                val p = team.players[i]
                val age = p.age
                val scored = p.name in scorers

                val growthChance = when {
                    scored -> 0.40f
                    age <= 22 -> 0.22f
                    age <= 26 -> 0.14f
                    age <= 29 -> 0.07f
                    else -> 0f
                }
                val declineChance = when {
                    age >= 34 -> 0.30f
                    age >= 31 -> 0.15f
                    age >= 29 -> 0.05f
                    else -> 0f
                }

                val roll = rng.nextFloat()
                var newRating = p.rating
                if (roll < growthChance && newRating < 97) newRating++
                else if (roll < growthChance + declineChance && newRating > 50) newRating--

                if (newRating != p.rating) {
                    val delta = newRating - p.rating
                    team.players[i] = p.copy(rating = newRating)
                    lastWeekChanges[p.name] = delta

                    if (team.name == playerTeam.name) {
                        val dir = if (delta > 0) "UP" else "DOWN"
                        news.add(NewsItem(
                            currentWeek, seasonNumber, "development",
                            "${p.name} ${dir} to ${newRating} OVR",
                            "Player development  ·  ${if (delta > 0) "+" else ""}$delta"
                        ))
                    }
                }
            }
        }
    }
}

// ==================== LOAN FINALIZE ====================

fun MasterLeagueState.finalizeLoan(offer: TransferOffer): Boolean {
    if (offer.status != NegotiationStatus.READY_TO_SIGN) return false

    val loanFee = (offer.player.price * 0.05f).toInt()

    if (budget < loanFee) {
        offer.status = NegotiationStatus.CANCELLED
        offer.message = "Insufficient budget for loan fee"
        return false
    }

    val newWageBill = weeklyWageBill() + offer.wage
    if (newWageBill > wageBudget) {
        offer.status = NegotiationStatus.CANCELLED
        offer.message = "Wage budget exceeded"
        return false
    }

    if (!offer.fromTeam.players.removeAll { it.name == offer.player.name }) {
        offer.status = NegotiationStatus.CANCELLED
        offer.message = "Player no longer available"
        return false
    }

    val loanYears = if (offer.years > 0) offer.years else 1
    activeLoans.add(LoanRecord(
        playerName = offer.player.name,
        fromTeamName = offer.fromTeam.name,
        toTeamName = offer.toTeam.name,
        startSeason = seasonNumber,
        returnSeason = seasonNumber + loanYears
    ))

    budget -= loanFee
    var num = offer.player.number
    if (playerTeam.players.any { it.number == num }) {
        num = (1..99).firstOrNull { n -> playerTeam.players.none { it.number == n } } ?: 99
    }
    playerTeam.players.add(offer.player.copy(number = num))
    contractYears[offer.player.name] = offer.years

    transferLog.add(TransferRecord(
        currentWeek, seasonNumber,
        "${offer.player.name} (LOAN)",
        offer.fromTeam.name, playerTeam.name, loanFee
    ))
    news.add(NewsItem(
        currentWeek, seasonNumber, "transfer",
        "${playerTeam.name} sign ${offer.player.name} on loan from ${offer.fromTeam.name}",
        "Loan fee: $${"%,d".format(loanFee)} · Returns season ${seasonNumber + loanYears}"
    ))

    offer.status = NegotiationStatus.COMPLETED
    offer.message = "Loan completed! Returns season ${seasonNumber + loanYears}"
    return true
}

// ==================== LOAN RETURNS ====================

fun MasterLeagueState.processLoanReturns() {
    if (activeLoans.isEmpty()) return

    val returning = activeLoans.filter { it.returnSeason <= seasonNumber }
    for (loan in returning) {
        val borrowTeam = findTeamByName(loan.toTeamName)
        val origTeam = findTeamByName(loan.fromTeamName)

        if (borrowTeam != null && origTeam != null) {
            val player = borrowTeam.players.firstOrNull { it.name == loan.playerName }
            if (player != null) {
                borrowTeam.players.removeAll { it.name == loan.playerName }
                var num = player.number
                if (origTeam.players.any { it.number == num }) {
                    num = (1..99).firstOrNull { n -> origTeam.players.none { it.number == n } } ?: 99
                }
                origTeam.players.add(player.copy(number = num))
                contractYears.remove(loan.playerName)

                news.add(NewsItem(
                    currentWeek, seasonNumber, "transfer",
                    "${loan.playerName} returns to ${origTeam.name} after loan",
                    "Loan ended"
                ))
            }
        }
        activeLoans.remove(loan)
    }
}

private fun MasterLeagueState.findTeamByName(name: String): Team? {
    for ((_, ls) in allLeagues) {
        ls.teams.firstOrNull { it.name == name }?.let { return it }
    }
    return null
}

// ==================== SAVE / LOAD ====================

private fun esc(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "")

fun MasterLeagueState.saveToFile(path: String = "ml_save.json"): Boolean {
    // Auto-process any loans that are due before saving
    processLoanReturns()

    return try {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("\"budget\":$budget,\n")
        sb.append("\"wageBudget\":$wageBudget,\n")
        sb.append("\"seasonNumber\":$seasonNumber,\n")
        sb.append("\"currentWeek\":$currentWeek,\n")
        sb.append("\"userLeague\":\"${esc(league.name)}\",\n")
        sb.append("\"playerTeamName\":\"${esc(playerTeam.name)}\",\n")
        sb.append("\"playerTeamShort\":\"${esc(playerTeam.short)}\",\n")

        sb.append("\"leagues\":{")
        var f1 = true
        for ((lgName, ls) in allLeagues) {
            if (!f1) sb.append(",")
            f1 = false
            sb.append("\"${esc(lgName)}\":{")
            sb.append("\"currentRound\":${ls.currentRound},")
            sb.append("\"playerTeamIdx\":${ls.playerTeamIdx},")
            sb.append("\"standings\":[")
            ls.standings.forEachIndexed { i, row ->
                if (i > 0) sb.append(",")
                sb.append("{\"played\":${row.played},\"won\":${row.won},\"drawn\":${row.drawn},")
                sb.append("\"lost\":${row.lost},\"gf\":${row.gf},\"ga\":${row.ga}}")
            }
            sb.append("]}")
        }
        sb.append("},\n")

        val allTeams = mutableMapOf<String, Team>()
        for ((_, ls) in allLeagues) for (t in ls.teams) allTeams[t.name] = t
        allTeams[playerTeam.name] = playerTeam

        sb.append("\"rosters\":{")
        var f2 = true
        for ((tn, t) in allTeams) {
            if (!f2) sb.append(",")
            f2 = false
            sb.append("\"${esc(tn)}\":[")
            t.players.forEachIndexed { i, p ->
                if (i > 0) sb.append(",")
                sb.append("{\"n\":\"${esc(p.name)}\",\"p\":\"${esc(p.position)}\",")
                sb.append("\"r\":${p.rating},\"#\":${p.number},\"a\":${p.age}}")
            }
            sb.append("]")
        }
        sb.append("},\n")

        sb.append("\"contracts\":{")
        var f3 = true
        for ((pn, yrs) in contractYears) {
            if (!f3) sb.append(",")
            f3 = false
            sb.append("\"${esc(pn)}\":$yrs")
        }
        sb.append("},\n")

        sb.append("\"customAskingPrices\":{")
        var fPrice = true
        for ((key, price) in customAskingPrices) {
            if (!fPrice) sb.append(",")
            fPrice = false
            sb.append("\"${esc(key)}\":$price")
        }
        sb.append("},\n")

        sb.append("\"listedPlayers\":[")
        listedPlayers.toList().forEachIndexed { i, key ->
            if (i > 0) sb.append(",")
            sb.append("\"${esc(key)}\"")
        }
        sb.append("],\n")

        sb.append("\"freeAgents\":[")
        freeAgents.forEachIndexed { i, fa ->
            if (i > 0) sb.append(",")
            sb.append("{\"n\":\"${esc(fa.name)}\",\"p\":\"${esc(fa.position)}\",")
            sb.append("\"r\":${fa.rating},\"#\":${fa.number},\"a\":${fa.age}}")
        }
        sb.append("],\n")

        sb.append("\"loans\":[")
        activeLoans.forEachIndexed { i, loan ->
            if (i > 0) sb.append(",")
            sb.append("{\"pn\":\"${esc(loan.playerName)}\",")
            sb.append("\"from\":\"${esc(loan.fromTeamName)}\",")
            sb.append("\"to\":\"${esc(loan.toTeamName)}\",")
            sb.append("\"start\":${loan.startSeason},")
            sb.append("\"ret\":${loan.returnSeason}}")
        }
        sb.append("],\n")

        sb.append("\"news\":[")
        news.takeLast(80).forEachIndexed { i, n ->
            if (i > 0) sb.append(",")
            sb.append("{\"w\":${n.week},\"s\":${n.season},\"c\":\"${esc(n.category)}\",")
            sb.append("\"h\":\"${esc(n.headline)}\",\"b\":\"${esc(n.body)}\"}")
        }
        sb.append("],\n")

        sb.append("\"transfers\":[")
        transferLog.takeLast(80).forEachIndexed { i, tr ->
            if (i > 0) sb.append(",")
            sb.append("{\"w\":${tr.week},\"s\":${tr.season},\"p\":\"${esc(tr.playerName)}\",")
            sb.append("\"f\":\"${esc(tr.fromTeam)}\",\"t\":\"${esc(tr.toTeam)}\",\"fee\":${tr.fee}}")
        }
        sb.append("],\n")

        sb.append("\"scorers\":{")
        var f4 = true
        for ((lg, map) in topScorers) {
            if (!f4) sb.append(",")
            f4 = false
            sb.append("\"${esc(lg)}\":{")
            var f5 = true
            for ((pn, cnt) in map) {
                if (!f5) sb.append(",")
                f5 = false
                sb.append("\"${esc(pn)}\":$cnt")
            }
            sb.append("}")
        }
        sb.append("}\n")

        sb.append("}\n")
        val targetFile = Gdx.files.local(path)
        val tempFile = Gdx.files.local("$path.tmp")
        tempFile.writeString(sb.toString(), false, "UTF-8")
        tempFile.moveTo(targetFile)
        Gdx.app?.log("Save", "Saved $path")
        true
    } catch (e: Exception) {
        Gdx.app?.log("Save", "save err: ${e.message}")
        false
    }
}

fun loadMasterLeagueFromFile(path: String = "ml_save.json"): MasterLeagueState? {
    // Clear global loans first so stale loans don't leak across ML sessions
    globalLoans.clear()

    return try {
        val f = Gdx.files.local(path)
        if (!f.exists()) return null
        val root = JsonReader().parse(f)

        val pShort = root.getString("playerTeamShort", "")
        val pName = root.getString("playerTeamName", "")

        val team = Db.allTeams().firstOrNull { it.short.equals(pShort, true) }
            ?: Db.allTeams().firstOrNull { it.name == pName }
            ?: return null

        val world = Db.createMasterWorld(team) ?: return null

        world.budget = root.getInt("budget", world.budget)
        world.wageBudget = root.getInt("wageBudget", world.wageBudget)
        world.seasonNumber = root.getInt("seasonNumber", 1)
        world.currentWeek = root.getInt("currentWeek", 0)

        val leaguesNode = root.get("leagues")
        if (leaguesNode != null) {
            for ((lgName, ls) in world.allLeagues) {
                val lgNode = leaguesNode.get(lgName) ?: continue
                ls.currentRound = lgNode.getInt("currentRound", 0)
                val standingsArr = lgNode.get("standings")
                if (standingsArr != null && standingsArr.isArray) {
                    var i = 0
                    for (rowNode in standingsArr) {
                        if (i >= ls.standings.size) break
                        val r = ls.standings[i]
                        r.played = rowNode.getInt("played", 0)
                        r.won = rowNode.getInt("won", 0)
                        r.drawn = rowNode.getInt("drawn", 0)
                        r.lost = rowNode.getInt("lost", 0)
                        r.gf = rowNode.getInt("gf", 0)
                        r.ga = rowNode.getInt("ga", 0)
                        i++
                    }
                }
            }
        }

        val rostersNode = root.get("rosters")
        if (rostersNode != null) {
            val rosterMap = mutableMapOf<String, Team>()
            for ((_, ls) in world.allLeagues) for (t in ls.teams) rosterMap[t.name] = t
            rosterMap[world.playerTeam.name] = world.playerTeam

            for ((tn, t) in rosterMap) {
                val playersArr = rostersNode.get(tn) ?: continue
                if (!playersArr.isArray) continue
                val newPlayers = mutableListOf<Player>()
                for (pNode in playersArr) {
                    val n = pNode.getString("n", "")
                    if (n.isEmpty()) continue
                    val pos = pNode.getString("p", "CM")
                    val rating = pNode.getInt("r", 75)
                    val num = pNode.getInt("#", 1)
                    val age = pNode.getInt("a", 25)
                    newPlayers.add(Player(n, pos, rating, num, age = age, form = 0))
                }
                if (newPlayers.isNotEmpty()) {
                    t.players.clear()
                    t.players.addAll(newPlayers)
                }
            }
        }

        val contractsNode = root.get("contracts")
        if (contractsNode != null) {
            world.contractYears.clear()
            for (entry in contractsNode) {
                world.contractYears[entry.name] = entry.asInt()
            }
        }

        world.customAskingPrices.clear()
        val askingNode = root.get("customAskingPrices")
        if (askingNode != null) {
            for (entry in askingNode) {
                val key = entry.name
                val price = entry.asLong()
                if (!key.isNullOrBlank() && price > 0L) {
                    world.customAskingPrices[key] = price
                }
            }
        }

        world.listedPlayers.clear()
        val listedArr = root.get("listedPlayers")
        if (listedArr != null && listedArr.isArray) {
            for (item in listedArr) {
                val key = item.asString()
                if (!key.isNullOrBlank()) world.listedPlayers.add(key)
            }
        }

        world.freeAgents.clear()
        val squadNames = world.playerTeam.players.mapTo(hashSetOf()) { it.name }
        val freeAgentsArr = root.get("freeAgents")
        if (freeAgentsArr != null && freeAgentsArr.isArray) {
            for (pNode in freeAgentsArr) {
                val n = pNode.getString("n", "")
                if (n.isEmpty() || n in squadNames) continue
                val pos = pNode.getString("p", "CM")
                val rating = pNode.getInt("r", 75)
                val num = pNode.getInt("#", 1)
                val age = pNode.getInt("a", 25)
                world.freeAgents.add(Player(n, pos, rating, num, age = age, form = 0))
            }
        }

        val loansArr = root.get("loans")
        if (loansArr != null && loansArr.isArray) {
            for (ln in loansArr) {
                globalLoans.add(LoanRecord(
                    playerName = ln.getString("pn", ""),
                    fromTeamName = ln.getString("from", ""),
                    toTeamName = ln.getString("to", ""),
                    startSeason = ln.getInt("start", 1),
                    returnSeason = ln.getInt("ret", 2)
                ))
            }
        }

        world.news.clear()
        val newsArr = root.get("news")
        if (newsArr != null && newsArr.isArray) {
            for (n in newsArr) {
                world.news.add(NewsItem(
                    n.getInt("w", 0), n.getInt("s", 1),
                    n.getString("c", "result"), n.getString("h", ""), n.getString("b", "")
                ))
            }
        }

        world.transferLog.clear()
        val trArr = root.get("transfers")
        if (trArr != null && trArr.isArray) {
            for (tr in trArr) {
                world.transferLog.add(TransferRecord(
                    tr.getInt("w", 0), tr.getInt("s", 1),
                    tr.getString("p", ""), tr.getString("f", ""), tr.getString("t", ""),
                    tr.getInt("fee", 0)
                ))
            }
        }

        world.topScorers.clear()
        val scorersNode = root.get("scorers")
        if (scorersNode != null) {
            for (leagueEntry in scorersNode) {
                val leagueName = leagueEntry.name
                val map = LinkedHashMap<String, Int>()
                for (playerEntry in leagueEntry) {
                    map[playerEntry.name] = playerEntry.asInt()
                }
                world.topScorers[leagueName] = map
            }
        }

        Gdx.app?.log("Save", "Loaded $path")
        world
    } catch (e: Exception) {
        Gdx.app?.log("Save", "load err: ${e.message}")
        null
    }
}

fun deleteMasterLeagueSave(path: String = "ml_save.json") {
    val f = Gdx.files.local(path)
    if (f.exists()) f.delete()
    globalLoans.clear()
    MasterLeagueExtraStore.clearAll()
}
