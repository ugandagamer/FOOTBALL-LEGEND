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

    private fun zoneColor(rank: Int): Color = if (rank <= 2) Color(0.3f, 0.75f, 0.35f, 1f) else Color(0.35f, 0.42f, 0.55f, 1f)

    override fun show() {
        scroll.reset()
        game.lastResult?.let { result ->
            val t = game.currentTournament
            if (t != null) applyLastResult(t, result)
            game.lastResult = null
        }
        val t = game.currentTournament
        if (t != null) {
            state = t
            if (t.needsAdvance) {
                advance(t)
                t.needsAdvance = false
            }
            if (t.finished) {
                mode = 0
                game.currentTournament = null
                state = null
            } else {
                mode = if (t.stage == TournamentStage.GROUP) 3 else 2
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
                scroll.touchDown(tmp.y)

                if (mode == 4) {
                    if (detailCloseRect.contains(tmp.x, tmp.y)) { downAction = { mode = backMode }; return true }
                    return true
                }
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                if (mode == 3 && playRect.contains(tmp.x, tmp.y)) { downAction = { playMatch() }; return true }
                if (mode == 2) {
                    if (playRect.contains(tmp.x, tmp.y)) { downAction = { playMatch() }; return true }
                    if (exitRect.contains(tmp.x, tmp.y)) { downAction = { exitTournament() }; return true }
                }
                playedMatchRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val m = it.second
                    downAction = { detailMatch = m; backMode = mode; mode = 4 }
                    return true
                }
                itemRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { hit ->
                    when (val item = hit.second) {
                        is TournamentDef -> downAction = { selectedDef = item; mode = 1; scroll.reset() }
                        is Team -> downAction = { startTournament(item) }
                        else -> {}
                    }
                    return true
                }
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) touchMoved = true
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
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
        game.setScreen(MatchScreen(game))
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // ---- Content area & scroll calc ----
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

        itemRects.clear()
        playedMatchRects.clear()
        playRect.set(0f, 0f, 0f, 0f)
        exitRect.set(0f, 0f, 0f, 0f)

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

        // ---- Content shapes ----
        if (mode == 0) {
            val cardH = 92f
            val gap = 12f
            var y = contentTop - cardH
            tournamentDefs.forEach { def ->
                val rect = Rectangle(margin, y, w - margin * 2f, cardH)
                itemRects.add(rect to def)
                roundedRect(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f,
                    Color(0.10f, 0.14f, 0.22f, 1f))
                // colored header band
                topRoundedBand(game.shapes, rect.x, rect.y + rect.height - 26f, rect.width, 26f, 14f,
                    defColor(def), 8)
                // white footer strip
                bottomRoundedBand(game.shapes, rect.x, rect.y, rect.width, 22f, 14f,
                    Color(0.96f, 0.97f, 0.98f, 1f), 8)
                // trophy
                drawTrophy(game.shapes, rect.x + 56f, rect.y + cardH / 2f - 10f, 24f)
                y -= cardH + gap
            }
        } else if (mode == 1) {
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
                    roundedRect(game.shapes, x, y, tileW, tileH, 12f, Color(0.10f, 0.14f, 0.22f, 1f))
                    roundedRect(game.shapes, x, y, 10f, tileH, 6f, team.primary)
                    val bx = x + tileW - 14f - 58f
                    val by = y + (tileH - 38f) / 2f
                    roundedRect(game.shapes, bx, by, 58f, 38f, 10f, ratingTier(team.overall))
                }
            }
        } else if (mode == 2) {
            val t = state
            if (t != null) {
                val cardH = 74f
                val cardGap = 10f
                val matches = t.bracket.getOrNull(t.currentRound) ?: emptyList()
                val listTop = contentTop - 60f
                var y = listTop - cardH + scroll.offset
                matches.forEachIndexed { i, m ->
                    if (y + cardH < contentBottom + 80f || y > listTop) { y -= cardH + cardGap; return@forEachIndexed }
                    val isPlayer = i == t.playerMatchIndex
                    val rect = Rectangle(margin, y, w - margin * 2f, cardH)
                    if (m.played) playedMatchRects.add(rect to m)

                    roundedRect(game.shapes, rect.x, rect.y, rect.width, rect.height, 12f,
                        if (isPlayer) Color(0.18f, 0.30f, 0.48f, 1f) else Color(0.10f, 0.14f, 0.22f, 1f))
                    roundedRect(game.shapes, rect.x, rect.y, 8f, cardH, 4f, m.home.primary)
                    roundedRect(game.shapes, rect.x + rect.width - 8f, rect.y, 8f, cardH, 4f, m.away.primary)

                    if (isPlayer && !m.played) {
                        playRect.set(rect.x + rect.width / 2f - 130f, rect.y - 58f, 260f, 52f)
                        roundedRect(game.shapes, playRect.x, playRect.y, playRect.width, playRect.height,
                            12f, Color(0.2f, 0.7f, 0.3f, 1f))
                        y -= 68f
                    }
                    y -= cardH + cardGap
                }
            }
        } else if (mode == 3) {
            val t = state
            if (t != null) {
                val (tableA, tableB) = computeGroupTables(t)
                val tableW = (w - margin * 2f - 20f) / 2f
                val tableTop = contentTop - 40f
                val rowH = 44f
                renderGroupTableShapes(proj, tableA, margin, tableTop, tableW, t.playerTeam)
                renderGroupTableShapes(proj, tableB, margin + tableW + 20f, tableTop, tableW, t.playerTeam)

                val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound)
                if (idx != null) {
                    val m = t.groupMatches?.getOrNull(idx)
                    if (m != null) {
                        val matchY = 220f
                        roundedRect(game.shapes, margin, matchY, w - margin * 2f, 120f, 14f, Color(0.10f, 0.14f, 0.22f, 1f))
                        playRect.set(w / 2f - 140f, 60f, 280f, 64f)
                        roundedRect(game.shapes, playRect.x, playRect.y, playRect.width, playRect.height, 14f,
                            Color(0.2f, 0.7f, 0.3f, 1f))
                    }
                }
            }
        }

        // Scrollbar
        if (showScroll) {
            val trackX = w - 12f
            val trackW = 5f
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = trackTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // Exit button (mode 2)
        if (mode == 2) {
            exitRect.set(margin, 14f, 220f, 56f)
            roundedRect(game.shapes, exitRect.x, exitRect.y, exitRect.width, exitRect.height, 12f,
                Color(0.55f, 0.18f, 0.18f, 1f))
        }

        // Header (on top)
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        roundedRect(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            Color(0.16f, 0.22f, 0.32f, 1f))

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // ---- Content text ----
        if (mode == 0) {
            tournamentDefs.forEachIndexed { i, def ->
                val rect = itemRects.getOrNull(i)?.first ?: return@forEachIndexed
                drawLeft(fitText(def.name, rect.width - 160f, 1.2f), rect.x + 110f,
                    rect.y + rect.height - 30f, 1.2f, Color.WHITE)
                val sub = if (def.hasGroupStage) "${def.teamCount} teams · group stage + knockout"
                else "${def.teamCount} teams · knockout bracket"
                drawLeft(fitText(sub, rect.width - 160f, 0.85f), rect.x + 110f,
                    rect.y + rect.height - 52f, 0.85f, Color(0.75f, 0.85f, 0.95f, 1f))
                drawCentered(fitText("PICK YOUR CLUB", rect.width - 60f, 0.78f),
                    rect.x + rect.width / 2f, rect.y + 11f, 0.78f, Color(0.15f, 0.18f, 0.25f, 1f))
            }
        } else if (mode == 1) {
            game.font.data.setScale(0.95f)
            itemRects.forEach { (rect, item) ->
                val team = item as? Team ?: return@forEach
                drawLeft(fitText(team.name, rect.width - 100f, 0.95f), rect.x + 20f,
                    rect.y + rect.height - 26f, 0.95f, Color.WHITE)
                drawLeft(fitText("${team.league}", rect.width - 100f, 0.7f), rect.x + 20f,
                    rect.y + 26f, 0.7f, Color(0.62f, 0.72f, 0.85f, 1f))
                drawCentered("${team.overall}", rect.x + rect.width - 14f - 29f,
                    rect.y + (rect.height) / 2f, 1.05f, Color(0.08f, 0.1f, 0.14f, 1f))
            }
        } else if (mode == 2) {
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
                drawCentered(roundName, w / 2f, contentTop - 30f, 1.15f, Color(0.95f, 0.75f, 0.15f, 1f))
                val cardH = 74f
                val cardGap = 10f
                val listTop = contentTop - 60f
                var y = listTop - cardH + scroll.offset
                matches.forEachIndexed { i, m ->
                    if (y + cardH < contentBottom + 80f || y > listTop) { y -= cardH + cardGap; return@forEachIndexed }
                    val isPlayer = i == t.playerMatchIndex
                    val homeName = fitText(m.home.name, (w - margin * 2f - 200f) / 2f, 1.05f)
                    drawLeft(homeName, margin + 24f, y + cardH / 2f, 1.05f, Color.WHITE)
                    val awayName = fitText(m.away.name, (w - margin * 2f - 200f) / 2f, 1.05f)
                    drawRight(awayName, w - margin - 24f, y + cardH / 2f, 1.05f, Color.WHITE)
                    val scoreText = if (m.played) "${m.homeScore} - ${m.awayScore}" else "VS"
                    drawCentered(scoreText, w / 2f, y + cardH / 2f, 1.35f, Color(1f, 0.86f, 0.35f, 1f))

                    if (isPlayer && !m.played) {
                        drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                            playRect.y + playRect.height / 2f, 1.2f, Color.WHITE)
                        y -= 68f
                    }
                    y -= cardH + cardGap
                }
            }
            drawCentered("EXIT TOURNAMENT", exitRect.x + exitRect.width / 2f,
                exitRect.y + exitRect.height / 2f, 1.15f, Color.WHITE)
        } else if (mode == 3) {
            val t = state
            if (t != null) {
                val (tableA, tableB) = computeGroupTables(t)
                val tableW = (w - margin * 2f - 20f) / 2f
                val tableTop = contentTop - 40f
                val rowH = 44f
                renderGroupTableText(proj, tableA, margin, tableTop, tableW, "GROUP A", t.playerTeam)
                renderGroupTableText(proj, tableB, margin + tableW + 20f, tableTop, tableW, "GROUP B", t.playerTeam)

                val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound)
                if (idx != null) {
                    val m = t.groupMatches?.getOrNull(idx)
                    if (m != null) {
                        drawCentered("ROUND ${t.currentGroupRound + 1} / 3", w / 2f, 315f, 1f, Color(0.85f, 0.7f, 0.15f, 1f))
                        drawCentered(fitText("${m.home.name}  vs  ${m.away.name}", w - 80f, 1.35f),
                            w / 2f, 265f, 1.35f, Color.WHITE)
                        drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                            playRect.y + playRect.height / 2f, 1.25f, Color.WHITE)
                    }
                }
            }
        }

        // Header text
        val title = when (mode) {
            0 -> "TOURNAMENTS"
            1 -> "PICK YOUR TEAM"
            2 -> state?.name ?: "KNOCKOUT"
            3 -> state?.name ?: "GROUP STAGE"
            else -> "MATCH DETAIL"
        }
        drawCentered(title, w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backRect.height / 2f, 1.4f, Color.WHITE)

        game.batch.end()

        // ============ MATCH DETAIL MODAL ============
        if (mode == 4) {
            val m = detailMatch
            if (m != null) {
                val mw = 760f
                val mh = 500f
                val mx = (w - mw) / 2f
                val my = (h - mh) / 2f

                game.shapes.projectionMatrix = proj
                game.shapes.begin(ShapeRenderer.ShapeType.Filled)
                game.shapes.setColor(0f, 0f, 0f, 0.72f)
                game.shapes.rect(0f, 0f, w, h)
                roundedRect(game.shapes, mx, my, mw, mh, 16f, Color(0.10f, 0.14f, 0.22f, 1f))
                topRoundedBand(game.shapes, mx, my + mh - 70f, mw, 70f, 16f, Color(0.15f, 0.22f, 0.34f, 1f), 10)

                // Score pill
                val pillY = my + mh - 70f
                roundedRect(game.shapes, mx + mw / 2f - 70f, pillY + 12f, 140f, 46f, 12f, Color(0.06f, 0.09f, 0.14f, 1f))

                // Button
                detailCloseRect.set(mx + mw / 2f - 150f, my + 30f, 300f, 56f)
                roundedRect(game.shapes, detailCloseRect.x, detailCloseRect.y, detailCloseRect.width, detailCloseRect.height,
                    12f, Color(0.30f, 0.35f, 0.45f, 1f))
                game.shapes.end()

                game.batch.projectionMatrix = proj
                game.batch.begin()
                // Header
                drawLeft(fitText(m.home.name, mw / 2f - 110f, 1.15f), mx + 24f, my + mh - 35f, 1.15f, Color.WHITE)
                drawRight(fitText(m.away.name, mw / 2f - 110f, 1.15f), mx + mw - 24f, my + mh - 35f, 1.15f, Color.WHITE)
                drawCentered("${m.homeScore} - ${m.awayScore}", mx + mw / 2f, pillY + 35f, 1.8f, Color(1f, 0.86f, 0.35f, 1f))

                // Scorers
                var ly = my + mh - 110f
                drawLeft("${m.home.name} scorers:", mx + 30f, ly, 0.95f, Color(0.95f, 0.75f, 0.15f, 1f))
                ly -= 28f
                game.font.color = Color.WHITE
                if (m.homeScorers.isEmpty()) {
                    drawLeft("  none", mx + 30f, ly, 0.95f, Color(0.6f, 0.7f, 0.85f, 1f))
                    ly -= 26f
                } else {
                    m.homeScorers.take(5).forEach { s ->
                        drawLeft("  ${s.minute}' ${s.playerName}", mx + 30f, ly, 0.95f, Color.WHITE)
                        ly -= 26f
                    }
                }

                ly = my + mh - 110f
                drawRight("${m.away.name} scorers:", mx + mw - 30f, ly, 0.95f, Color(0.95f, 0.75f, 0.15f, 1f))
                ly -= 28f
                if (m.awayScorers.isEmpty()) {
                    drawRight("  none", mx + mw - 30f, ly, 0.95f, Color(0.6f, 0.7f, 0.85f, 1f))
                } else {
                    m.awayScorers.take(5).forEach { s ->
                        drawRight("  ${s.minute}' ${s.playerName}", mx + mw - 30f, ly, 0.95f, Color.WHITE)
                        ly -= 26f
                    }
                }

                drawCentered("CLOSE", detailCloseRect.x + detailCloseRect.width / 2f,
                    detailCloseRect.y + detailCloseRect.height / 2f, 1.2f, Color.WHITE)
                game.batch.end()
            }
        }
    }

    // ============ GROUP TABLE ============

    private fun renderGroupTableShapes(proj: Matrix4, table: List<GroupEntry>, x: Float, top: Float, width: Float, playerTeam: Team) {
        val rowH = 44f
        game.shapes.projectionMatrix = proj
        // Header
        val headerY = top - 40f
        roundedRect(game.shapes, x, headerY - rowH, width, rowH, 10f, Color(0.15f, 0.2f, 0.28f, 1f))

        // Rows
        var y = headerY - rowH - 8f
        table.forEachIndexed { i, entry ->
            val isPlayer = entry.team == playerTeam
            val rank = i + 1
            roundedRect(game.shapes, x, y - rowH, width, rowH, 8f,
                if (isPlayer) Color(0.18f, 0.30f, 0.48f, 1f) else Color(0.09f, 0.13f, 0.20f, 1f))
            roundedRect(game.shapes, x, y - rowH, 5f, rowH, 3f, zoneColor(rank))
            y -= rowH + 4f
        }
    }

    private fun renderGroupTableText(proj: Matrix4, table: List<GroupEntry>, x: Float, top: Float, width: Float, title: String, playerTeam: Team) {
        val rowH = 44f
        game.batch.projectionMatrix = proj
        // Title
        drawLeft(title, x + 4f, top + 14f, 1.25f, Color(0.95f, 0.75f, 0.15f, 1f))

        val headerY = top - 40f
        drawLeft("TEAM", x + 14f, headerY - rowH / 2f, 0.85f, Color(0.75f, 0.82f, 0.92f, 1f))
        drawRight("P   W-D-L    GD   PTS", x + width - 14f, headerY - rowH / 2f, 0.85f, Color(0.75f, 0.82f, 0.92f, 1f))

        var y = headerY - rowH - 8f
        table.forEachIndexed { i, entry ->
            val isPlayer = entry.team == playerTeam
            val textY = y - rowH / 2f
            drawLeft(fitText("${i + 1}. ${entry.team.name}", width - 180f, 0.95f), x + 14f, textY, 0.95f,
                if (isPlayer) Color.WHITE else Color(0.92f, 0.96f, 1f, 1f))
            val stats = "${entry.played}    ${entry.won}-${entry.drawn}-${entry.lost}    ${entry.gd}    ${entry.points}"
            drawRight(stats, x + width - 14f, textY, 0.95f, Color(0.92f, 0.96f, 1f, 1f))
            y -= rowH + 4f
        }
    }

    // ============ HELPERS ============

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h)
        shapes.rect(x, y + rr, rr, h - rr * 2f)
        shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16)
        shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16)
        shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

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
                if (distBottom < r) { val d = r - distBottom; inset = max(inset, r - sqrt(max(0f, r * r - d * d))) }
                if (distTop < r) { val d = r - distTop; inset = max(inset, r - sqrt(max(0f, r * r - d * d))) }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun topRoundedBand(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, steps: Int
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

    private fun bottomRoundedBand(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, steps: Int
    ) {
        val rr = r.coerceAtMost(min(w, h))
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val distBottom = sc - y
            var inset = 0f
            if (distBottom < rr) {
                val d = rr - distBottom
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
        if (layout.width <= maxW) return str
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) return "$s.."
        }
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
