package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class TournamentsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val backRect = Rectangle()
    private val playRect = Rectangle()
    private val exitRect = Rectangle()
    private val detailCloseRect = Rectangle()
    private val itemRects = mutableListOf<Pair<Rectangle, Any>>()
    private val playedMatchRects = mutableListOf<Pair<Rectangle, BracketMatch>>()

    private var mode = 0
    private var selectedDef: TournamentDef? = null
    private var state: TournamentState? = null
    private var detailMatch: BracketMatch? = null
    private var backMode = 2

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 30f

    private val tournamentDefs: List<TournamentDef> by lazy {
        val all = Db.allTeams()
        val clubs = all.filter { it.league != "National" }
        val topClubs = clubs.sortedByDescending { it.overall }.take(16)
        val midClubs = clubs.sortedByDescending { it.overall }.drop(16).take(16)
        val wcPool = listOf("BRA", "ARG", "FRA", "ENG", "ESP", "GER", "POR", "NED", "UGA")
            .mapNotNull { Db.teamByShort(it) }.take(8)
        val afconPool = listOf("UGA", "NGA", "SEN", "EGY", "MAR", "CMR", "GHA", "CIV")
            .mapNotNull { Db.teamByShort(it) }.take(8)
        listOf(
            TournamentDef("Champions League", 16, topClubs, false),
            TournamentDef("Europa League", 16, midClubs, false),
            TournamentDef("World Cup", 8, wcPool, true),
            TournamentDef("AFCON", 8, afconPool, true),
            TournamentDef("Custom 8", 8, all.shuffled().take(8), false)
        )
    }

    private fun defColor(def: TournamentDef): Color = when (def.name) {
        "Champions League" -> Color(0.24f, 0.55f, 0.98f, 1f)
        "Europa League" -> Color(1f, 0.55f, 0.15f, 1f)
        "World Cup" -> Color(1f, 0.84f, 0.28f, 1f)
        "AFCON" -> Color(0.3f, 0.75f, 0.35f, 1f)
        else -> Color(0.65f, 0.35f, 0.85f, 1f)
    }

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun zoneColor(rank: Int): Color =
        if (rank <= 2) Color(0.3f, 0.75f, 0.35f, 1f) else Color(0.35f, 0.42f, 0.55f, 1f)

    private fun medalColor(rank: Int): Color = when (rank) {
        1 -> Color(1f, 0.84f, 0.25f, 1f)
        2 -> Color(0.85f, 0.88f, 0.92f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    private fun beginShapes(proj: Matrix4) {
        if (game.batch.isDrawing) game.batch.end()
        if (game.shapes.isDrawing) game.shapes.end()
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
    }

    private fun endShapes() {
        if (game.shapes.isDrawing) game.shapes.end()
    }

    private fun beginBatch(proj: Matrix4) {
        if (game.shapes.isDrawing) game.shapes.end()
        if (game.batch.isDrawing) game.batch.end()
        game.batch.projectionMatrix = proj
        game.batch.begin()
    }

    private fun endBatch() {
        if (game.batch.isDrawing) game.batch.end()
    }

    override fun show() {
        scroll.reset()
        pressedKey = null
        downAction = null

        game.lastResult?.let { result ->
            val t = game.currentTournament
            if (t != null) applyLastResult(t, result)
            game.lastResult = null
        }
        val t0 = game.currentTournament
        if (t0 != null) {
            state = t0
            if (t0.needsAdvance) {
                advance(t0)
                t0.needsAdvance = false
            }
            if (t0.finished) {
                mode = 0
                game.currentTournament = null
                state = null
            } else {
                mode = if (t0.stage == TournamentStage.GROUP) 3 else 2
            }
        } else {
            mode = 0
            state = null
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                downAction = null
                pressedKey = null
                scroll.touchDown(tmp.y)

                if (mode == 4) {
                    if (detailCloseRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "close"
                        downAction = { mode = backMode }
                        return true
                    }
                    return true
                }
                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { handleBack() }
                    return true
                }
                if (mode == 3 && playRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "play"
                    downAction = { playMatch() }
                    return true
                }
                if (mode == 2) {
                    if (playRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "play"
                        downAction = { playMatch() }
                        return true
                    }
                    if (exitRect.contains(tmp.x, tmp.y)) {
                        pressedKey = "exit"
                        downAction = { exitTournament() }
                        return true
                    }
                }
                playedMatchRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val m = it.second
                    pressedKey = "match:${m.home.name}:${m.away.name}"
                    downAction = { detailMatch = m; backMode = mode; mode = 4 }
                    return true
                }
                itemRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { hit ->
                    when (val item = hit.second) {
                        is TournamentDef -> {
                            pressedKey = "def:${item.name}"
                            downAction = { selectedDef = item; mode = 1; scroll.reset() }
                        }
                        is Team -> {
                            pressedKey = "team:${item.name}"
                            downAction = { startTournament(item) }
                        }
                        else -> {}
                    }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
                return true
            }
        }
    }

    private fun applyLastResult(t: TournamentState, result: MatchResult) {
        if (t.stage == TournamentStage.GROUP) {
            val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound) ?: return
            val pm = t.groupMatches?.getOrNull(idx) ?: return
            recordResult(pm, result, pm.home == t.playerTeam)
            t.needsAdvance = true
        } else {
            val pm = t.bracket.getOrNull(t.currentRound)?.getOrNull(t.playerMatchIndex) ?: return
            recordResult(pm, result, pm.home == t.playerTeam)
            t.needsAdvance = true
        }
    }

    private fun recordResult(pm: BracketMatch, result: MatchResult, playerIsHome: Boolean) {
        if (playerIsHome) {
            pm.homeScore = result.homeScore
            pm.awayScore = result.awayScore
        } else {
            pm.homeScore = result.awayScore
            pm.awayScore = result.homeScore
        }
        pm.homeScorers.clear()
        pm.awayScorers.clear()
        for (g in result.goals) {
            val isPlayerGoal = g.team == 0
            val goesHome = if (playerIsHome) isPlayerGoal else !isPlayerGoal
            val scorer = MatchScorer(g.minute, g.scorer)
            if (goesHome) pm.homeScorers.add(scorer) else pm.awayScorers.add(scorer)
        }
        pm.played = true
    }

    private fun handleBack() {
        when (mode) {
            0 -> game.setScreen(MenuScreen(game))
            1 -> { mode = 0; selectedDef = null; scroll.reset() }
            2, 3 -> exitTournament()
        }
    }

    private fun exitTournament() {
        game.currentTournament = null
        state = null
        mode = 0
        scroll.reset()
    }

    private fun startTournament(picked: Team) {
        val def = selectedDef ?: return
        val others = (def.pool - picked).shuffled()
        val ordered = listOf(picked) + others.take(def.teamCount - 1)
        if (def.hasGroupStage && ordered.size >= 8) {
            startGroupTournament(def, picked, ordered.take(8))
        } else {
            startKnockoutTournament(def, picked, ordered)
        }
    }

    private fun startKnockoutTournament(def: TournamentDef, picked: Team, ordered: List<Team>) {
        val bracket = buildBracket(ordered)
        var pmIdx = -1
        for (i in bracket[0].indices) {
            val m = bracket[0][i]
            if (m.home == picked || m.away == picked) { pmIdx = i; break }
        }
        val t = TournamentState(
            name = def.name, playerTeam = picked,
            format = TournamentFormat.KNOCKOUT,
            bracket = bracket,
            playerMatchIndex = pmIdx,
            stage = TournamentStage.KNOCKOUT
        )
        simulateOtherMatchesRound(t, 0)
        game.currentTournament = t
        state = t
        mode = 2
        scroll.reset()
    }

    private fun startGroupTournament(def: TournamentDef, picked: Team, teams8: List<Team>) {
        val groupA = mutableListOf(picked)
        val others = teams8.filter { it != picked }.shuffled()
        groupA.addAll(others.take(3))
        val groupB = mutableListOf<Team>()
        groupB.addAll(others.drop(3).take(4))

        val groupMatches = mutableListOf<BracketMatch>()
        val playerIdx = mutableListOf<Int>()
        for (g in listOf(groupA, groupB)) {
            val r1a = BracketMatch(g[0], g[1]); val r1b = BracketMatch(g[2], g[3])
            val r2a = BracketMatch(g[0], g[2]); val r2b = BracketMatch(g[1], g[3])
            val r3a = BracketMatch(g[0], g[3]); val r3b = BracketMatch(g[1], g[2])
            val offset = groupMatches.size
            groupMatches.add(r1a); groupMatches.add(r1b)
            groupMatches.add(r2a); groupMatches.add(r2b)
            groupMatches.add(r3a); groupMatches.add(r3b)
            if (g[0] == picked || g[1] == picked || g[2] == picked || g[3] == picked) {
                playerIdx.add(offset + 0)
                playerIdx.add(offset + 2)
                playerIdx.add(offset + 4)
            }
        }
        val t = TournamentState(
            name = def.name, playerTeam = picked,
            format = TournamentFormat.GROUP_KNOCKOUT,
            bracket = mutableListOf(),
            groupA = groupA, groupB = groupB,
            groupMatches = groupMatches,
            playerMatchIndices = playerIdx,
            currentGroupRound = 0,
            stage = TournamentStage.GROUP
        )
        simulateOtherGroupMatches(t)
        game.currentTournament = t
        state = t
        mode = 3
        scroll.reset()
    }

    private fun simulateOtherGroupMatches(t: TournamentState) {
        val gm = t.groupMatches ?: return
        val pIdx = t.playerMatchIndices ?: return
        for (i in gm.indices) {
            val m = gm[i]
            if (m.played || i in pIdx) continue
            val (hg, ag) = simulateMatch(m.home, m.away)
            m.homeScore = hg; m.awayScore = ag; m.played = true
        }
    }

    private fun buildBracket(ordered: List<Team>): MutableList<MutableList<BracketMatch>> {
        val bracket = mutableListOf<MutableList<BracketMatch>>()
        val matches = mutableListOf<BracketMatch>()
        for (i in ordered.indices step 2) matches.add(BracketMatch(ordered[i], ordered[i + 1]))
        bracket.add(matches)
        var count = matches.size / 2
        val placeholder = ordered.first()
        while (count >= 1) {
            val round = mutableListOf<BracketMatch>()
            for (i in 0 until count) round.add(BracketMatch(placeholder, placeholder))
            bracket.add(round)
            count /= 2
        }
        return bracket
    }

    private fun simulateOtherMatchesRound(t: TournamentState, round: Int) {
        val r = t.bracket.getOrNull(round) ?: return
        for (i in r.indices) {
            if (round == t.currentRound && i == t.playerMatchIndex) continue
            val m = r[i]
            if (m.played) continue
            val (hg, ag) = simulateMatch(m.home, m.away)
            m.homeScore = hg; m.awayScore = ag; m.played = true
        }
    }

    private fun simulateMatch(home: Team, away: Team): Pair<Int, Int> {
        val homeStr = home.overall + Random.nextInt(-10, 11)
        val awayStr = away.overall + Random.nextInt(-10, 11)
        val hg = Random.nextInt(0, 5); val ag = Random.nextInt(0, 5)
        return if (hg == ag) { if (homeStr >= awayStr) (hg + 1) to ag else hg to (ag + 1) } else hg to ag
    }

    private fun computeGroupTables(t: TournamentState): Pair<List<GroupEntry>, List<GroupEntry>> {
        val groupA = t.groupA ?: return emptyList<GroupEntry>() to emptyList()
        val groupB = t.groupB ?: return emptyList<GroupEntry>() to emptyList()
        val gm = t.groupMatches ?: return emptyList<GroupEntry>() to emptyList()

        val tableA = groupA.map { GroupEntry(it) }.toMutableList()
        val tableB = groupB.map { GroupEntry(it) }.toMutableList()
        for (m in gm) {
            if (!m.played) continue
            val homeIsA = groupA.any { it == m.home }
            val homeEntry = if (homeIsA) tableA.firstOrNull { it.team == m.home } else tableB.firstOrNull { it.team == m.home }
            val awayEntry = if (homeIsA) tableA.firstOrNull { it.team == m.away } else tableB.firstOrNull { it.team == m.away }
            if (homeEntry == null || awayEntry == null) continue
            homeEntry.played++; awayEntry.played++
            homeEntry.gf += m.homeScore; homeEntry.ga += m.awayScore
            awayEntry.gf += m.awayScore; awayEntry.ga += m.homeScore
            if (m.homeScore > m.awayScore) { homeEntry.won++; awayEntry.lost++ }
            else if (m.awayScore > m.homeScore) { awayEntry.won++; homeEntry.lost++ }
            else { homeEntry.drawn++; awayEntry.drawn++ }
        }
        val sort = { list: List<GroupEntry> ->
            list.sortedWith(
                compareByDescending<GroupEntry> { it.points }
                    .thenByDescending { it.gd }
                    .thenByDescending { it.gf }
            )
        }
        return sort(tableA) to sort(tableB)
    }

    private fun advance(t: TournamentState) {
        if (t.stage == TournamentStage.GROUP) {
            if (t.currentGroupRound < 2) {
                t.currentGroupRound++
                simulateOtherGroupMatches(t)
                return
            }
            val (tableA, tableB) = computeGroupTables(t)
            val playerGroupA = tableA.any { it.team == t.playerTeam }
            val playerTable = if (playerGroupA) tableA else tableB
            val playerRank = playerTable.indexOfFirst { it.team == t.playerTeam } + 1
            if (playerRank == 0 || playerRank > 2) {
                t.finished = true; t.playerWon = false; t.stage = TournamentStage.FINISHED
                return
            }
            val semi1 = BracketMatch(tableA[0].team, tableB[1].team)
            val semi2 = BracketMatch(tableB[0].team, tableA[1].team)
            t.bracket.clear()
            t.bracket.add(mutableListOf(semi1, semi2))
            t.bracket.add(mutableListOf(BracketMatch(tableA[0].team, tableB[0].team)))
            t.currentRound = 0
            t.stage = TournamentStage.KNOCKOUT
            var pmIdx = -1
            for (i in 0..1) {
                val m = t.bracket[0][i]
                if (m.home == t.playerTeam || m.away == t.playerTeam) { pmIdx = i; break }
            }
            t.playerMatchIndex = pmIdx
            val other = 1 - pmIdx
            if (other in 0..1) {
                val m = t.bracket[0][other]
                val (hg, ag) = simulateMatch(m.home, m.away)
                m.homeScore = hg; m.awayScore = ag; m.played = true
            }
            return
        }
        val pm = t.bracket[t.currentRound][t.playerMatchIndex]
        val playerIsHome = pm.home == t.playerTeam
        val pScore = if (playerIsHome) pm.homeScore else pm.awayScore
        val oScore = if (playerIsHome) pm.awayScore else pm.homeScore
        if (pScore <= oScore) {
            t.finished = true; t.playerWon = false; t.stage = TournamentStage.FINISHED
            return
        }
        if (t.currentRound >= t.bracket.size - 1) {
            t.finished = true; t.playerWon = true; t.stage = TournamentStage.FINISHED
            return
        }
        simulateOtherMatchesRound(t, t.currentRound)
        t.currentRound++
        val prevRound = t.bracket[t.currentRound - 1]
        val nextRound = t.bracket[t.currentRound]
        for (i in nextRound.indices) {
            val w1 = prevRound.getOrNull(i * 2)?.winner
            val w2 = prevRound.getOrNull(i * 2 + 1)?.winner
            if (w1 != null && w2 != null) nextRound[i] = BracketMatch(w1, w2)
        }
        var pmIdx = -1
        for (i in nextRound.indices) {
            val m = nextRound[i]
            if (m.home == t.playerTeam || m.away == t.playerTeam) { pmIdx = i; break }
        }
        t.playerMatchIndex = pmIdx
        if (pmIdx < 0) { t.finished = true; t.playerWon = false; t.stage = TournamentStage.FINISHED }
        else simulateOtherMatchesRound(t, t.currentRound)
    }

    private fun playMatch() {
        val t = state ?: return
        val pm: BracketMatch = if (t.stage == TournamentStage.GROUP) {
            val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound) ?: return
            t.groupMatches?.getOrNull(idx) ?: return
        } else {
            t.bracket.getOrNull(t.currentRound)?.getOrNull(t.playerMatchIndex) ?: return
        }
        game.playerTeam = t.playerTeam
        game.opponentTeam = if (pm.home == t.playerTeam) pm.away else pm.home
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.currentTournament = t
        game.matchContext = MatchContext.TOURNAMENT

        game.setScreen(LineupScreen(game))
    }

    override fun render(delta: Float) {
        scroll.update(delta)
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
            fileName = "tournaments.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.58f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("tournaments.png") != null
        val contentTop = h - headerH - 20f
        val contentBottom = 20f

        var contentH = 0f
        var visibleH = 1f
        var trackBottom = 0f
        var trackTop = 0f
        var showScroll = false

        when (mode) {
            1 -> {
                val def = selectedDef
                if (def != null) {
                    val cols = 3
                    val tileH = 100f
                    val tileGap = 12f
                    val rows = (def.pool.size + cols - 1) / cols
                    contentH = rows * tileH + (rows - 1) * tileGap
                    visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
                    scroll.maxOffset = max(0f, contentH - visibleH)
                    scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
                    trackBottom = contentBottom
                    trackTop = contentTop
                    showScroll = scroll.maxOffset > 0f
                }
            }
            2 -> {
                val t = state
                if (t != null) {
                    val cardH = 74f
                    val cardGap = 10f
                    val matches = t.bracket.getOrNull(t.currentRound) ?: emptyList()
                    var extra = 0f
                    if (t.playerMatchIndex in matches.indices && !matches[t.playerMatchIndex].played) extra = 68f
                    contentH = matches.size * (cardH + cardGap) - cardGap + extra
                    visibleH = (contentTop - 80f - contentBottom).coerceAtLeast(1f)
                    scroll.maxOffset = max(0f, contentH - visibleH)
                    scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
                    trackBottom = contentBottom + 80f
                    trackTop = contentTop
                    showScroll = scroll.maxOffset > 0f
                }
            }
            else -> {
                scroll.maxOffset = 0f
                scroll.offset = 0f
            }
        }

        val backPressed = pressedKey == "back"
        val backYOff = if (backPressed) -2f else 0f
        val playPressed = pressedKey == "play"
        val playYOff = if (playPressed) -3f else 0f
        val exitPressed = pressedKey == "exit"
        val exitYOff = if (exitPressed) -2f else 0f
        val closePressed = pressedKey == "close"

        itemRects.clear()
        playedMatchRects.clear()
        playRect.set(0f, 0f, 0f, 0f)
        exitRect.set(0f, 0f, 0f, 0f)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        val headerCrestCx = w - 44f
        val headerCrestCy = h - headerH / 2f
        val hasHeaderBadgePng = (mode == 2 || mode == 3) && state != null &&
            ScreenArt.getTeamBadge(state!!.playerTeam.name, state!!.playerTeam.short) != null

        try {
            // ============ SHAPES ============
            beginShapes(proj)
            try {
                if (!hasBgPng) {
                    roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
                        Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)
                }

                when (mode) {
                    0 -> {
                        val cardH = 96f
                        val gap = 12f
                        var y = contentTop - cardH
                        tournamentDefs.forEach { def ->
                            val rect = Rectangle(margin, y, w - margin * 2f, cardH)
                            itemRects.add(rect to def)
                            val isPressed = pressedKey == "def:${def.name}"
                            val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                            Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f,
                                if (isPressed) 0.14f else 0.32f)
                            Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height,
                                14f, bg, Palette.BORDER, 2f)
                            Ui.roundedRectFilled(game.shapes, rect.x + 6f, rect.y + 10f,
                                8f, rect.height - 20f, 4f, defColor(def))
                            val trophyCx = rect.x + 60f
                            val trophyCy = rect.y + rect.height / 2f
                            game.shapes.color = defColor(def).cpy().apply { a = 0.15f }
                            game.shapes.circle(trophyCx, trophyCy, 32f, 28)
                            drawTrophy(game.shapes, trophyCx, trophyCy, 22f)
                            game.shapes.color = Color(1f, 1f, 1f, 0.06f)
                            game.shapes.rect(rect.x + 100f, rect.y + 28f, rect.width - 116f, 1f)
                            y -= cardH + gap
                        }
                    }

                    1 -> {
                        val def = selectedDef
                        if (def != null) {
                            val cols = 3
                            val tileH = 100f
                            val tileGap = 12f
                            val tileW = (w - margin * 2f - tileGap * (cols - 1)) / cols
                            val listTop = contentTop
                            def.pool.forEachIndexed { i, team ->
                                val row = i / cols
                                val col = i % cols
                                val x = margin + col * (tileW + tileGap)
                                val y = listTop - tileH - row * (tileH + tileGap) + scroll.offset
                                if (y + tileH < contentBottom || y > listTop) return@forEachIndexed
                                val rect = Rectangle(x, y, tileW, tileH)
                                itemRects.add(rect to team)
                                val isPressed = pressedKey == "team:${team.name}"
                                val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                                Ui.shadow(game.shapes, x, y, tileW, tileH, 12f,
                                    if (isPressed) 0.14f else 0.30f)
                                Ui.roundedRectBordered(game.shapes, x, y, tileW, tileH, 12f, bg, Palette.BORDER, 2f)
                                Ui.roundedRectFilled(game.shapes, x + 6f, y + 10f, 8f, tileH - 20f, 4f, team.primary)
                                val bx = x + tileW - 14f - 58f
                                val by = y + (tileH - 38f) / 2f
                                Ui.roundedRectFilled(game.shapes, bx, by, 58f, 38f, 10f, ratingTier(team.overall))
                                if (ScreenArt.getTeamBadge(team.name, team.short) == null) {
                                    val crestCx = x + 46f
                                    val crestCy = y + tileH / 2f
                                    game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                                    game.shapes.circle(crestCx, crestCy, 23f, 26)
                                    game.shapes.color = team.primary
                                    game.shapes.circle(crestCx, crestCy, 21f, 26)
                                }
                            }
                        }
                    }

                    2 -> {
                        val t = state
                        if (t != null) {
                            game.shapes.color = Palette.ACCENT_GOLD
                            game.shapes.rect(w / 2f - 100f, contentTop - 44f, 200f, 2f)

                            val cardH = 74f
                            val cardGap = 10f
                            val matches = t.bracket.getOrNull(t.currentRound) ?: emptyList()
                            val listTop = contentTop - 60f
                            var y = listTop - cardH + scroll.offset
                            matches.forEachIndexed { i, m ->
                                if (y + cardH < contentBottom + 80f || y > listTop) {
                                    y -= cardH + cardGap
                                    return@forEachIndexed
                                }
                                val isPlayer = i == t.playerMatchIndex
                                val rect = Rectangle(margin, y, w - margin * 2f, cardH)
                                if (m.played) playedMatchRects.add(rect to m)
                                val isPressed = pressedKey == "match:${m.home.name}:${m.away.name}"

                                val bg = when {
                                    isPressed -> Color(0.14f, 0.22f, 0.38f, 1f)
                                    isPlayer -> Color(0.16f, 0.28f, 0.48f, 1f)
                                    else -> Palette.SURFACE
                                }
                                val border = if (isPlayer) Palette.ACCENT_GOLD else Palette.BORDER
                                val borderW = if (isPlayer) 2.5f else 1.5f
                                Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 12f,
                                    if (isPressed) 0.14f else 0.30f)
                                Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height,
                                    12f, bg, border, borderW)
                                Ui.roundedRectFilled(game.shapes, rect.x + 4f, rect.y + 10f, 8f, cardH - 20f, 4f, m.home.primary)
                                Ui.roundedRectFilled(game.shapes, rect.x + rect.width - 12f, rect.y + 10f,
                                    8f, cardH - 20f, 4f, m.away.primary)

                                val crestCy = rect.y + cardH / 2f
                                val leftCrestX = rect.x + 46f
                                val rightCrestX = rect.x + rect.width - 46f
                                if (ScreenArt.getTeamBadge(m.home.name, m.home.short) == null) {
                                    game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                                    game.shapes.circle(leftCrestX, crestCy, 18f, 22)
                                    game.shapes.color = m.home.primary
                                    game.shapes.circle(leftCrestX, crestCy, 16f, 22)
                                }
                                if (ScreenArt.getTeamBadge(m.away.name, m.away.short) == null) {
                                    game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                                    game.shapes.circle(rightCrestX, crestCy, 18f, 22)
                                    game.shapes.color = m.away.primary
                                    game.shapes.circle(rightCrestX, crestCy, 16f, 22)
                                }

                                if (isPlayer && !m.played) {
                                    playRect.set(rect.x + rect.width / 2f - 130f, rect.y - 58f, 260f, 52f)
                                    val topC = if (playPressed) Color(0.16f, 0.56f, 0.24f, 1f) else Color(0.24f, 0.76f, 0.34f, 1f)
                                    val botC = if (playPressed) Color(0.10f, 0.44f, 0.18f, 1f) else Color(0.14f, 0.56f, 0.22f, 1f)
                                    Ui.shadow(game.shapes, playRect.x, playRect.y + playYOff, playRect.width, playRect.height,
                                        12f, if (playPressed) 0.14f else 0.32f)
                                    roundedGradient(game.shapes, playRect.x, playRect.y + playYOff,
                                        playRect.width, playRect.height, 12f, topC, botC, 10)
                                    y -= 68f
                                }
                                y -= cardH + cardGap
                            }
                        }
                    }

                    3 -> {
                        val t = state
                        if (t != null) {
                            val (tableA, tableB) = computeGroupTables(t)
                            val tableW = (w - margin * 2f - 20f) / 2f
                            val tableTop = contentTop - 40f
                            renderGroupTableShapes(tableA, margin, tableTop, tableW, t.playerTeam)
                            renderGroupTableShapes(tableB, margin + tableW + 20f, tableTop, tableW, t.playerTeam)

                            val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound)
                            if (idx != null) {
                                val m = t.groupMatches?.getOrNull(idx)
                                if (m != null) {
                                    val matchY = 220f
                                    Ui.shadow(game.shapes, margin, matchY, w - margin * 2f, 120f, 14f, 0.32f)
                                    Ui.roundedRectBordered(game.shapes, margin, matchY, w - margin * 2f, 120f,
                                        14f, Palette.SURFACE, Palette.BORDER, 2f)
                                    Ui.roundedRectFilled(game.shapes, margin + 3f, matchY + 8f, 4f, 104f, 2f,
                                        Palette.ACCENT_GOLD)
                                    val crestCy = matchY + 60f
                                    val leftCrestX = margin + 44f
                                    val rightCrestX = w - margin - 44f
                                    if (ScreenArt.getTeamBadge(m.home.name, m.home.short) == null) {
                                        game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                                        game.shapes.circle(leftCrestX, crestCy, 22f, 22)
                                        game.shapes.color = m.home.primary
                                        game.shapes.circle(leftCrestX, crestCy, 20f, 22)
                                    }
                                    if (ScreenArt.getTeamBadge(m.away.name, m.away.short) == null) {
                                        game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                                        game.shapes.circle(rightCrestX, crestCy, 22f, 22)
                                        game.shapes.color = m.away.primary
                                        game.shapes.circle(rightCrestX, crestCy, 20f, 22)
                                    }

                                    playRect.set(w / 2f - 140f, 60f, 280f, 64f)
                                    val topC = if (playPressed) Color(0.16f, 0.56f, 0.24f, 1f) else Color(0.24f, 0.76f, 0.34f, 1f)
                                    val botC = if (playPressed) Color(0.10f, 0.44f, 0.18f, 1f) else Color(0.14f, 0.56f, 0.22f, 1f)
                                    Ui.shadow(game.shapes, playRect.x, playRect.y + playYOff, playRect.width, playRect.height,
                                        14f, if (playPressed) 0.14f else 0.34f)
                                    roundedGradient(game.shapes, playRect.x, playRect.y + playYOff,
                                        playRect.width, playRect.height, 14f, topC, botC, 10)
                                }
                            }
                        }
                    }
                }

                if (showScroll) {
                    val trackX = w - 12f
                    val trackW = 5f
                    val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
                    val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
                    val thumbH = (trackH * ratio).coerceAtLeast(28f)
                    val travel = (trackH - thumbH).coerceAtLeast(1f)
                    val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
                    val thumbY = trackTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
                    Ui.roundedRectFilled(game.shapes, trackX, trackBottom, trackW, trackH, trackW / 2f,
                        Color(1f, 1f, 1f, 0.10f))
                    Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f,
                        Color(0.4f, 0.7f, 0.95f, 0.85f))
                }

                if (mode == 2) {
                    exitRect.set(margin, 14f, 220f, 56f)
                    val exitBg = if (exitPressed) Color(0.42f, 0.14f, 0.14f, 1f) else Color(0.55f, 0.18f, 0.18f, 1f)
                    Ui.shadow(game.shapes, exitRect.x, exitRect.y + exitYOff, exitRect.width, exitRect.height,
                        12f, if (exitPressed) 0.14f else 0.30f)
                    Ui.roundedRectBordered(game.shapes, exitRect.x, exitRect.y + exitYOff,
                        exitRect.width, exitRect.height, 12f, exitBg,
                        Color(0.95f, 0.4f, 0.4f, 0.5f), 2f)
                }

                game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
                game.shapes.rect(0f, h - headerH, w, headerH)
                game.shapes.color = Palette.ACCENT_GOLD
                game.shapes.rect(0f, h - headerH - 2f, w, 2f)

                val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
                    backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

                if ((mode == 2 || mode == 3) && state != null && !hasHeaderBadgePng) {
                    game.shapes.color = Color(1f, 1f, 1f, 0.25f)
                    game.shapes.circle(headerCrestCx, headerCrestCy, 24f, 26)
                    game.shapes.color = state!!.playerTeam.primary
                    game.shapes.circle(headerCrestCx, headerCrestCy, 21f, 26)
                }
            } finally {
                endShapes()
            }

            // ============ BADGES + TEXT ============
            beginBatch(proj)
            try {
                when (mode) {
                    0 -> {
                        tournamentDefs.forEachIndexed { i, def ->
                            val rect = itemRects.getOrNull(i)?.first ?: return@forEachIndexed
                            drawLeft(fitText(def.name, rect.width - 180f, 1.25f), rect.x + 106f,
                                rect.y + rect.height - 32f, 1.25f, Palette.TEXT_PRIMARY)
                            val sub = if (def.hasGroupStage) "${def.teamCount} teams  ·  GROUP STAGE + KNOCKOUT"
                            else "${def.teamCount} teams  ·  KNOCKOUT BRACKET"
                            drawLeft(fitText(sub, rect.width - 180f, 0.80f), rect.x + 106f,
                                rect.y + rect.height - 56f, 0.80f, Palette.TEXT_MUTED)
                            drawRight("PICK YOUR CLUB  >>", rect.x + rect.width - 20f, rect.y + 14f,
                                0.78f, Palette.ACCENT_GOLD)
                        }
                    }

                    1 -> {
                        itemRects.forEach { (rect, item) ->
                            val team = item as? Team ?: return@forEach
                            val crestCx = rect.x + 46f
                            val crestCy = rect.y + rect.height / 2f
                            val drewPng = ScreenArt.drawTeamBadge(
                                batch = game.batch,
                                teamName = team.name,
                                cx = crestCx,
                                cy = crestCy,
                                r = 21f,
                                shortCode = team.short
                            )
                            if (!drewPng) {
                                drawCentered(team.short, crestCx, crestCy, 0.55f, contrastText(team.primary))
                            }
                            drawLeft(fitText(team.name, rect.width - 160f, 0.95f), rect.x + 82f,
                                rect.y + rect.height - 34f, 0.95f, Palette.TEXT_PRIMARY)
                            drawLeft(fitText("${team.league}  ·  ${team.country}", rect.width - 160f, 0.68f),
                                rect.x + 82f, rect.y + 30f, 0.68f, Palette.TEXT_MUTED)
                            val bx = rect.x + rect.width - 14f - 58f
                            drawCentered("${team.overall}", bx + 29f, rect.y + rect.height / 2f,
                                1.05f, Color(0.08f, 0.10f, 0.14f, 1f))
                        }
                    }

                    2 -> {
                        val t = state
                        if (t != null) {
                            val matches = t.bracket.getOrNull(t.currentRound) ?: emptyList()
                            val roundName = when (t.bracket.size - t.currentRound) {
                                4 -> "ROUND OF 16"
                                3 -> "QUARTER-FINALS"
                                2 -> "SEMI-FINALS"
                                1 -> "FINAL"
                                else -> "ROUND ${t.currentRound + 1}"
                            }
                            drawCentered(roundName, w / 2f, contentTop - 30f, 1.20f, Palette.ACCENT_GOLD)

                            val cardH = 74f
                            val cardGap = 10f
                            val listTop = contentTop - 60f
                            var y = listTop - cardH + scroll.offset
                            matches.forEachIndexed { i, m ->
                                if (y + cardH < contentBottom + 80f || y > listTop) {
                                    y -= cardH + cardGap
                                    return@forEachIndexed
                                }
                                val isPlayer = i == t.playerMatchIndex
                                val cardCy = y + cardH / 2f
                                val leftCrestX = margin + 46f
                                val rightCrestX = w - margin - 46f

                                val drewHome = ScreenArt.drawTeamBadge(
                                    batch = game.batch,
                                    teamName = m.home.name,
                                    cx = leftCrestX,
                                    cy = cardCy,
                                    r = 17f,
                                    shortCode = m.home.short
                                )
                                val drewAway = ScreenArt.drawTeamBadge(
                                    batch = game.batch,
                                    teamName = m.away.name,
                                    cx = rightCrestX,
                                    cy = cardCy,
                                    r = 17f,
                                    shortCode = m.away.short
                                )
                                if (!drewHome) {
                                    drawCentered(m.home.short, leftCrestX, cardCy, 0.55f, contrastText(m.home.primary))
                                }
                                if (!drewAway) {
                                    drawCentered(m.away.short, rightCrestX, cardCy, 0.55f, contrastText(m.away.primary))
                                }

                                val nameAvailW = w / 2f - margin - 90f
                                drawLeft(fitText(m.home.name, nameAvailW, 0.95f),
                                    leftCrestX + 22f, cardCy, 0.95f, Palette.TEXT_PRIMARY)
                                drawRight(fitText(m.away.name, nameAvailW, 0.95f),
                                    rightCrestX - 22f, cardCy, 0.95f, Palette.TEXT_PRIMARY)

                                val scoreText = if (m.played) "${m.homeScore} - ${m.awayScore}" else "VS"
                                drawCentered(scoreText, w / 2f, cardCy, 1.35f, Palette.ACCENT_GOLD)

                                if (isPlayer && !m.played) {
                                    drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                                        playRect.y + playYOff + playRect.height / 2f, 1.15f, Palette.TEXT_PRIMARY)
                                    y -= 68f
                                }
                                y -= cardH + cardGap
                            }
                        }
                        drawCentered("EXIT TOURNAMENT", exitRect.x + exitRect.width / 2f,
                            exitRect.y + exitYOff + exitRect.height / 2f, 1.05f, Palette.TEXT_PRIMARY)
                    }

                    3 -> {
                        val t = state
                        if (t != null) {
                            val (tableA, tableB) = computeGroupTables(t)
                            val tableW = (w - margin * 2f - 20f) / 2f
                            val tableTop = contentTop - 40f
                            renderGroupTableText(tableA, margin, tableTop, tableW, "GROUP A", t.playerTeam)
                            renderGroupTableText(tableB, margin + tableW + 20f, tableTop, tableW, "GROUP B", t.playerTeam)

                            val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound)
                            if (idx != null) {
                                val m = t.groupMatches?.getOrNull(idx)
                                if (m != null) {
                                    val matchY = 220f
                                    val crestCy = matchY + 60f
                                    val leftCrestX = margin + 44f
                                    val rightCrestX = w - margin - 44f
                                    val drewHome = ScreenArt.drawTeamBadge(
                                        batch = game.batch,
                                        teamName = m.home.name,
                                        cx = leftCrestX,
                                        cy = crestCy,
                                        r = 21f,
                                        shortCode = m.home.short
                                    )
                                    val drewAway = ScreenArt.drawTeamBadge(
                                        batch = game.batch,
                                        teamName = m.away.name,
                                        cx = rightCrestX,
                                        cy = crestCy,
                                        r = 21f,
                                        shortCode = m.away.short
                                    )
                                    if (!drewHome) {
                                        drawCentered(m.home.short, leftCrestX, crestCy, 0.62f, contrastText(m.home.primary))
                                    }
                                    if (!drewAway) {
                                        drawCentered(m.away.short, rightCrestX, crestCy, 0.62f, contrastText(m.away.primary))
                                    }

                                    val availW = w / 2f - margin - 100f
                                    drawLeft(fitText(m.home.name, availW, 1.05f), leftCrestX + 26f, crestCy, 1.05f, Palette.TEXT_PRIMARY)
                                    drawRight(fitText(m.away.name, availW, 1.05f), rightCrestX - 26f, crestCy, 1.05f, Palette.TEXT_PRIMARY)
                                    drawCentered("VS", w / 2f, crestCy, 1.30f, Palette.ACCENT_GOLD)

                                    drawCentered("ROUND ${t.currentGroupRound + 1} / 3", w / 2f, matchY + 105f,
                                        0.85f, Palette.TEXT_MUTED)

                                    drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                                        playRect.y + playYOff + playRect.height / 2f, 1.30f, Palette.TEXT_PRIMARY)
                                }
                            }
                        }
                    }
                }

                val title = when (mode) {
                    0 -> "TOURNAMENTS"
                    1 -> "PICK YOUR TEAM"
                    2 -> state?.name ?: "KNOCKOUT"
                    3 -> state?.name ?: "GROUP STAGE"
                    else -> "MATCH DETAIL"
                }
                drawCentered(title, w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
                drawCentered("<", backRect.x + backRect.width / 2f,
                    backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

                if ((mode == 2 || mode == 3) && state != null) {
                    val pt = state!!.playerTeam
                    val drewHeader = ScreenArt.drawTeamBadge(
                        batch = game.batch,
                        teamName = pt.name,
                        cx = headerCrestCx,
                        cy = headerCrestCy,
                        r = 22f,
                        shortCode = pt.short
                    )
                    if (!drewHeader) {
                        drawCentered(pt.short, headerCrestCx, headerCrestCy, 0.62f, contrastText(pt.primary))
                    }
                    drawRight(fitText(pt.name, 240f, 0.95f), headerCrestCx - 30f, headerCrestCy + 11f, 0.95f, Palette.TEXT_PRIMARY)
                    drawRight("OVR ${pt.overall}", headerCrestCx - 30f, headerCrestCy - 11f, 0.70f, Palette.ACCENT_GOLD)
                }
            } finally {
                endBatch()
            }

            // ============ MATCH DETAIL MODAL (mode 4) ============
            if (mode == 4) {
                val dm = detailMatch
                if (dm != null) {
                    val mw = 760f
                    val mh = 500f
                    val mx = (w - mw) / 2f
                    val my = (h - mh) / 2f

                    beginShapes(proj)
                    try {
                        game.shapes.setColor(0f, 0f, 0f, 0.75f)
                        game.shapes.rect(0f, 0f, w, h)

                        Ui.shadow(game.shapes, mx, my, mw, mh, 20f, 0.50f)
                        Ui.roundedRectBordered(game.shapes, mx, my, mw, mh, 20f,
                            Palette.SURFACE, Palette.BORDER, 2f)

                        topRoundedBand(game.shapes, mx + 4f, my + mh - 76f,
                            (mw - 8f) / 2f, 72f, 18f,
                            dm.home.primary.cpy().apply { a = 0.85f }, 10)
                        topRoundedBand(game.shapes, mx + mw / 2f, my + mh - 76f,
                            (mw - 8f) / 2f, 72f, 18f,
                            dm.away.primary.cpy().apply { a = 0.85f }, 10)

                        val pillY = my + mh - 70f
                        Ui.roundedRectBordered(game.shapes, mx + mw / 2f - 80f, pillY + 10f,
                            160f, 50f, 12f,
                            Color(0.06f, 0.09f, 0.14f, 1f), Palette.ACCENT_GOLD, 2f)

                        detailCloseRect.set(mx + mw / 2f - 150f, my + 30f, 300f, 56f)
                        val closeBg = if (closePressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
                        else Palette.SURFACE_HI
                        Ui.roundedRectBordered(game.shapes, detailCloseRect.x, detailCloseRect.y,
                            detailCloseRect.width, detailCloseRect.height, 12f,
                            closeBg, Palette.BORDER, 2f)
                    } finally {
                        endShapes()
                    }

                    beginBatch(proj)
                    try {
                        val pillY = my + mh - 70f
                        drawLeft(fitText(dm.home.name, mw / 2f - 120f, 1.15f), mx + 24f, my + mh - 38f,
                            1.15f, Palette.TEXT_PRIMARY)
                        drawRight(fitText(dm.away.name, mw / 2f - 120f, 1.15f), mx + mw - 24f, my + mh - 38f,
                            1.15f, Palette.TEXT_PRIMARY)
                        drawCentered("${dm.homeScore} - ${dm.awayScore}", mx + mw / 2f, pillY + 35f,
                            1.80f, Palette.ACCENT_GOLD)

                        var ly = my + mh - 110f
                        drawLeft("${dm.home.name} scorers", mx + 30f, ly, 0.90f, Palette.ACCENT_GOLD)
                        ly -= 28f
                        if (dm.homeScorers.isEmpty()) {
                            drawLeft("  none", mx + 30f, ly, 0.90f, Palette.TEXT_MUTED)
                            ly -= 26f
                        } else {
                            dm.homeScorers.take(5).forEach { s ->
                                drawLeft("  ${s.minute}'  ${s.playerName}", mx + 30f, ly, 0.90f, Palette.TEXT_PRIMARY)
                                ly -= 26f
                            }
                        }

                        ly = my + mh - 110f
                        drawRight("${dm.away.name} scorers", mx + mw - 30f, ly, 0.90f, Palette.ACCENT_GOLD)
                        ly -= 28f
                        if (dm.awayScorers.isEmpty()) {
                            drawRight("  none", mx + mw - 30f, ly, 0.90f, Palette.TEXT_MUTED)
                        } else {
                            dm.awayScorers.take(5).forEach { s ->
                                drawRight("  ${s.minute}'  ${s.playerName}", mx + mw - 30f, ly, 0.90f, Palette.TEXT_PRIMARY)
                                ly -= 26f
                            }
                        }

                        drawCentered("CLOSE", detailCloseRect.x + detailCloseRect.width / 2f,
                            detailCloseRect.y + detailCloseRect.height / 2f, 1.20f, Palette.TEXT_PRIMARY)
                    } finally {
                        endBatch()
                    }
                }
            }
        } finally {
            endShapes()
            endBatch()
            game.font.data.setScale(1f)
            game.font.color.set(Color.WHITE)
            Gdx.gl.glDisable(GL20.GL_BLEND)
        }
    }

    // ============ GROUP TABLE ============

    private fun renderGroupTableShapes(table: List<GroupEntry>, x: Float, top: Float, width: Float, playerTeam: Team) {
        val rowH = 44f
        val headerY = top - 40f

        Ui.roundedRectFilled(game.shapes, x, headerY - rowH, width, rowH, 10f,
            Color(0.08f, 0.12f, 0.18f, 1f))
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(x + 12f, headerY - 2f, width - 24f, 2f)

        var y = headerY - rowH - 8f
        table.forEachIndexed { i, entry ->
            val isPlayer = entry.team == playerTeam
            val rank = i + 1
            if (isPlayer) {
                Ui.roundedRectBordered(game.shapes, x, y - rowH, width, rowH, 8f,
                    Color(0.16f, 0.28f, 0.48f, 1f), Palette.ACCENT_GOLD, 2f)
            } else {
                Ui.roundedRectFilled(game.shapes, x, y - rowH, width, rowH, 8f,
                    Color(0.08f, 0.12f, 0.20f, 1f))
            }
            val zoneCol = if (isPlayer) Palette.ACCENT_GOLD else zoneColor(rank)
            Ui.roundedRectFilled(game.shapes, x + 4f, y - rowH + 4f, 6f, rowH - 8f, 3f, zoneCol)
            val badgeCy = y - rowH / 2f

            val rankCol = if (rank <= 2) medalColor(rank) else zoneCol
            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(x + 28f, badgeCy, 14f, 22)
            game.shapes.color = rankCol
            game.shapes.circle(x + 28f, badgeCy, 12f, 22)

            if (ScreenArt.getTeamBadge(entry.team.name, entry.team.short) == null) {
                game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                game.shapes.circle(x + 62f, badgeCy, 14f, 22)
                game.shapes.color = entry.team.primary
                game.shapes.circle(x + 62f, badgeCy, 12f, 22)
            }

            y -= rowH + 4f
        }
    }

    private fun renderGroupTableText(table: List<GroupEntry>, x: Float, top: Float, width: Float, title: String, playerTeam: Team) {
        val rowH = 44f
        drawLeft(title, x + 4f, top + 14f, 1.20f, Palette.ACCENT_GOLD)

        val headerY = top - 40f
        drawLeft("TEAM", x + 14f, headerY - rowH / 2f, 0.80f, Palette.TEXT_MUTED)
        drawRight("P    W-D-L    GD    PTS", x + width - 14f, headerY - rowH / 2f, 0.80f, Palette.TEXT_MUTED)

        var y = headerY - rowH - 8f
        table.forEachIndexed { i, entry ->
            val isPlayer = entry.team == playerTeam
            val textY = y - rowH / 2f

            drawCentered("${i + 1}", x + 28f, textY, 0.80f, Color(0.06f, 0.08f, 0.12f, 1f))
            val drewBadge = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = entry.team.name,
                cx = x + 62f,
                cy = textY,
                r = 13f,
                shortCode = entry.team.short
            )
            if (!drewBadge) {
                drawCentered(entry.team.short, x + 62f, textY, 0.52f, contrastText(entry.team.primary))
            }
            drawLeft(fitText(entry.team.name, width - 240f, 0.90f), x + 84f, textY, 0.90f,
                if (isPlayer) Palette.ACCENT_GOLD else Palette.TEXT_PRIMARY)

            val gdStr = if (entry.gd >= 0) "+${entry.gd}" else "${entry.gd}"
            val stats = "${entry.played}    ${entry.won}-${entry.drawn}-${entry.lost}    $gdStr    ${entry.points}"
            drawRight(stats, x + width - 14f, textY, 0.90f, Palette.TEXT_PRIMARY)
            y -= rowH + 4f
        }
    }

    // ============ HELPERS ============

    private fun roundedGradient(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, topColor: Color, bottomColor: Color, steps: Int
    ) {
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
                if (distBottom < r) {
                    val d = r - distBottom
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
                if (distTop < r) {
                    val d = r - distTop
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun topRoundedBand(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        r: Float, color: Color, steps: Int
    ) {
        val rr = r.coerceAtMost(min(w, h))
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val distTop = (y + h) - sc
            var inset = 0f
            if (distTop < rr) {
                val d = rr - distTop
                inset = rr - sqrt(max(0f, rr * rr - d * d))
            }
            shapes.setColor(color)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun drawTrophy(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float) {
        shapes.setColor(0.97f, 0.8f, 0.28f, 1f)
        shapes.rect(cx - r * 0.62f, cy + r * 0.12f, r * 1.24f, r * 0.48f)
        shapes.triangle(cx - r * 0.62f, cy + r * 0.12f, cx + r * 0.62f, cy + r * 0.12f, cx, cy - r * 0.5f)
        shapes.circle(cx - r * 0.82f, cy + r * 0.34f, r * 0.24f, 12)
        shapes.circle(cx + r * 0.82f, cy + r * 0.34f, r * 0.24f, 12)
        shapes.rect(cx - r * 0.09f, cy - r * 0.86f, r * 0.18f, r * 0.4f)
        shapes.rect(cx - r * 0.42f, cy - r * 1.02f, r * 0.84f, r * 0.18f)
        shapes.setColor(1f, 1f, 1f, 0.95f)
        drawStar(shapes, cx, cy + r * 0.32f, r * 0.3f, r * 0.13f)
    }

    private fun drawStar(shapes: ShapeRenderer, cx: Float, cy: Float, rOuter: Float, rInner: Float) {
        for (i in 0 until 10) {
            val rad1 = if (i % 2 == 0) rOuter else rInner
            val rad2 = if ((i + 1) % 2 == 0) rOuter else rInner
            val a1 = (-90.0 + i * 36.0) * PI / 180.0
            val a2 = (-90.0 + (i + 1) * 36.0) * PI / 180.0
            shapes.triangle(
                cx, cy,
                cx + (rad1 * cos(a1)).toFloat(), cy + (rad1 * sin(a1)).toFloat(),
                cx + (rad2 * cos(a2)).toFloat(), cy + (rad2 * sin(a2)).toFloat()
            )
        }
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) {
            game.font.data.setScale(1f)
            return str
        }
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) {
                game.font.data.setScale(1f)
                return "$s.."
            }
        }
        game.font.data.setScale(1f)
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
