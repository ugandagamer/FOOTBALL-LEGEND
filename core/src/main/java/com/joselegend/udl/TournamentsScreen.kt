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
import kotlin.math.abs
import kotlin.random.Random

class TournamentsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()
    private val exitRect = Rectangle()
    private val detailCloseRect = Rectangle()
    private val itemRects = mutableListOf<Pair<Rectangle, Any>>()
    private val playedMatchRects = mutableListOf<Pair<Rectangle, BracketMatch>>()

    private var mode = 0 // 0=list, 1=team pick, 2=knockout bracket, 3=group stage, 4=match detail
    private var selectedDef: TournamentDef? = null
    private var state: TournamentState? = null
    private var detailMatch: BracketMatch? = null
    private var backMode = 2

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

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

    override fun show() {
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

                if (mode == 4) {
                    if (detailCloseRect.contains(tmp.x, tmp.y)) { downAction = { mode = backMode }; return true }
                    return true
                }
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                if (mode == 3) {
                    if (playRect.contains(tmp.x, tmp.y)) { downAction = { playMatch() }; return true }
                } else if (mode == 2) {
                    if (playRect.contains(tmp.x, tmp.y)) { downAction = { playMatch() }; return true }
                    if (exitRect.contains(tmp.x, tmp.y)) { downAction = { exitTournament() }; return true }
                }

                playedMatchRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val m = it.second
                    downAction = {
                        detailMatch = m
                        backMode = mode
                        mode = 4
                    }
                    return true
                }

                itemRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { hit ->
                    when (val item = hit.second) {
                        is TournamentDef -> downAction = { selectedDef = item; mode = 1 }
                        is Team -> downAction = { startTournament(item) }
                        else -> {}
                    }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) touchMoved = true
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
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
            1 -> { mode = 0; selectedDef = null }
            2, 3 -> exitTournament()
        }
    }

    private fun exitTournament() {
        game.currentTournament = null
        state = null
        mode = 0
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
            name = def.name,
            playerTeam = picked,
            format = TournamentFormat.KNOCKOUT,
            bracket = bracket,
            playerMatchIndex = pmIdx,
            stage = TournamentStage.KNOCKOUT
        )
        simulateOtherMatchesRound(t, 0)
        game.currentTournament = t
        state = t
        mode = 2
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
            val r1a = BracketMatch(g[0], g[1])
            val r1b = BracketMatch(g[2], g[3])
            val r2a = BracketMatch(g[0], g[2])
            val r2b = BracketMatch(g[1], g[3])
            val r3a = BracketMatch(g[0], g[3])
            val r3b = BracketMatch(g[1], g[2])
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
            name = def.name,
            playerTeam = picked,
            format = TournamentFormat.GROUP_KNOCKOUT,
            bracket = mutableListOf(),
            groupA = groupA,
            groupB = groupB,
            groupMatches = groupMatches,
            playerMatchIndices = playerIdx,
            currentGroupRound = 0,
            stage = TournamentStage.GROUP
        )
        simulateOtherGroupMatches(t)
        game.currentTournament = t
        state = t
        mode = 3
    }

    private fun simulateOtherGroupMatches(t: TournamentState) {
        val gm = t.groupMatches ?: return
        val pIdx = t.playerMatchIndices ?: return
        for (i in gm.indices) {
            val m = gm[i]
            if (m.played) continue
            if (i in pIdx) continue
            val (hg, ag) = simulateMatch(m.home, m.away)
            m.homeScore = hg
            m.awayScore = ag
            m.played = true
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
            m.homeScore = hg
            m.awayScore = ag
            m.played = true
        }
    }

    private fun simulateMatch(home: Team, away: Team): Pair<Int, Int> {
        val homeStr = home.overall + Random.nextInt(-10, 11)
        val awayStr = away.overall + Random.nextInt(-10, 11)
        val hg = Random.nextInt(0, 5)
        val ag = Random.nextInt(0, 5)
        return if (hg == ag) {
            if (homeStr >= awayStr) (hg + 1) to ag else hg to (ag + 1)
        } else hg to ag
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
            if (m.homeScore > m.awayScore) {
                homeEntry.won++; awayEntry.lost++
            } else if (m.awayScore > m.homeScore) {
                awayEntry.won++; homeEntry.lost++
            } else {
                homeEntry.drawn++; awayEntry.drawn++
            }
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
                t.finished = true
                t.playerWon = false
                t.stage = TournamentStage.FINISHED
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
                m.homeScore = hg
                m.awayScore = ag
                m.played = true
            }
            return
        }

        val pm = t.bracket[t.currentRound][t.playerMatchIndex]
        val playerIsHome = pm.home == t.playerTeam
        val pScore = if (playerIsHome) pm.homeScore else pm.awayScore
        val oScore = if (playerIsHome) pm.awayScore else pm.homeScore
        if (pScore <= oScore) {
            t.finished = true
            t.playerWon = false
            t.stage = TournamentStage.FINISHED
            return
        }
        if (t.currentRound >= t.bracket.size - 1) {
            t.finished = true
            t.playerWon = true
            t.stage = TournamentStage.FINISHED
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
        if (pmIdx < 0) {
            t.finished = true
            t.playerWon = false
            t.stage = TournamentStage.FINISHED
        } else {
            simulateOtherMatchesRound(t, t.currentRound)
        }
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
        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.05f, 0.10f, 0.15f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        val headerH = 70f
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.05f, 0.08f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.end()

        if (mode != 4) {
            backRect.set(18f, h - headerH + 7f, 56f, 56f)
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
            game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
            game.shapes.end()
        }

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        val title = when (mode) {
            0 -> "TOURNAMENTS"
            1 -> "PICK YOUR TEAM"
            2 -> state?.name ?: "KNOCKOUT"
            3 -> state?.name ?: "GROUP STAGE"
            else -> "MATCH DETAIL"
        }
        layout.setText(game.font, title)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)

        if (mode != 4) {
            game.font.data.setScale(1.4f)
            layout.setText(game.font, "<")
            game.font.draw(
                game.batch, layout,
                backRect.x + backRect.width / 2f - layout.width / 2f,
                backRect.y + backRect.height / 2f + layout.height / 2f
            )
        }
        game.batch.end()

        itemRects.clear()
        playedMatchRects.clear()
        playRect.set(0f, 0f, 0f, 0f)
        exitRect.set(0f, 0f, 0f, 0f)

        when (mode) {
            0 -> renderList(proj, w, h, headerH)
            1 -> renderTeamPick(proj, w, h, headerH)
            2 -> renderBracket(proj, w, h, headerH)
            3 -> renderGroupStage(proj, w, h, headerH)
            4 -> renderDetail(proj, w, h)
        }
    }

    private fun renderList(proj: Matrix4, w: Float, h: Float, headerH: Float) {
        val margin = 60f
        val cardH = 90f
        val gap = 14f
        var y = h - headerH - 30f - cardH

        tournamentDefs.forEach { def ->
            val rect = Rectangle(margin, y, w - margin * 2, cardH)
            itemRects.add(rect to def)

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
            game.shapes.setColor(0.2f, 0.55f, 0.3f, 1f)
            game.shapes.rect(rect.x, rect.y, 10f, rect.height)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.6f)
            layout.setText(game.font, def.name)
            game.font.draw(game.batch, layout, rect.x + 30f, rect.y + rect.height - 30f)

            game.font.color = Color(0.7f, 0.85f, 0.95f, 1f)
            game.font.data.setScale(1f)
            val sub = if (def.hasGroupStage) "8 teams · group stage + knockout" else "${def.teamCount} teams · knockout bracket"
            layout.setText(game.font, sub)
            game.font.draw(game.batch, layout, rect.x + 30f, rect.y + 28f)
            game.batch.end()

            y -= cardH + gap
        }
    }

    private fun renderTeamPick(proj: Matrix4, w: Float, h: Float, headerH: Float) {
        val def = selectedDef ?: return
        val cols = 2
        val margin = 60f
        val gap = 14f
        val tileW = (w - margin * 2 - gap) / cols
        val tileH = 90f
        var y = h - headerH - 30f - tileH

        def.pool.forEachIndexed { i, team ->
            val col = i % cols
            if (col == 0 && i > 0) y -= tileH + gap
            val x = margin + col * (tileW + gap)
            val rect = Rectangle(x, y, tileW, tileH)
            itemRects.add(rect to team)

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(x, y, tileW, tileH)
            game.shapes.setColor(team.primary)
            game.shapes.rect(x, y, 10f, tileH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.2f)
            layout.setText(game.font, Ui.fit(game.font, team.name, tileW - 110f))
            game.font.draw(game.batch, layout, x + 22f, y + tileH - 30f)

            game.font.color = Color(0.7f, 0.85f, 0.95f, 1f)
            game.font.data.setScale(0.9f)
            layout.setText(game.font, "OVR ${team.overall}")
            game.font.draw(game.batch, layout, x + 22f, y + 30f)
            game.batch.end()
        }
    }

    private fun renderGroupStage(proj: Matrix4, w: Float, h: Float, headerH: Float) {
        val t = state ?: return
        val (tableA, tableB) = computeGroupTables(t)
        val margin = 60f
        val leftW = w / 2f - margin - 20f

        renderGroupTable(proj, tableA, margin, h - headerH - 40f, leftW, "GROUP A", t.playerTeam)
        renderGroupTable(proj, tableB, w / 2f + 20f, h - headerH - 40f, leftW, "GROUP B", t.playerTeam)

        val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound) ?: return
        val m = t.groupMatches?.getOrNull(idx) ?: return

        val playY = 160f
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "YOUR MATCH — ROUND ${t.currentGroupRound + 1}")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, playY + 90f)

        game.font.data.setScale(1.6f)
        layout.setText(game.font, "${m.home.name}  vs  ${m.away.name}")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, playY + 50f)
        game.batch.end()

        playRect.set(w / 2f - 150f, playY - 10f, 300f, 50f)
        game.batch.projectionMatrix = proj
        game.batch.begin()
        Ui.button(
            game.batch, game.shapes, game.font, layout, "PLAY MATCH",
            playRect.x, playRect.y, playRect.width, playRect.height,
            Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE
        )
        game.batch.end()
    }

    private fun renderGroupTable(
        proj: Matrix4,
        table: List<GroupEntry>,
        x: Float,
        top: Float,
        width: Float,
        title: String,
        playerTeam: Team
    ) {
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, title)
        game.font.draw(game.batch, layout, x, top)
        game.batch.end()

        val rowH = 46f
        var y = top - 20f

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.15f, 0.2f, 0.28f, 1f)
        game.shapes.rect(x, y - rowH, width, rowH)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color(0.7f, 0.8f, 0.9f, 1f)
        game.font.data.setScale(1f)
        layout.setText(game.font, "Team")
        game.font.draw(game.batch, layout, x + 8f, y - rowH / 2f - 6f)
        layout.setText(game.font, "P W D L  GD  Pts")
        game.font.draw(game.batch, layout, x + width - layout.width - 8f, y - rowH / 2f - 6f)
        game.batch.end()

        y -= rowH + 4f

        table.forEachIndexed { i, entry ->
            val isPlayer = entry.team == playerTeam

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (isPlayer) Color(0.2f, 0.4f, 0.7f, 1f) else Color(0.08f, 0.12f, 0.18f, 1f))
            game.shapes.rect(x, y - rowH, width, rowH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1f)
            layout.setText(game.font, "${i + 1}. ${Ui.fit(game.font, entry.team.name, width - 260f)}")
            game.font.draw(game.batch, layout, x + 8f, y - rowH / 2f - 6f)

            val stats = "${entry.played} ${entry.won} ${entry.drawn} ${entry.lost}  ${entry.gd}  ${entry.points}"
            layout.setText(game.font, stats)
            game.font.draw(game.batch, layout, x + width - layout.width - 8f, y - rowH / 2f - 6f)
            game.batch.end()

            y -= rowH + 4f
        }
    }

    private fun renderBracket(proj: Matrix4, w: Float, h: Float, headerH: Float) {
        val t = state ?: return
        val margin = 60f
        val cardH = 70f
        val gap = 10f
        val round = t.bracket[t.currentRound]

        val roundName = when (t.bracket.size - t.currentRound) {
            4 -> "ROUND OF 16"
            3 -> "QUARTER-FINALS"
            2 -> "SEMI-FINALS"
            1 -> "FINAL"
            else -> "ROUND ${t.currentRound + 1}"
        }

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, roundName)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH - 30f)
        game.batch.end()

        var y = h - headerH - 70f - cardH
        var playerMatchPlayed = false

        round.forEachIndexed { i, m ->
            val isPlayerMatch = i == t.playerMatchIndex
            if (isPlayerMatch && m.played) playerMatchPlayed = true

            val rect = Rectangle(margin, y, w - margin * 2, cardH)
            if (m.played) playedMatchRects.add(rect to m)

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (isPlayerMatch) Color(0.2f, 0.4f, 0.7f, 1f) else Color(0.12f, 0.16f, 0.22f, 1f))
            game.shapes.rect(rect.x, rect.y, rect.width, rect.height)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.3f)

            val homeName = Ui.fit(game.font, m.home.name, (w - margin * 2 - 200f) / 2f)
            layout.setText(game.font, homeName)
            game.font.draw(game.batch, layout, margin + 20f, y + cardH / 2f + layout.height / 2f)

            val awayName = Ui.fit(game.font, m.away.name, (w - margin * 2 - 200f) / 2f)
            layout.setText(game.font, awayName)
            game.font.draw(game.batch, layout, w - margin - 20f - layout.width, y + cardH / 2f + layout.height / 2f)

            val scoreText = if (m.played) "${m.homeScore} - ${m.awayScore}" else "VS"
            game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
            layout.setText(game.font, scoreText)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, y + cardH / 2f + layout.height / 2f)
            game.batch.end()

            if (isPlayerMatch && !m.played) {
                playRect.set(w / 2f - 150f, y - 80f, 300f, 60f)
                game.batch.projectionMatrix = proj
                game.batch.begin()
                Ui.button(
                    game.batch, game.shapes, game.font, layout, "PLAY MATCH",
                    playRect.x, playRect.y, playRect.width, playRect.height,
                    Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE
                )
                game.batch.end()
            }

            y -= cardH + gap
        }

        if (playerMatchPlayed) playRect.set(0f, 0f, 0f, 0f)

        exitRect.set(margin, 30f, 240f, 60f)
        game.batch.projectionMatrix = proj
        game.batch.begin()
        Ui.button(
            game.batch, game.shapes, game.font, layout, "EXIT TOURNAMENT",
            exitRect.x, exitRect.y, exitRect.width, exitRect.height,
            Color(0.5f, 0.15f, 0.15f, 1f), Color.WHITE
        )
        game.batch.end()
    }

    private fun renderDetail(proj: Matrix4, w: Float, h: Float) {
        val m = detailMatch ?: return

        game.batch.projectionMatrix = proj
        game.batch.begin()

        game.font.color = Color.WHITE
        game.font.data.setScale(2.2f)
        layout.setText(game.font, "${m.home.name}  ${m.homeScore} - ${m.awayScore}  ${m.away.name}")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - 140f)

        game.font.data.setScale(1.4f)
        var y = h - 220f

        game.font.color = Color(0.9f, 0.9f, 0.5f, 1f)
        layout.setText(game.font, "${m.home.name} scorers:")
        game.font.draw(game.batch, layout, 100f, y)
        y -= 34f

        game.font.color = Color.WHITE
        if (m.homeScorers.isEmpty()) {
            layout.setText(game.font, "  none")
            game.font.draw(game.batch, layout, 100f, y)
            y -= 30f
        } else {
            for (s in m.homeScorers) {
                layout.setText(game.font, "  ${s.minute}' ${s.playerName}")
                game.font.draw(game.batch, layout, 100f, y)
                y -= 30f
            }
        }

        y -= 20f
        game.font.color = Color(0.9f, 0.9f, 0.5f, 1f)
        layout.setText(game.font, "${m.away.name} scorers:")
        game.font.draw(game.batch, layout, 100f, y)
        y -= 34f

        game.font.color = Color.WHITE
        if (m.awayScorers.isEmpty()) {
            layout.setText(game.font, "  none")
            game.font.draw(game.batch, layout, 100f, y)
        } else {
            for (s in m.awayScorers) {
                layout.setText(game.font, "  ${s.minute}' ${s.playerName}")
                game.font.draw(game.batch, layout, 100f, y)
                y -= 30f
            }
        }

        detailCloseRect.set(w / 2f - 150f, 40f, 300f, 60f)
        game.font.data.setScale(1.4f)
        Ui.button(
            game.batch, game.shapes, game.font, layout, "CLOSE",
            detailCloseRect.x, detailCloseRect.y, detailCloseRect.width, detailCloseRect.height,
            Color(0.3f, 0.3f, 0.4f, 1f), Color.WHITE
        )
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
