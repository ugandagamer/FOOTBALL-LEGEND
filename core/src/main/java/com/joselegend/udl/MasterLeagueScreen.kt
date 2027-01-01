package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class MasterLeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()

    private val backRect = Rectangle()
    private val transfersRect = Rectangle()
    private val squadRect = Rectangle()
    private val boardRect = Rectangle()
    private val teamMgmtRect = Rectangle()
    private val playRect = Rectangle()
    private val simRect = Rectangle()
    private val toastRect = Rectangle()
    private val teamRects = mutableListOf<TeamTileSlot>()
    private val leagueRects = mutableListOf<Pair<Rectangle, String>>()
    private val tabRects = mutableListOf<Pair<Rectangle, Int>>()
    private val chipRects = mutableListOf<Pair<Rectangle, String>>()
    private val betPickRects = mutableListOf<Pair<Rectangle, Triple<LeagueFixtureBetItem, BetOutcome, Long>>>()

    private data class TeamTileSlot(
        val rect: Rectangle,
        val team: Team,
        val badgeCx: Float,
        val badgeCy: Float,
        val badgeR: Float
    )

    private var mode = 0
    private var selectedLeague: String? = null
    private var dashTab = 0
    private var viewLeague: String? = null
    private var betStake: Long = 250_000L

    private var activeToast: OfferToast? = null
    private var lastTotw: TeamOfWeekEntry? = null
    private var lastSeasonRecap: SeasonRecap? = null

    private var downX = 0f; private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 30f
    private val tileH = 80f
    private val tileGap = 12f
    private val cols = 2

    private val tabNames = listOf("MY LEAGUE", "ALL LEAGUES", "RESULTS", "NEWS", "SCORERS", "QUALIFIED", "BETS")

    private data class InfoRow(
        val kind: Int,
        val text1: String,
        val text2: String,
        val color: Color,
        val team: Team? = null
    )

    private object ScreenCalendarBridge {
        private val dates = WeakHashMap<MasterLeagueState, GameDate>()
        private val queues = WeakHashMap<MasterLeagueState, MutableList<MarketNegotiation>>()
        private val sponsors = WeakHashMap<MasterLeagueState, MutableList<SponsorDeal>>()

        fun date(ml: MasterLeagueState): GameDate =
            dates.getOrPut(ml) { GameDate(season = ml.seasonNumber, dayIndex = ml.currentWeek * 7) }

        fun negotiations(ml: MasterLeagueState): MutableList<MarketNegotiation> =
            queues.getOrPut(ml) { mutableListOf() }

        fun sponsors(ml: MasterLeagueState): MutableList<SponsorDeal> =
            sponsors.getOrPut(ml) { mutableListOf() }
    }

    override fun show() {
        scroll.reset()
        pressedKey = null
        downAction = null
        activeToast = null

        if (game.masterLeague == null && game.masterWorld == null) {
            val loaded = loadMasterLeagueFromFile()
            if (loaded != null) {
                game.masterLeague = loaded
                game.masterWorld = loaded
                game.playerTeam = loaded.playerTeam
            }
        }
        if (game.masterLeague == null && game.masterWorld != null) {
            game.masterLeague = game.masterWorld
        }
        val ml = game.masterLeague

        if (ml != null) {
            MasterLeagueLoopHooks.onSessionLoaded(ml)
            MasterLeagueCalendarOps.load(ml)
            syncCommittedLineup(ml)
            mode = 1
            if (dashTab !in 0..6) dashTab = 0
            if (viewLeague == null || ml.allLeagues[viewLeague] == null) {
                viewLeague = ml.userLeagueName
            }

            ensureMarketStateInitialized(ml)

            game.lastResult?.let { res ->
                ml.advanceWeek(res)
                game.lastResult = null
                MasterLeagueCalendarOps.markMatchdayCompleted(ml)

                val pName = ml.playerTeam.name
                val pScore = if (res.homeTeam.name == pName) res.homeScore else res.awayScore
                val oScore = if (res.homeTeam.name == pName) res.awayScore else res.homeScore
                game.career.recordMatch(pScore, oScore)

                val userOutcome = when {
                    pScore > oScore -> BetOutcome.HOME_WIN
                    pScore < oScore -> BetOutcome.AWAY_WIN
                    else -> BetOutcome.DRAW
                }
                val userMatchKey = "${ml.userLeagueName}:R${ml.currentWeek}:${res.homeTeam.name}v${res.awayTeam.name}"
                ManagerBoardOps.settleMatchBets(ml, userMatchKey, userOutcome)
                settleOtherFixtureBets(ml)

                ml.developPlayers()
                ml.simulateAiTransfers()
                simulateAiFreeAgentSignings(ml)
                lastTotw = buildTeamOfWeek(ml)
                MasterLeagueLoopHooks.onSaveAll(ml)
                MasterLeagueCalendarOps.save(ml)

                checkSeasonEnd()
            }

            if (game.masterLeague?.isSeasonComplete() == true) {
                checkSeasonEnd()
            }
        } else {
            mode = 0
            selectedLeague = null
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false; downAction = null; pressedKey = null
                scroll.touchDown(tmp.y)

                activeToast?.let { toast ->
                    if (toastRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "toast:${toast.id}"
                        downAction = {
                            activeToast = null
                            game.setScreen(TransferScreen(game))
                        }
                        return true
                    }
                }

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { handleBack() }
                    return true
                }

                if (mode == 1) {
                    tabRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val idx = it.second
                        pressedKey = "tab:$idx"
                        downAction = {
                            dashTab = idx
                            scroll.reset()
                        }
                        return true
                    }
                    chipRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second
                        pressedKey = "chip:$lg"
                        downAction = {
                            if (lg.startsWith("STAKE:")) {
                                betStake = lg.removePrefix("STAKE:").toLongOrNull() ?: 250_000L
                            } else {
                                viewLeague = lg
                                scroll.reset()
                            }
                        }
                        return true
                    }
                    betPickRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { (_, payload) ->
                        val (item, pick, stake) = payload
                        val key = "bet:${item.matchKey}:${pick.name}"
                        pressedKey = key
                        downAction = {
                            val activeMl = game.masterLeague
                            if (activeMl != null) {
                                val res = ManagerBoardOps.placeBet(
                                    ml = activeMl,
                                    matchKey = item.matchKey,
                                    pool = BetPool.MANAGER_WALLET,
                                    pick = pick,
                                    stake = stake,
                                    homeOverall = item.homeTeam.overall,
                                    awayOverall = item.awayTeam.overall
                                )
                                activeToast = if (res.isSuccess) {
                                    val slipId = res.getOrThrow().id
                                    BoardOpsPersistence.save(activeMl)
                                    OfferToast(
                                        id = slipId,
                                        negotiationId = slipId,
                                        title = "BET PLACED (${pick.name})",
                                        subtitle = "${item.homeTeam.short} vs ${item.awayTeam.short} · $${"%,d".format(stake)}",
                                        remainingSeconds = 4f
                                    )
                                } else {
                                    OfferToast(
                                        id = "ERR",
                                        negotiationId = "",
                                        title = "BET FAILED",
                                        subtitle = res.exceptionOrNull()?.message ?: "Unable to place bet",
                                        remainingSeconds = 3.5f
                                    )
                                }
                            }
                        }
                        return true
                    }
                    if (transfersRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "transfers"
                        downAction = { game.setScreen(TransferScreen(game)) }
                        return true
                    }
                    if (squadRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "squad"
                        downAction = { game.setScreen(SquadScreen(game)) }
                        return true
                    }
                    if (boardRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "board"
                        downAction = { game.setScreen(BoardOpsScreen(game)) }
                        return true
                    }
                    if (teamMgmtRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "team"
                        downAction = { game.setScreen(TeamManagementScreen(game)) }
                        return true
                    }
                    if (playRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "play"
                        downAction = { startNextMatch() }
                        return true
                    }
                    if (simRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "sim"
                        downAction = { advanceNextDay() }
                        return true
                    }
                } else {
                    leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second
                        pressedKey = "lg:$lg"
                        downAction = { selectedLeague = lg; scroll.reset() }
                        return true
                    }
                    teamRects.firstOrNull { it.rect.contains(tmp.x, tmp.y) }?.let {
                        val team = it.team
                        pressedKey = "team:${team.name}"
                        downAction = { startMasterLeague(team) }
                        return true
                    }
                }
                return true
            }

            override fun touchDragged(sx: Int, sy: Int, ptr: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
                }
                return true
            }

            override fun touchUp(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
                return true
            }
        }
    }

    private fun settleOtherFixtureBets(ml: MasterLeagueState) {
        val st = ManagerBoardOps.stateFor(ml)
        val unsettledKeys = st.slips.filter { !it.settled }.map { it.matchKey }.distinct()
        for (key in unsettledKeys) {
            val parts = key.split(":")
            if (parts.size < 3) continue
            val lgName = parts[0]
            val roundNum = parts[1].removePrefix("R").toIntOrNull() ?: continue
            val teamsPart = parts.drop(2).joinToString(":")
            val splitIdx = teamsPart.indexOf("v")
            if (splitIdx <= 0) continue
            val homeName = teamsPart.substring(0, splitIdx)
            val awayName = teamsPart.substring(splitIdx + 1)

            val roundResults = ml.allResults[lgName]?.getOrNull(roundNum - 1) ?: continue
            val matchRes = roundResults.firstOrNull {
                it.homeTeam.name == homeName && it.awayTeam.name == awayName
            } ?: continue

            val outcome = when {
                matchRes.homeScore > matchRes.awayScore -> BetOutcome.HOME_WIN
                matchRes.homeScore < matchRes.awayScore -> BetOutcome.AWAY_WIN
                else -> BetOutcome.DRAW
            }
            ManagerBoardOps.settleMatchBets(ml, key, outcome)
        }
    }

    private fun syncCommittedLineup(ml: MasterLeagueState) {
        val restoredLabel = BestElevenCommitter.restoreOrder(game, ml)
        if (restoredLabel != null) {
            val matched = Db.formationByName(restoredLabel)
                ?: Db.formations.firstOrNull { it.name == restoredLabel }
            if (matched != null) {
                game.playerFormation = matched
            }
        }
    }

    private fun ensureMarketStateInitialized(ml: MasterLeagueState) {
        val askingMap = ml.customAskingPrices
        val freePool = ml.freeAgents

        ml.playerTeam.players.forEach { p ->
            val key = "${ml.playerTeam.name}:${p.number}:${p.name}"
            if (!askingMap.containsKey(key)) {
                val tierPrice = MasterLeagueEconomy.calculatePlayerValue(p.effectiveRating, p.age)
                askingMap[key] = max(tierPrice, 10_000_000L)
            }
        }
        if (freePool.isEmpty()) {
            val candidates = ml.allLeagues.values
                .flatMap { it.teams }
                .filter { it.name != ml.playerTeam.name }
                .flatMap { it.players }
                .filter { it.age >= 31 || it.effectiveRating in 76..92 }
                .distinctBy { it.name }
                .sortedByDescending { it.effectiveRating }
                .take(24)
            freePool.addAll(candidates)
        }
    }

    private fun simulateAiFreeAgentSignings(ml: MasterLeagueState) {
        val freePool = ml.freeAgents
        if (freePool.isEmpty()) return

        val aiTeams = ml.allLeagues.values
            .flatMap { it.teams }
            .filter { it.name != ml.playerTeam.name }
            .shuffled()

        var signings = 0
        val iterator = freePool.iterator()
        while (iterator.hasNext() && signings < 2) {
            val fa = iterator.next()
            val buyer = aiTeams.firstOrNull { team ->
                val gap = fa.effectiveRating - team.overall
                gap <= 6 && team.players.size < 28
            } ?: continue
            if (!buyer.players.any { it.name == fa.name }) {
                buyer.players.add(fa)
                ml.contractYears[fa.name] = 2
                iterator.remove()
                signings++
            }
        }
    }

    private fun buildTeamOfWeek(ml: MasterLeagueState): TeamOfWeekEntry {
        val cal = ScreenCalendarBridge.date(ml)
        val ls = ml.allLeagues[ml.userLeagueName] ?: ml.league
        val xi = ls.teams
            .flatMap { team ->
                team.players.map { p ->
                    PlayerSeasonStat(
                        playerName = p.name,
                        clubName = team.name,
                        position = p.position,
                        rating = p.rating,
                        goals = ml.topScorers[ls.name]?.get(p.name) ?: 0,
                        avgMatchRating = (p.rating / 10f).coerceIn(6.0f, 9.8f)
                    )
                }
            }
            .sortedByDescending { it.rating + it.goals * 3 }
            .take(11)
        val manager = ml.standingsSorted(ls.name).firstOrNull()?.team?.name ?: ml.playerTeam.name
        return TeamOfWeekEntry(
            week = ml.currentWeek,
            dateLabel = cal.format(),
            xi = xi,
            managerOfWeek = "$manager Boss"
        )
    }

    private fun buildSeasonRecap(ml: MasterLeagueState): SeasonRecap {
        val ls = ml.allLeagues[ml.userLeagueName] ?: ml.league
        val sorted = ml.standingsSorted(ls.name)
        val top4 = sorted.take(4).map { it.team.name }
        val scorers = (ml.topScorers[ls.name] ?: emptyMap())
            .entries.sortedByDescending { it.value }.take(20)
            .map { (name, goals) ->
                val team = ls.teams.firstOrNull { t -> t.players.any { it.name == name } }
                val player = team?.players?.firstOrNull { it.name == name }
                PlayerSeasonStat(name, team?.name ?: "", player?.position ?: "FW", player?.rating ?: 75, goals = goals)
            }
        val assists = scorers.map { it.copy(assists = maxOf(1, it.goals / 2)) }
        val clubOfSeason = sorted.firstOrNull()?.team?.name ?: ml.playerTeam.name
        val bestSigning = ml.transferLog.lastOrNull()?.playerName ?: "N/A"
        val flopPlayer = sorted.lastOrNull()?.team?.players?.firstOrNull()?.name ?: "N/A"
        return SeasonRecap(
            season = ml.seasonNumber,
            leagueName = ls.name,
            top4 = top4,
            top20Scorers = scorers,
            top20Assists = assists,
            clubOfSeason = clubOfSeason,
            teamOfSeason = scorers.take(11),
            bestSigning = bestSigning,
            flopPlayer = flopPlayer
        )
    }

    private fun handleBack() {
        when {
            mode == 1 -> {
                game.masterLeague?.let {
                    MasterLeagueLoopHooks.onSaveAll(it)
                    MasterLeagueCalendarOps.save(it)
                }
                game.setScreen(MenuScreen(game))
            }
            selectedLeague != null -> { selectedLeague = null; scroll.reset() }
            else -> game.setScreen(MenuScreen(game))
        }
    }

    private fun startMasterLeague(team: Team) {
        val world = Db.createMasterWorld(team) ?: return
        val tieredBudget = MasterLeagueEconomy.startingBudgetFor(team.name, team.overall)
        world.budget = tieredBudget.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        game.masterLeague = world
        game.masterWorld = world
        game.playerTeam = world.playerTeam
        game.playerFormation = game.playerFormation ?: Db.formations.firstOrNull()
        game.playerSquad = null
        game.matchContext = MatchContext.MASTER_LEAGUE
        ensureMarketStateInitialized(world)
        mode = 1
        dashTab = 0
        selectedLeague = null
        viewLeague = world.league.name
        scroll.reset()
        MasterLeagueLoopHooks.onSaveAll(world)
        MasterLeagueCalendarOps.save(world)
    }

    private fun checkSeasonEnd() {
        val ml = game.masterLeague ?: return
        if (!ml.isSeasonComplete()) return

        lastSeasonRecap = buildSeasonRecap(ml)
        val sorted = ml.standingsSorted(ml.league.name)
        sorted.forEachIndexed { idx, row ->
            val prize = MasterLeagueEconomy.seasonPrizeMoney(idx + 1, sorted.size)
            if (row.teamIdx == ml.league.playerTeamIdx) {
                ml.budget = (ml.budget.toLong() + prize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                if (idx == 0) game.career.leagueTitles++
            }
        }

        val newWorld = ml.rolloverSeason() ?: return
        game.masterLeague = newWorld
        game.masterWorld = newWorld
        game.playerTeam = newWorld.playerTeam
        syncCommittedLineup(newWorld)
        viewLeague = newWorld.league.name
        dashTab = 0
        scroll.reset()
        MasterLeagueLoopHooks.onSaveAll(newWorld)
        MasterLeagueCalendarOps.save(newWorld)
    }

    private fun startNextMatch() {
        val ml = game.masterLeague ?: return
        val ls = ml.allLeagues[ml.userLeagueName] ?: ml.league
        val pair = ls.playerFixture() ?: return
        val playerIdx = ls.playerTeamIdx
        val oppIdx = if (pair.first == playerIdx) pair.second else pair.first

        val activeForm = game.playerFormation ?: Db.formations.first()
        game.playerFormation = activeForm
        BestElevenCommitter.commit(game, ml, activeForm.name, saveToDisk = false)

        game.playerTeam = ml.playerTeam
        game.opponentTeam = ls.teams[oppIdx]
        game.matchContext = MatchContext.MASTER_LEAGUE

        game.setScreen(LineupScreen(game))
    }

    private fun advanceNextDay() {
        val ml = game.masterLeague ?: return
        ensureMarketStateInitialized(ml)

        val cal = ScreenCalendarBridge.date(ml)
        val queue = ScreenCalendarBridge.negotiations(ml)
        val activeSponsors = ScreenCalendarBridge.sponsors(ml).filter { it.active }.take(5)

        cal.dayIndex += 1

        var sponsorIncome = 0L
        for (deal in activeSponsors) {
            when (deal.frequency) {
                SponsorFrequency.DAILY -> sponsorIncome += deal.payout
                SponsorFrequency.WEEKLY -> if (cal.dayIndex % 7 == 0) sponsorIncome += deal.payout
                SponsorFrequency.SEASONAL -> Unit
            }
        }
        if (sponsorIncome > 0L) {
            ml.budget = (ml.budget.toLong() + sponsorIncome).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

        processDailyNegotiations(
            date = cal,
            queue = queue,
            playerClubName = ml.playerTeam.name,
            playerRatingLookup = { name ->
                ml.allLeagues.values.asSequence()
                    .flatMap { it.teams.asSequence() }
                    .flatMap { it.players.asSequence() }
                    .firstOrNull { it.name == name }?.rating ?: 75
            },
            onToast = { toast -> activeToast = toast }
        )

        val resolvedNegs = MasterLeagueCalendarOps.advanceDay(ml)
        game.playerTeam = ml.playerTeam
        game.masterWorld = ml

        if (resolvedNegs.isNotEmpty()) {
            val latest = resolvedNegs.last()
            activeToast = OfferToast(
                id = latest.id,
                negotiationId = latest.id,
                title = "TRANSFER ${latest.status.name}",
                subtitle = latest.resolutionNote.ifBlank { latest.playerName },
                remainingSeconds = 5f
            )
        }

        MasterLeagueLoopHooks.onSaveAll(ml)
        MasterLeagueCalendarOps.save(ml)
        scroll.reset()
    }

    private fun zoneColor(rank: Int, total: Int): Color = when {
        rank <= 4 -> Color(0.28f, 0.62f, 1f, 1f)
        rank == 5 -> Color(1f, 0.55f, 0.15f, 1f)
        rank == 6 -> Color(0.35f, 0.85f, 0.45f, 1f)
        rank > total - 3 -> Color(0.9f, 0.25f, 0.25f, 1f)
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun medalColor(rank: Int): Color = when (rank) {
        1 -> Color(1f, 0.84f, 0.25f, 1f)
        2 -> Color(0.85f, 0.88f, 0.92f, 1f)
        3 -> Color(0.82f, 0.58f, 0.36f, 1f)
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    private fun windowColor(ml: MasterLeagueState): Color = when (ml.currentWindow) {
        TransferWindow.SUMMER -> Color(0.35f, 0.85f, 0.45f, 1f)
        TransferWindow.WINTER -> Color(0.28f, 0.62f, 1f, 1f)
        TransferWindow.CLOSED -> Color(0.9f, 0.35f, 0.35f, 1f)
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        toastRect.set(0f, 0f, 0f, 0f)
        activeToast?.let { toast ->
            toast.remainingSeconds -= delta
            if (toast.remainingSeconds <= 0f) activeToast = null
        }

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "master_league.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.58f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("master_league.png") != null
        val ml = game.masterLeague
        val isMatchday = ml != null && MasterLeagueCalendarOps.isMatchday(ml)
        val lgName = selectedLeague
        val selectedLeagueTeams = if (mode == 0 && lgName != null) {
            Db.leagueTeams(lgName, Int.MAX_VALUE)
        } else emptyList()

        val tabsY = h - headerH - 10f - 44f
        val tabsH = 44f
        val infoY = tabsY - 12f - 58f
        val infoH = 58f
        val posY = infoY - 12f - 42f
        val posH = 42f
        val contentTop = if (dashTab == 0) posY - 10f else infoY - 12f
        val contentBottom = 200f
        val fixtureY = 128f
        val fixtureH = 56f
        val btnY = 42f
        val btnH = 70f

        val cardGap = 12f
        val cardW = ((w - margin * 2f - cardGap * 3f) / 4f).coerceAtLeast(100f)
        val budgetCardX = margin
        val wageCardX = budgetCardX + cardW + cardGap
        val seasonCardX = wageCardX + cardW + cardGap
        val windowCardX = seasonCardX + cardW + cardGap

        val tabGap = 6f
        val tabW = (w - margin * 2f - tabGap * (tabNames.size - 1)) / tabNames.size

        val activeLeague = (viewLeague ?: ml?.userLeagueName ?: "Premier League").let {
            if (ml?.allLeagues?.containsKey(it) == true) it else ml?.userLeagueName ?: it
        }

        var contentH = 0f
        var visibleH = 1f
        var trackBottom = contentBottom
        var trackTop = contentBottom
        var showScroll = false

        val tableHeaderH = 24f
        val standRowH = 32f
        val chipH = 32f
        val newsItemH = 70f
        val newsStep = 76f
        val betRowH = 58f

        if (mode == 1 && ml != null) {
            when (dashTab) {
                0 -> {
                    val ls = ml.allLeagues[ml.userLeagueName] ?: ml.league
                    val sorted = ml.standingsSorted(ls.name)
                    val rowsTop = contentTop - tableHeaderH
                    contentH = sorted.size * standRowH
                    visibleH = (rowsTop - contentBottom).coerceAtLeast(1f)
                    trackTop = rowsTop
                    trackBottom = contentBottom
                }
                1 -> {
                    val ls = ml.allLeagues[activeLeague] ?: ml.league
                    val sorted = ml.standingsSorted(ls.name)
                    val rowsTop = contentTop - chipH - 8f - tableHeaderH
                    contentH = sorted.size * standRowH
                    visibleH = (rowsTop - contentBottom).coerceAtLeast(1f)
                    trackTop = rowsTop
                    trackBottom = contentBottom
                }
                2 -> {
                    val rounds = ml.allResults[activeLeague] ?: emptyList()
                    val listTop = contentTop - chipH - 8f
                    var ch = 0f
                    for (r in rounds) ch += 26f + r.size * 28f + 10f
                    contentH = ch
                    visibleH = (listTop - contentBottom).coerceAtLeast(1f)
                    trackTop = listTop
                    trackBottom = contentBottom
                }
                3 -> {
                    contentH = ml.news.size * newsStep
                    visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                    trackTop = contentTop
                    trackBottom = contentBottom
                }
                4 -> {
                    val list = (ml.topScorers[activeLeague] ?: emptyMap()).entries.sortedByDescending { it.value }
                    val listTop = contentTop - chipH - 8f
                    contentH = list.size * 32f
                    visibleH = (listTop - contentBottom).coerceAtLeast(1f)
                    trackTop = listTop
                    trackBottom = contentBottom
                }
                5 -> {
                    val rows = buildQualifiedRows(ml)
                    var ch = 0f
                    for (row in rows) ch += if (row.kind == 1) 44f else if (row.kind == 0) 28f else 24f
                    contentH = ch
                    visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                    trackTop = contentTop
                    trackBottom = contentBottom
                }
                6 -> {
                    val fixtures = MasterLeagueCalendarOps.bettableFixtures(ml)
                    val listTop = contentTop - chipH - 8f
                    contentH = fixtures.size * (betRowH + 8f)
                    visibleH = (listTop - contentBottom).coerceAtLeast(1f)
                    trackTop = listTop
                    trackBottom = contentBottom
                }
            }
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            showScroll = scroll.maxOffset > 0f
        } else if (mode == 0 && lgName == null) {
            val listTop = h - headerH - 20f
            val leaguesCount = Db.clubLeagues.size
            contentH = if (leaguesCount > 0) leaguesCount * 76f + (leaguesCount - 1) * 12f else 0f
            visibleH = (listTop - 20f).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = 20f
            trackTop = listTop
            showScroll = scroll.maxOffset > 0f
        } else if (mode == 0 && lgName != null) {
            val listTop = h - headerH - 20f
            val teamsCount = selectedLeagueTeams.size
            val rows = (teamsCount + cols - 1) / cols
            contentH = if (rows > 0) rows * tileH + (rows - 1) * tileGap else 0f
            visibleH = (listTop - 20f).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = 20f
            trackTop = listTop
            showScroll = scroll.maxOffset > 0f
        } else {
            scroll.maxOffset = 0f
            scroll.offset = 0f
        }

        leagueRects.clear()
        teamRects.clear()
        tabRects.clear()
        chipRects.clear()
        betPickRects.clear()
        playRect.set(0f, 0f, 0f, 0f)
        simRect.set(0f, 0f, 0f, 0f)
        transfersRect.set(0f, 0f, 0f, 0f)
        squadRect.set(0f, 0f, 0f, 0f)
        boardRect.set(0f, 0f, 0f, 0f)
        teamMgmtRect.set(0f, 0f, 0f, 0f)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        val backPressed = pressedKey == "back"
        val transferPressed = pressedKey == "transfers"
        val squadPressed = pressedKey == "squad"
        val boardPressed = pressedKey == "board"
        val teamPressed = pressedKey == "team"
        val playPressed = pressedKey == "play"
        val simPressed = pressedKey == "sim"
        val backYOff = if (backPressed) -2f else 0f
        val tYOff = if (transferPressed) -2f else 0f
        val sqYOff = if (squadPressed) -2f else 0f
        val bYOff = if (boardPressed) -2f else 0f
        val tmYOff = if (teamPressed) -2f else 0f
        val pYOff = if (playPressed) -2f else 0f
        val sYOff = if (simPressed) -2f else 0f

        val btnGap = 10f
        val tBtnW = 136f
        val btn1X = margin
        val btn2X = btn1X + tBtnW + btnGap
        val btn3X = btn2X + tBtnW + btnGap
        val btn4X = btn3X + tBtnW + btnGap
        val actionX = btn4X + tBtnW + btnGap
        val actionTotalW = (w - margin - actionX).coerceAtLeast(160f)
        val mlFixture = if (mode == 1 && ml != null) ml.userFixture() else null

        val headerCrestCx = w - 44f
        val headerCrestCy = h - headerH / 2f
        val hasHeaderBadgePng = ml != null && ScreenArt.getTeamBadge(ml.playerTeam.name, ml.playerTeam.short) != null

        val fixCy = fixtureY + 15f
        val leftCrestX = margin + 26f
        val rightCrestX = w - margin - 26f
        val fixHomeTeam = mlFixture?.first
        val fixAwayTeam = mlFixture?.second
        val hasFixHomePng = fixHomeTeam != null && ScreenArt.getTeamBadge(fixHomeTeam.name, fixHomeTeam.short) != null
        val hasFixAwayPng = fixAwayTeam != null && ScreenArt.getTeamBadge(fixAwayTeam.name, fixAwayTeam.short) != null

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)
        }

        if (mode == 0 && lgName == null) {
            var y = h - headerH - 20f - 76f + scroll.offset
            Db.clubLeagues.forEach { lg ->
                val rect = Rectangle(margin, y, w - margin * 2f, 76f)
                if (rect.y + rect.height > 20f && rect.y < h - headerH) {
                    leagueRects.add(rect to lg)
                    val isPressed = pressedKey == "lg:$lg"
                    val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                    Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f, if (isPressed) 0.14f else 0.32f)
                    Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f, bg, Palette.BORDER, 2f)
                    Ui.roundedRectFilled(game.shapes, rect.x + 6f, rect.y + 12f, 8f, rect.height - 24f, 4f, Palette.ACCENT_GOLD)
                }
                y -= 88f
            }
        } else if (mode == 0 && lgName != null) {
            val listTop = h - headerH - 20f
            val tileW = (w - margin * 2f - tileGap * (cols - 1)) / cols
            selectedLeagueTeams.forEachIndexed { i, team ->
                val row = i / cols
                val col = i % cols
                val x = margin + col * (tileW + tileGap)
                val y = listTop - tileH - row * (tileH + tileGap) + scroll.offset
                if (y + tileH > 20f && y < listTop) {
                    val badgeR = 18f
                    val badgeCx = x + 36f
                    val badgeCy = y + tileH / 2f
                    teamRects.add(TeamTileSlot(Rectangle(x, y, tileW, tileH), team, badgeCx, badgeCy, badgeR))
                    val isPressed = pressedKey == "team:${team.name}"
                    val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                    Ui.shadow(game.shapes, x, y, tileW, tileH, 12f, if (isPressed) 0.14f else 0.30f)
                    Ui.roundedRectBordered(game.shapes, x, y, tileW, tileH, 12f, bg, Palette.BORDER, 2f)
                    Ui.roundedRectFilled(game.shapes, x + 6f, y + 10f, 8f, tileH - 20f, 4f, team.primary)
                    if (ScreenArt.getTeamBadge(team.name, team.short) == null) {
                        Ui.roundedRectFilled(game.shapes, badgeCx - 5f, y + 16f, 8f, tileH - 32f, 4f, team.primary)
                    }
                    val bx = x + tileW - 14f - 60f
                    val by = y + (tileH - 40f) / 2f
                    Ui.roundedRectFilled(game.shapes, bx, by, 60f, 40f, 10f, ratingTier(team.overall))
                }
            }
        } else if (mode == 1 && ml != null) {
            tabNames.forEachIndexed { i, _ ->
                val x = margin + i * (tabW + tabGap)
                val rect = Rectangle(x, tabsY, tabW, tabsH)
                tabRects.add(rect to i)
                val sel = i == dashTab
                val isPressed = pressedKey == "tab:$i"
                val bg = when {
                    sel && isPressed -> Color(0.18f, 0.48f, 0.82f, 1f)
                    sel -> Color(0.24f, 0.60f, 0.98f, 1f)
                    isPressed -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                    else -> Palette.SURFACE
                }
                val border = if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
                Ui.roundedRectBordered(game.shapes, x, tabsY, tabW, tabsH, 10f, bg, border, 2f)
                if (sel) Ui.roundedRectFilled(game.shapes, x + 10f, tabsY - 3f, tabW - 20f, 3f, 1.5f, Palette.ACCENT_GOLD)
            }

            Ui.shadow(game.shapes, budgetCardX, infoY, cardW, infoH, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, budgetCardX, infoY, cardW, infoH, 12f, Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, budgetCardX + 6f, infoY + 10f, 6f, infoH - 20f, 3f, Palette.ACCENT_GOLD)

            Ui.shadow(game.shapes, wageCardX, infoY, cardW, infoH, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, wageCardX, infoY, cardW, infoH, 12f, Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, wageCardX + 6f, infoY + 10f, 6f, infoH - 20f, 3f, Color(0.3f, 0.85f, 0.55f, 1f))

            Ui.shadow(game.shapes, seasonCardX, infoY, cardW, infoH, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, seasonCardX, infoY, cardW, infoH, 12f, Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, seasonCardX + 6f, infoY + 10f, 6f, infoH - 20f, 3f, Color(0.3f, 0.62f, 1f, 1f))

            Ui.shadow(game.shapes, windowCardX, infoY, cardW, infoH, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, windowCardX, infoY, cardW, infoH, 12f, Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, windowCardX + 6f, infoY + 10f, 6f, infoH - 20f, 3f, windowColor(ml))

            if (dashTab == 0) {
                val ls = ml.allLeagues[ml.userLeagueName] ?: ml.league
                val pRow = ml.standingsSorted(ls.name).firstOrNull { it.teamIdx == ls.playerTeamIdx }
                if (pRow != null) {
                    Ui.shadow(game.shapes, margin, posY, w - margin * 2f, posH, 12f, 0.28f)
                    Ui.roundedRectBordered(game.shapes, margin, posY, w - margin * 2f, posH, 12f,
                        Color(0.14f, 0.20f, 0.34f, 1f), Palette.ACCENT_GOLD, 2f)
                    Ui.roundedRectFilled(game.shapes, margin + 6f, posY + 8f, 6f, posH - 16f, 3f, Palette.ACCENT_GOLD)
                }
            }

            when (dashTab) {
                0 -> drawStandingsShapes(ml, ml.userLeagueName, w, contentTop, contentBottom, tableHeaderH, standRowH)
                1 -> {
                    drawChipsShapes(ml, activeLeague, w, contentTop - chipH, chipH)
                    drawStandingsShapes(ml, activeLeague, w, contentTop - chipH - 8f, contentBottom, tableHeaderH, standRowH)
                }
                2 -> {
                    drawChipsShapes(ml, activeLeague, w, contentTop - chipH, chipH)
                    drawResultsShapes(ml, activeLeague, w, contentTop - chipH - 8f, contentBottom)
                }
                3 -> drawNewsShapes(ml, w, contentTop, contentBottom, newsItemH, newsStep)
                4 -> {
                    drawChipsShapes(ml, activeLeague, w, contentTop - chipH, chipH)
                    drawScorersShapes(ml, activeLeague, w, contentTop - chipH - 8f, contentBottom)
                }
                5 -> drawQualifiedShapes(ml, w, contentTop, contentBottom)
                6 -> {
                    drawStakeChipsShapes(w, contentTop - chipH, chipH)
                    drawFixtureBetsShapes(ml, w, contentTop - chipH - 8f, contentBottom, betRowH)
                }
            }

            if (mlFixture != null && fixHomeTeam != null && fixAwayTeam != null) {
                Ui.shadow(game.shapes, margin, fixtureY, w - margin * 2f, fixtureH, 12f, 0.30f)
                Ui.roundedRectBordered(game.shapes, margin, fixtureY, w - margin * 2f, fixtureH, 12f, Palette.SURFACE, Palette.BORDER, 2f)
                Ui.roundedRectFilled(game.shapes, margin + 3f, fixtureY + 8f, 4f, fixtureH - 16f, 2f, Palette.ACCENT_GOLD)

                val pillW = 460f
                val pillH = 18f
                val pillX = w / 2f - pillW / 2f
                val pillY = fixtureY + fixtureH - pillH - 3f
                Ui.roundedRectFilled(game.shapes, pillX, pillY, pillW, pillH, 6f, Color(0.04f, 0.07f, 0.13f, 0.85f))

                if (!hasFixHomePng) {
                    game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                    game.shapes.circle(leftCrestX, fixCy, 18f, 22)
                    game.shapes.color = fixHomeTeam.primary
                    game.shapes.circle(leftCrestX, fixCy, 16f, 22)
                }

                if (!hasFixAwayPng) {
                    game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                    game.shapes.circle(rightCrestX, fixCy, 18f, 22)
                    game.shapes.color = fixAwayTeam.primary
                    game.shapes.circle(rightCrestX, fixCy, 16f, 22)
                }
            }

            transfersRect.set(btn1X, btnY, tBtnW, btnH)
            squadRect.set(btn2X, btnY, tBtnW, btnH)
            boardRect.set(btn3X, btnY, tBtnW, btnH)
            teamMgmtRect.set(btn4X, btnY, tBtnW, btnH)

            if (mlFixture != null) {
                if (isMatchday) {
                    playRect.set(actionX, btnY, actionTotalW, btnH)
                    simRect.set(0f, 0f, 0f, 0f)
                } else {
                    playRect.set(0f, 0f, 0f, 0f)
                    simRect.set(actionX, btnY, actionTotalW, btnH)
                }
            }

            val tBg = if (transferPressed) Color(0.14f, 0.42f, 0.42f, 1f) else Color(0.20f, 0.55f, 0.55f, 1f)
            Ui.roundedRectBordered(game.shapes, transfersRect.x, transfersRect.y + tYOff, transfersRect.width, transfersRect.height, 12f, tBg, Color(0.5f, 0.85f, 0.85f, 0.4f), 2f)

            val sqBg = if (squadPressed) Color(0.30f, 0.24f, 0.14f, 1f) else Color(0.42f, 0.34f, 0.20f, 1f)
            Ui.roundedRectBordered(game.shapes, squadRect.x, squadRect.y + sqYOff, squadRect.width, squadRect.height, 12f, sqBg, Color(0.9f, 0.75f, 0.4f, 0.4f), 2f)

            val bBg = if (boardPressed) Color(0.36f, 0.28f, 0.08f, 1f) else Color(0.52f, 0.40f, 0.12f, 1f)
            Ui.roundedRectBordered(game.shapes, boardRect.x, boardRect.y + bYOff, boardRect.width, boardRect.height, 12f, bBg, Palette.ACCENT_GOLD, 2f)

            val tmBg = if (teamPressed) Color(0.14f, 0.24f, 0.42f, 1f) else Color(0.20f, 0.34f, 0.58f, 1f)
            Ui.roundedRectBordered(game.shapes, teamMgmtRect.x, teamMgmtRect.y + tmYOff, teamMgmtRect.width, teamMgmtRect.height, 12f, tmBg, Color(0.45f, 0.62f, 0.85f, 0.4f), 2f)

            if (mlFixture != null) {
                if (isMatchday) {
                    val pBg = if (playPressed) Color(0.16f, 0.56f, 0.24f, 1f) else Color(0.22f, 0.72f, 0.30f, 1f)
                    Ui.roundedRectBordered(game.shapes, playRect.x, playRect.y + pYOff, playRect.width, playRect.height, 12f, pBg, Color(0.5f, 0.95f, 0.55f, 0.4f), 2f)
                } else {
                    val sBg = if (simPressed) Color(0.40f, 0.30f, 0.10f, 1f) else Color(0.55f, 0.42f, 0.14f, 1f)
                    Ui.roundedRectBordered(game.shapes, simRect.x, simRect.y + sYOff, simRect.width, simRect.height, 12f, sBg, Palette.ACCENT_GOLD, 2f)
                }
            }
        }

        if (showScroll) {
            val trackX = w - 12f; val trackW = 5f
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = trackTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            Ui.roundedRectFilled(game.shapes, trackX, trackBottom, trackW, trackH, trackW / 2f, Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f, Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff, backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        if (mode == 1 && ml != null) {
            if (!hasHeaderBadgePng) {
                game.shapes.color = Color(1f, 1f, 1f, 0.25f)
                game.shapes.circle(headerCrestCx, headerCrestCy, 24f, 26)
                game.shapes.color = ml.playerTeam.primary
                game.shapes.circle(headerCrestCx, headerCrestCy, 21f, 26)
            }

            activeToast?.let { toast ->
                val toastW = 410f
                val toastH = 62f
                val toastX = w - margin - toastW
                val toastY = h - headerH - toastH - 12f
                toastRect.set(toastX, toastY, toastW, toastH)

                val isToastPressed = pressedKey == "toast:${toast.id}"
                val bg = if (isToastPressed) Color(0.14f, 0.24f, 0.36f, 0.96f) else Color(0.09f, 0.16f, 0.27f, 0.95f)
                Ui.shadow(game.shapes, toastX, toastY, toastW, toastH, 12f, 0.35f)
                Ui.roundedRectBordered(game.shapes, toastX, toastY, toastW, toastH, 12f, bg, Palette.ACCENT_GOLD, 2f)
                Ui.roundedRectFilled(game.shapes, toastX + 6f, toastY + 10f, 6f, toastH - 20f, 3f, Palette.ACCENT_GOLD)
            }
        }

        game.shapes.end()

        // ============ BADGES + TEXT ============
        var drewHeaderBadgePng = false
        var drewFixHomePng = false
        var drewFixAwayPng = false
        val drewTileBadge = BooleanArray(teamRects.size)

        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (mode == 0 && lgName == null) {
            leagueRects.forEach { (rect, lg) ->
                drawLeft(lg, rect.x + 28f, rect.y + rect.height / 2f, 1.35f, Palette.TEXT_PRIMARY)
                drawRight(">>", rect.x + rect.width - 20f, rect.y + rect.height / 2f, 1.4f, Color(1f, 1f, 1f, 0.5f))
            }
        } else if (mode == 0 && lgName != null) {
            teamRects.forEachIndexed { idx, slot ->
                drewTileBadge[idx] = ScreenArt.drawTeamBadge(
                    batch = game.batch,
                    teamName = slot.team.name,
                    cx = slot.badgeCx,
                    cy = slot.badgeCy,
                    r = slot.badgeR,
                    shortCode = slot.team.short
                )
            }
            teamRects.forEachIndexed { idx, slot ->
                val rect = slot.rect
                val team = slot.team
                val textX = if (drewTileBadge[idx]) rect.x + 62f else rect.x + 22f
                drawLeft(fitText(team.name, rect.width - (textX - rect.x) - 86f, 1.05f), textX, rect.y + rect.height - 26f, 1.05f, Palette.TEXT_PRIMARY)
                drawLeft("ATK ${team.attack}  MID ${team.midfield}  DEF ${team.defense}", textX, rect.y + 26f, 0.72f, Palette.TEXT_MUTED)
                val bx = rect.x + rect.width - 14f - 60f
                drawCentered("${team.overall}", bx + 30f, rect.y + rect.height / 2f, 1.1f, Color(0.08f, 0.10f, 0.14f, 1f))
            }
        } else if (mode == 1 && ml != null) {
            val boardSt = ManagerBoardOps.stateFor(ml)
            val pendingNegs = MasterLeagueCalendarOps.stateFor(ml).negotiations.count { it.status == CalendarNegStatus.PENDING }

            tabRects.forEach { (rect, idx) ->
                drawCentered(fitText(tabNames[idx], rect.width - 10f, 0.78f), rect.x + rect.width / 2f, rect.y + rect.height / 2f, 0.78f, Palette.TEXT_PRIMARY)
            }

            drawLeft("BUDGET", budgetCardX + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
            drawLeft("$${"%,d".format(ml.budget)}", budgetCardX + 22f, infoY + 18f, 0.95f, Palette.TEXT_PRIMARY)

            drawLeft("WALLET", wageCardX + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
            drawLeft("$${"%,d".format(boardSt.managerWallet)}", wageCardX + 22f, infoY + 18f, 0.88f, Color(0.3f, 0.85f, 0.55f, 1f))

            drawLeft("CALENDAR", seasonCardX + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
            drawLeft(
                fitText(MasterLeagueCalendarOps.calendarLabel(ml), cardW - 36f, 0.76f),
                seasonCardX + 22f, infoY + 18f, 0.76f, Palette.TEXT_PRIMARY
            )

            drawLeft("NEGOTIATIONS", windowCardX + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
            val negText = if (pendingNegs > 0) "$pendingNegs PENDING" else ml.currentWindow.label
            drawLeft(fitText(negText, cardW - 40f, 0.84f), windowCardX + 22f, infoY + 18f, 0.84f, windowColor(ml))

            if (dashTab == 0) {
                val ls = ml.allLeagues[ml.userLeagueName] ?: ml.league
                val sorted = ml.standingsSorted(ls.name)
                val pIdx = sorted.indexOfFirst { it.teamIdx == ls.playerTeamIdx }
                val pRow = sorted.getOrNull(pIdx)
                if (pRow != null) {
                    val pRank = pIdx + 1
                    drawLeft("LEAGUE POSITION", margin + 22f, posY + posH - 12f, 0.70f, Palette.TEXT_MUTED)
                    drawLeft("#$pRank", margin + 22f, posY + 10f, 1.30f, Palette.ACCENT_GOLD)
                    val gdStr = if (pRow.gd >= 0) "+${pRow.gd}" else "${pRow.gd}"
                    val totwTag = lastTotw?.let { "  ·  TOTW: ${it.xi.firstOrNull()?.playerName ?: ""}" } ?: ""
                    drawRight("${pRow.points} PTS  ·  GD $gdStr$totwTag", w - margin - 20f, posY + posH / 2f, 0.85f, Palette.TEXT_PRIMARY)
                }
            }

            when (dashTab) {
                0 -> drawStandingsText(ml, ml.userLeagueName, w, contentTop, contentBottom, tableHeaderH, standRowH)
                1 -> {
                    drawChipsText(w, contentTop - chipH, chipH)
                    drawStandingsText(ml, activeLeague, w, contentTop - chipH - 8f, contentBottom, tableHeaderH, standRowH)
                }
                2 -> {
                    drawChipsText(w, contentTop - chipH, chipH)
                    drawResultsText(ml, activeLeague, w, contentTop - chipH - 8f, contentBottom)
                }
                3 -> drawNewsText(ml, w, contentTop, contentBottom, newsItemH, newsStep)
                4 -> {
                    drawChipsText(w, contentTop - chipH, chipH)
                    drawScorersText(ml, activeLeague, w, contentTop - chipH - 8f, contentBottom)
                }
                5 -> drawQualifiedText(ml, w, contentTop, contentBottom)
                6 -> {
                    drawStakeChipsText(w, contentTop - chipH, chipH)
                    drawFixtureBetsText(ml, w, contentTop - chipH - 8f, contentBottom, betRowH)
                }
            }

            if (mlFixture != null && fixHomeTeam != null && fixAwayTeam != null) {
                val playerTeam = ml.playerTeam
                val isPlayerHome = fixHomeTeam.name == playerTeam.name
                val oppTeam = if (isPlayerHome) fixAwayTeam else fixHomeTeam

                drewFixHomePng = ScreenArt.drawTeamBadge(
                    batch = game.batch,
                    teamName = playerTeam.name,
                    cx = leftCrestX,
                    cy = fixCy,
                    r = 18f,
                    shortCode = playerTeam.short
                )
                drewFixAwayPng = ScreenArt.drawTeamBadge(
                    batch = game.batch,
                    teamName = oppTeam.name,
                    cx = rightCrestX,
                    cy = fixCy,
                    r = 18f,
                    shortCode = oppTeam.short
                )

                if (!drewFixHomePng) {
                    val pb = playerTeam.primary.r + playerTeam.primary.g + playerTeam.primary.b
                    drawCentered(playerTeam.short, leftCrestX, fixCy, 0.55f, if (pb > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)
                }
                if (!drewFixAwayPng) {
                    val ob = oppTeam.primary.r + oppTeam.primary.g + oppTeam.primary.b
                    drawCentered(oppTeam.short, rightCrestX, fixCy, 0.55f, if (ob > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)
                }

                val availW = w / 2f - margin - 90f
                drawLeft(fitText(playerTeam.name, availW, 0.95f), leftCrestX + 22f, fixCy, 0.95f, Palette.TEXT_PRIMARY)
                drawRight(fitText(oppTeam.name, availW, 0.95f), rightCrestX - 22f, fixCy, 0.95f, Palette.TEXT_PRIMARY)
                drawCentered("VS", w / 2f, fixCy, 1.0f, Palette.ACCENT_GOLD)

                val kickoffStr = MasterLeagueCalendarOps.fixtureDateTimeLabel(ml)
                val recapHint = lastSeasonRecap?.let { " · Champ: ${it.clubOfSeason}" } ?: ""
                val venueTag = if (isPlayerHome) "HOME" else "AWAY"
                drawCentered(
                    fitText("R${ml.league.currentRound + 1} · $venueTag · $kickoffStr$recapHint", 440f, 0.68f),
                    w / 2f,
                    fixtureY + fixtureH - 12f,
                    0.68f,
                    Palette.ACCENT_GOLD
                )
            }

            drawCentered(fitText("TRANSFERS", transfersRect.width - 10f, 0.92f), transfersRect.x + transfersRect.width / 2f, transfersRect.y + tYOff + transfersRect.height / 2f, 0.92f, Palette.TEXT_PRIMARY)
            drawCentered(fitText("SQUAD", squadRect.width - 10f, 0.92f), squadRect.x + squadRect.width / 2f, squadRect.y + sqYOff + squadRect.height / 2f, 0.92f, Palette.TEXT_PRIMARY)
            drawCentered(fitText("BOARD", boardRect.width - 10f, 0.92f), boardRect.x + boardRect.width / 2f, boardRect.y + bYOff + boardRect.height / 2f, 0.92f, Palette.TEXT_PRIMARY)
            drawCentered(fitText("TEAM", teamMgmtRect.width - 10f, 0.92f), teamMgmtRect.x + teamMgmtRect.width / 2f, teamMgmtRect.y + tmYOff + teamMgmtRect.height / 2f, 0.92f, Palette.TEXT_PRIMARY)
            if (mlFixture != null) {
                if (isMatchday) {
                    drawCentered("PLAY", playRect.x + playRect.width / 2f, playRect.y + pYOff + playRect.height / 2f, 1.2f, Palette.TEXT_PRIMARY)
                } else {
                    drawCentered("NEXT DAY", simRect.x + simRect.width / 2f, simRect.y + sYOff + simRect.height / 2f, 1.05f, Palette.TEXT_PRIMARY)
                }
            }

            activeToast?.let { toastText ->
                if (toastRect.width > 0f) {
                    drawLeft(fitText(toastText.title, toastRect.width - 96f, 0.72f), toastRect.x + 22f, toastRect.y + toastRect.height - 17f, 0.72f, Palette.ACCENT_GOLD)
                    drawLeft(fitText(toastText.subtitle, toastRect.width - 96f, 0.78f), toastRect.x + 22f, toastRect.y + 20f, 0.78f, Palette.TEXT_PRIMARY)
                    drawRight("OPEN", toastRect.x + toastRect.width - 16f, toastRect.y + toastRect.height / 2f, 0.72f, Palette.TEXT_MUTED)
                }
            }
        }

        val headerTitle = if (mode == 0 && lgName != null) lgName.uppercase() else "MASTER LEAGUE"
        drawCentered(fitText(headerTitle, w - 240f, 1.6f), w / 2f, h - headerH / 2f, 1.6f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        if (mode == 1 && ml != null) {
            drewHeaderBadgePng = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = ml.playerTeam.name,
                cx = headerCrestCx,
                cy = headerCrestCy,
                r = 22f,
                shortCode = ml.playerTeam.short
            )
            if (!drewHeaderBadgePng) {
                val cb = ml.playerTeam.primary.r + ml.playerTeam.primary.g + ml.playerTeam.primary.b
                drawCentered(ml.playerTeam.short, headerCrestCx, headerCrestCy, 0.62f, if (cb > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)
            }
            drawRight(fitText(ml.playerTeam.name, 240f, 0.95f), headerCrestCx - 30f, headerCrestCy + 11f, 0.95f, Palette.TEXT_PRIMARY)
            drawRight("OVR ${ml.playerTeam.overall}", headerCrestCx - 30f, headerCrestCy - 11f, 0.70f, Palette.ACCENT_GOLD)
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawStakeChipsShapes(w: Float, chipY: Float, chipH: Float) {
        val stakes = listOf(100_000L, 250_000L, 500_000L, 1_000_000L)
        val gap = 8f
        val chipW = (w - margin * 2f - gap * (stakes.size - 1)) / stakes.size
        stakes.forEachIndexed { i, amt ->
            val x = margin + i * (chipW + gap)
            val rect = Rectangle(x, chipY, chipW, chipH)
            chipRects.add(rect to "STAKE:$amt")
            val sel = amt == betStake
            val bg = if (sel) Color(0.24f, 0.60f, 0.98f, 1f) else Palette.SURFACE
            Ui.roundedRectBordered(game.shapes, x, chipY, chipW, chipH, 8f, bg, if (sel) Palette.ACCENT_GOLD else Palette.BORDER, 1.5f)
        }
    }

    private fun drawStakeChipsText(w: Float, chipY: Float, chipH: Float) {
        chipRects.filter { it.second.startsWith("STAKE:") }.forEach { (rect, tag) ->
            val amt = tag.removePrefix("STAKE:").toLongOrNull() ?: 0L
            drawCentered("STAKE $${"%,d".format(amt)}", rect.x + rect.width / 2f, chipY + chipH / 2f, 0.72f, Palette.TEXT_PRIMARY)
        }
    }

    private fun drawFixtureBetsShapes(ml: MasterLeagueState, w: Float, listTop: Float, contentBottom: Float, rowH: Float) {
        val fixtures = MasterLeagueCalendarOps.bettableFixtures(ml)
        val st = ManagerBoardOps.stateFor(ml)
        fixtures.forEachIndexed { i, item ->
            val rowTop = listTop - i * (rowH + 8f) + scroll.offset
            val rowBottom = rowTop - rowH
            if (rowTop <= contentBottom || rowBottom >= listTop) return@forEachIndexed
            val y = maxOf(rowBottom, contentBottom)
            val hh = (minOf(rowTop, listTop) - y).coerceAtLeast(12f)

            Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, hh, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)

            val btnW = 86f
            val btnGap = 8f
            val rightStart = w - margin - 14f - (btnW * 3f + btnGap * 2f)
            val picks = listOf(
                Triple(BetOutcome.HOME_WIN, "1", item.homeOdds),
                Triple(BetOutcome.DRAW, "X", item.drawOdds),
                Triple(BetOutcome.AWAY_WIN, "2", item.awayOdds)
            )
            picks.forEachIndexed { pIdx, (outcome, _, _) ->
                val bx = rightStart + pIdx * (btnW + btnGap)
                val bRect = Rectangle(bx, y + 8f, btnW, hh - 16f)
                betPickRects.add(bRect to Triple(item, outcome, betStake))
                val alreadyPlaced = st.slips.any { !it.settled && it.matchKey == item.matchKey && it.pick == outcome }
                val isPressed = pressedKey == "bet:${item.matchKey}:${outcome.name}"
                val bg = when {
                    alreadyPlaced -> Color(0.18f, 0.55f, 0.32f, 1f)
                    isPressed -> Color(0.24f, 0.60f, 0.98f, 1f)
                    else -> Color(0.12f, 0.19f, 0.32f, 1f)
                }
                Ui.roundedRectBordered(game.shapes, bRect.x, bRect.y, bRect.width, bRect.height, 7f, bg, Palette.ACCENT_GOLD, 1.2f)
            }
        }
    }

    private fun drawFixtureBetsText(ml: MasterLeagueState, w: Float, listTop: Float, contentBottom: Float, rowH: Float) {
        val fixtures = MasterLeagueCalendarOps.bettableFixtures(ml)
        fixtures.forEachIndexed { i, item ->
            val rowTop = listTop - i * (rowH + 8f) + scroll.offset
            val rowBottom = rowTop - rowH
            if (rowTop <= contentBottom || rowBottom >= listTop) return@forEachIndexed
            val y = maxOf(rowBottom, contentBottom)
            val hh = (minOf(rowTop, listTop) - y).coerceAtLeast(12f)
            val cy = y + hh / 2f

            drawLeft(
                fitText("${item.homeTeam.name} vs ${item.awayTeam.name}", 520f, 0.92f),
                margin + 18f, cy + 11f, 0.92f, Palette.TEXT_PRIMARY
            )
            drawLeft(
                "${item.leagueName} · R${item.round} · OVR ${item.homeTeam.overall}-${item.awayTeam.overall}",
                margin + 18f, cy - 12f, 0.68f, Palette.TEXT_MUTED
            )

            val btnW = 86f
            val btnGap = 8f
            val rightStart = w - margin - 14f - (btnW * 3f + btnGap * 2f)
            val picks = listOf(
                Triple("1", item.homeOdds, BetOutcome.HOME_WIN),
                Triple("X", item.drawOdds, BetOutcome.DRAW),
                Triple("2", item.awayOdds, BetOutcome.AWAY_WIN)
            )
            picks.forEachIndexed { pIdx, (lbl, odds, _) ->
                val bx = rightStart + pIdx * (btnW + btnGap)
                drawCentered("$lbl @ ${"%.2f".format(odds)}", bx + btnW / 2f, cy, 0.72f, Palette.ACCENT_GOLD)
            }
        }
    }

    private fun drawChipsShapes(ml: MasterLeagueState, active: String, w: Float, chipY: Float, chipH: Float) {
        val leagues = ml.allLeagues.keys.toList()
        if (leagues.isEmpty()) return
        val gap = 8f
        val chipW = (w - margin * 2f - gap * (leagues.size - 1)) / leagues.size
        leagues.forEachIndexed { i, lg ->
            val x = margin + i * (chipW + gap)
            val rect = Rectangle(x, chipY, chipW, chipH)
            chipRects.add(rect to lg)
            val sel = lg == active
            val isPressed = pressedKey == "chip:$lg"
            val bg = when {
                sel && isPressed -> Color(0.18f, 0.48f, 0.82f, 1f)
                sel -> Color(0.24f, 0.60f, 0.98f, 1f)
                isPressed -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                else -> Palette.SURFACE
            }
            val border = if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
            Ui.roundedRectBordered(game.shapes, x, chipY, chipW, chipH, 8f, bg, border, 1.5f)
        }
    }

    private fun drawChipsText(w: Float, chipY: Float, chipH: Float) {
        chipRects.filterNot { it.second.startsWith("STAKE:") }.forEach { (rect, lg) ->
            drawCentered(fitText(lg, rect.width - 8f, 0.72f), rect.x + rect.width / 2f, chipY + chipH / 2f, 0.72f, Palette.TEXT_PRIMARY)
        }
    }

    private fun drawStandingsShapes(ml: MasterLeagueState, leagueName: String, w: Float, listTop: Float, contentBottom: Float, headerH: Float, rowH: Float) {
        val ls = ml.allLeagues[leagueName] ?: return
        val sorted = ml.standingsSorted(leagueName)
        val rowsTop = listTop - headerH
        if (rowsTop - 2f > contentBottom) {
            Ui.roundedRectFilled(game.shapes, margin, rowsTop + 2f, w - margin * 2f, headerH - 4f, 6f, Color(0.08f, 0.12f, 0.20f, 0.85f))
        }
        sorted.forEachIndexed { i, row ->
            val rowBottom = rowsTop - (i + 1) * rowH + scroll.offset
            val rowTop = rowBottom + rowH
            if (rowTop <= contentBottom || rowBottom >= rowsTop) return@forEachIndexed
            val clipBottom = maxOf(rowBottom, contentBottom)
            val clipTop = minOf(rowTop, rowsTop)
            if (clipTop - clipBottom < 8f) return@forEachIndexed
            val rowY = clipBottom + 2f
            val rowHh = (clipTop - clipBottom) - 4f
            if (rowHh < 8f) return@forEachIndexed
            val isPlayer = leagueName == ml.userLeagueName && row.teamIdx == ls.playerTeamIdx
            if (isPlayer) {
                Ui.roundedRectBordered(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.16f, 0.28f, 0.48f, 1f), Palette.ACCENT_GOLD, 2f)
            } else {
                Ui.roundedRectFilled(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.08f, 0.12f, 0.20f, 1f))
            }
            val zoneCol = if (isPlayer) Palette.ACCENT_GOLD else zoneColor(i + 1, sorted.size)
            Ui.roundedRectFilled(game.shapes, margin + 4f, rowY + 4f, 6f, rowHh - 8f, 3f, zoneCol)
        }
    }

    private fun drawStandingsText(ml: MasterLeagueState, leagueName: String, w: Float, listTop: Float, contentBottom: Float, headerH: Float, rowH: Float) {
        val ls = ml.allLeagues[leagueName] ?: return
        val sorted = ml.standingsSorted(leagueName)
        val rowsTop = listTop - headerH
        val colX = floatArrayOf(margin + 20f, margin + 108f, w - 580f, w - 510f, w - 440f, w - 370f, w - 290f, w - 210f, w - 130f, w - 60f)
        drawCentered("#", colX[0], listTop - headerH / 2f, 0.75f, Palette.TEXT_MUTED)
        drawLeft("TEAM", colX[1], listTop - headerH / 2f, 0.75f, Palette.TEXT_MUTED)
        listOf("P", "W", "D", "L", "GF", "GA", "GD", "PTS").forEachIndexed { j, lbl ->
            drawCentered(lbl, colX[j + 2], listTop - headerH / 2f, 0.75f, Palette.TEXT_MUTED)
        }
        sorted.forEachIndexed { i, row ->
            val rowBottom = rowsTop - (i + 1) * rowH + scroll.offset
            val rowTop = rowBottom + rowH
            if (rowTop <= contentBottom || rowBottom >= rowsTop) return@forEachIndexed
            val clipBottom = maxOf(rowBottom, contentBottom)
            val clipTop = minOf(rowTop, rowsTop)
            if (clipTop - clipBottom < 12f) return@forEachIndexed
            val rank = i + 1
            val isPlayer = leagueName == ml.userLeagueName && row.teamIdx == ls.playerTeamIdx
            val textY = (clipBottom + clipTop) / 2f
            val badgeCx = margin + 56f
            val drewPng = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = row.team.name,
                cx = badgeCx,
                cy = textY,
                r = 11f,
                shortCode = row.team.short
            )
            if (!drewPng) {
                drawCentered(row.team.short, badgeCx, textY, 0.56f, row.team.primary)
            }
            drawCentered("$rank", colX[0], textY, 0.95f, if (isPlayer) Palette.ACCENT_GOLD else zoneColor(rank, sorted.size))
            drawLeft(fitText(row.team.name, 520f, 0.95f), colX[1], textY, 0.95f, if (isPlayer) Palette.ACCENT_GOLD else Palette.TEXT_PRIMARY)
            drawCentered("${row.played}", colX[2], textY, 0.90f, Palette.TEXT_PRIMARY)
            drawCentered("${row.won}", colX[3], textY, 0.90f, Palette.TEXT_PRIMARY)
            drawCentered("${row.drawn}", colX[4], textY, 0.90f, Palette.TEXT_PRIMARY)
            drawCentered("${row.lost}", colX[5], textY, 0.90f, Palette.TEXT_PRIMARY)
            drawCentered("${row.gf}", colX[6], textY, 0.90f, Palette.TEXT_PRIMARY)
            drawCentered("${row.ga}", colX[7], textY, 0.90f, Palette.TEXT_PRIMARY)
            val gdStr = if (row.gd >= 0) "+${row.gd}" else "${row.gd}"
            drawCentered(gdStr, colX[8], textY, 0.90f, Palette.TEXT_PRIMARY)
            drawCentered("${row.points}", colX[9], textY, 1.05f, Palette.ACCENT_GOLD)
        }
    }

    private fun drawResultsShapes(ml: MasterLeagueState, leagueName: String, w: Float, listTop: Float, contentBottom: Float) {
        val rounds = ml.allResults[leagueName] ?: return
        var y = listTop + scroll.offset
        for (rIdx in rounds.indices.reversed()) {
            val round = rounds[rIdx]
            val blockH = 26f + round.size * 28f + 10f
            if (y <= contentBottom || y - blockH >= listTop) { y -= blockH; continue }
            if (y - 26f > contentBottom && y < listTop) {
                Ui.roundedRectFilled(game.shapes, margin, y - 24f, w - margin * 2f, 22f, 6f, Color(0.08f, 0.12f, 0.20f, 0.8f))
                Ui.roundedRectFilled(game.shapes, margin + 4f, y - 20f, 4f, 14f, 2f, Palette.ACCENT_GOLD)
            }
            round.forEachIndexed { mIdx, _ ->
                val rowTop = y - 26f - mIdx * 28f
                val rowBottom = rowTop - 26f
                if (rowTop > contentBottom && rowBottom < listTop) {
                    Ui.roundedRectBordered(game.shapes, margin + 16f, rowBottom, w - margin * 2f - 32f, 24f, 6f, Palette.SURFACE, Palette.BORDER, 1f)
                }
            }
            y -= blockH
        }
    }

    private fun drawResultsText(ml: MasterLeagueState, leagueName: String, w: Float, listTop: Float, contentBottom: Float) {
        val rounds = ml.allResults[leagueName] ?: return
        var y = listTop + scroll.offset
        for (rIdx in rounds.indices.reversed()) {
            val round = rounds[rIdx]
            val blockH = 26f + round.size * 28f + 10f
            if (y - 26f > contentBottom && y < listTop) drawLeft("ROUND ${rIdx + 1}", margin + 16f, y - 13f, 0.8f, Palette.ACCENT_GOLD)
            round.forEachIndexed { mIdx, res ->
                val rowTop = y - 26f - mIdx * 28f
                val rowBottom = rowTop - 26f
                if (rowTop > contentBottom && rowBottom < listTop) {
                    val cy = (rowTop + rowBottom) / 2f
                    drawLeft(fitText(res.homeTeam.name, w / 2f - 120f, 0.82f), margin + 32f, cy, 0.82f, Palette.TEXT_PRIMARY)
                    drawCentered("${res.homeScore} - ${res.awayScore}", w / 2f, cy, 0.9f, Palette.ACCENT_GOLD)
                    drawRight(fitText(res.awayTeam.name, w / 2f - 120f, 0.82f), w - margin - 32f, cy, 0.82f, Palette.TEXT_PRIMARY)
                }
            }
            y -= blockH
        }
    }

    private fun drawNewsShapes(ml: MasterLeagueState, w: Float, listTop: Float, contentBottom: Float, itemH: Float, step: Float) {
        ml.news.asReversed().forEachIndexed { i, item ->
            val y = listTop - step * (i + 1) + scroll.offset
            if (y + itemH < contentBottom || y > listTop) return@forEachIndexed
            Ui.roundedRectBordered(game.shapes, margin, y + 3f, w - margin * 2f, itemH, 10f, Palette.SURFACE, Palette.BORDER, 1.5f)
            val col = when (item.category) {
                "transfer" -> Color(1f, 0.55f, 0.15f, 1f)
                "title" -> Palette.ACCENT_GOLD
                "top" -> Color(0.28f, 0.62f, 1f, 1f)
                else -> Color(0.35f, 0.85f, 0.45f, 1f)
            }
            Ui.roundedRectFilled(game.shapes, margin + 6f, y + 12f, 6f, itemH - 18f, 3f, col)
        }
    }

    private fun drawNewsText(ml: MasterLeagueState, w: Float, listTop: Float, contentBottom: Float, itemH: Float, step: Float) {
        ml.news.asReversed().forEachIndexed { i, item ->
            val y = listTop - step * (i + 1) + scroll.offset
            if (y + itemH < contentBottom || y > listTop) return@forEachIndexed
            val col = when (item.category) {
                "transfer" -> Color(1f, 0.55f, 0.15f, 1f)
                "title" -> Palette.ACCENT_GOLD
                "top" -> Color(0.28f, 0.62f, 1f, 1f)
                else -> Color(0.35f, 0.85f, 0.45f, 1f)
            }
            drawLeft(item.category.uppercase(), margin + 22f, y + itemH - 8f, 0.65f, col)
            drawRight("W${item.week} · S${item.season}", w - margin - 14f, y + itemH - 8f, 0.65f, Palette.TEXT_MUTED)
            drawLeft(fitText(item.headline, w - margin * 2f - 40f, 0.95f), margin + 22f, y + 42f, 0.95f, Palette.TEXT_PRIMARY)
            drawLeft(fitText(item.body, w - margin * 2f - 40f, 0.72f), margin + 22f, y + 20f, 0.72f, Palette.TEXT_MUTED)
        }
    }

    private fun drawScorersShapes(ml: MasterLeagueState, leagueName: String, w: Float, listTop: Float, contentBottom: Float) {
        val list = (ml.topScorers[leagueName] ?: return).entries.sortedByDescending { it.value }.take(20)
        val rowH = 32f
        list.forEachIndexed { i, _ ->
            val rowBottom = listTop - (i + 1) * rowH + scroll.offset
            val rowTop = rowBottom + rowH
            if (rowTop <= contentBottom || rowBottom >= listTop) return@forEachIndexed
            val rowY = maxOf(rowBottom, contentBottom) + 2f
            val rowHh = (minOf(rowTop, listTop) - maxOf(rowBottom, contentBottom)) - 4f
            if (rowHh < 8f) return@forEachIndexed
            Ui.roundedRectFilled(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, Color(0.08f, 0.12f, 0.20f, 1f))
            val col = medalColor(i + 1)
            Ui.roundedRectFilled(game.shapes, margin + 4f, rowY + 4f, 6f, rowHh - 8f, 3f, col)
        }
    }

    private fun drawScorersText(ml: MasterLeagueState, leagueName: String, w: Float, listTop: Float, contentBottom: Float) {
        val list = (ml.topScorers[leagueName] ?: return).entries.sortedByDescending { it.value }.take(20)
        val ls = ml.allLeagues[leagueName]
        val rowH = 32f
        list.forEachIndexed { i, e ->
            val rowBottom = listTop - (i + 1) * rowH + scroll.offset
            val rowTop = rowBottom + rowH
            if (rowTop <= contentBottom || rowBottom >= listTop) return@forEachIndexed
            val cy = (maxOf(rowBottom, contentBottom) + minOf(rowTop, listTop)) / 2f
            val team = ls?.teams?.firstOrNull { t -> t.players.any { it.name == e.key } }?.name ?: ""
            drawCentered("${i + 1}", margin + 36f, cy, 0.78f, Palette.TEXT_PRIMARY)
            drawLeft(fitText(e.key, w / 2f - 160f, 0.95f), margin + 60f, cy, 0.95f, Palette.TEXT_PRIMARY)
            drawLeft(fitText(team, w / 2f - 120f, 0.75f), w / 2f + 10f, cy, 0.75f, Palette.TEXT_MUTED)
            drawRight("${e.value}", w - margin - 20f, cy, 1.1f, Palette.ACCENT_GOLD)
        }
    }

    private fun buildQualifiedRows(ml: MasterLeagueState): List<InfoRow> {
        val rows = mutableListOf<InfoRow>()
        rows.add(InfoRow(0, "CHAMPIONS LEAGUE QUALIFICATION (TOP 4 PER LEAGUE)", "", Palette.ACCENT_GOLD))
        for ((leagueName, _) in ml.allLeagues) {
            rows.add(InfoRow(2, leagueName, "", Color(0.78f, 0.85f, 0.9f, 1f)))
            ml.standingsSorted(leagueName).take(4).forEachIndexed { idx, r ->
                val gdStr = if (r.gd >= 0) "+${r.gd}" else "${r.gd}"
                rows.add(InfoRow(3, "${idx + 1}. ${r.team.name}", "${r.points} pts · GD $gdStr", r.team.primary, r.team))
            }
        }
        return rows
    }

    private fun drawQualifiedShapes(ml: MasterLeagueState, w: Float, listTop: Float, contentBottom: Float) {
        val rows = buildQualifiedRows(ml)
        var y = listTop + scroll.offset
        for (row in rows) {
            val h = if (row.kind == 0) 28f else 24f
            if (y - h >= contentBottom && y <= listTop) {
                Ui.roundedRectFilled(game.shapes, margin, y - h + 2f, w - margin * 2f, h - 4f, 5f, Color(0.08f, 0.12f, 0.20f, 1f))
            }
            y -= h
        }
    }

    private fun drawQualifiedText(ml: MasterLeagueState, w: Float, listTop: Float, contentBottom: Float) {
        val rows = buildQualifiedRows(ml)
        var y = listTop + scroll.offset
        for (row in rows) {
            val h = if (row.kind == 0) 28f else 24f
            if (y - h >= contentBottom && y <= listTop) {
                val cy = y - h / 2f
                val team = row.team
                if (team != null) {
                    val badgeCx = margin + 28f
                    val drewPng = ScreenArt.drawTeamBadge(
                        batch = game.batch,
                        teamName = team.name,
                        cx = badgeCx,
                        cy = cy,
                        r = 9f,
                        shortCode = team.short
                    )
                    if (!drewPng) {
                        drawCentered(team.short, badgeCx, cy, 0.50f, team.primary)
                    }
                    drawLeft(row.text1, margin + 46f, cy, 0.8f, Palette.TEXT_PRIMARY)
                } else {
                    drawLeft(row.text1, margin + 16f, cy, 0.8f, row.color)
                }
                if (row.text2.isNotEmpty()) drawRight(row.text2, w - margin - 20f, cy, 0.7f, Palette.TEXT_MUTED)
            }
            y -= h
        }
    }

    private fun roundedGradient(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, radius: Float, topColor: Color, bottomColor: Color, steps: Int) {
        val r = radius.coerceAtMost(min(w, h) / 2f)
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val t = ((sc - y) / h).coerceIn(0f, 1f)
            val cr = bottomColor.r + (topColor.r - bottomColor.r) * t
            val cg = bottomColor.g + (topColor.g - bottomColor.g) * t
            val cb = bottomColor.b + (topColor.b - bottomColor.b) * t
            val ca = bottomColor.a + (topColor.a - bottomColor.a) * t
            var inset = 0f
            if (r > 0f) {
                val distBottom = sc - y
                val distTop = (y + h) - sc
                if (distBottom < r) { val d = r - distBottom; inset = max(inset, r - sqrt(max(0f, r * r - d * d))) }
                if (distTop < r) { val d = r - distTop; inset = max(inset, r - sqrt(max(0f, r * r - d * d))) }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) { game.font.data.setScale(1f); return str }
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) { game.font.data.setScale(1f); return "$s.." }
        }
        game.font.data.setScale(1f)
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
