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
import kotlin.math.abs
import kotlin.random.Random

class TournamentsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()
    private val exitRect = Rectangle()
    private val itemRects = mutableListOf<Pair<Rectangle, Any>>()

    private var mode = 0 // 0=list, 1=team pick, 2=bracket
    private var selectedDef: TournamentDef? = null
    private var state: TournamentState? = null

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    private val tournamentDefs: List<TournamentDef> by lazy {
        val all = Db.allTeams()
        val clubs = all.filter { it.league != "National" }
        val nationals = all.filter { it.league == "National" }
        val topClubs = clubs.sortedByDescending { it.overall }.take(16)
        val midClubs = clubs.sortedByDescending { it.overall }.drop(16).take(16)
        val wcPool = listOf("BRA", "ARG", "FRA", "ENG", "ESP", "GER", "POR", "NED", "UGA")
            .mapNotNull { Db.teamByShort(it) }.take(8)
        val afconPool = listOf("UGA", "NGA", "SEN", "EGY", "MAR", "CMR", "GHA", "CIV")
            .mapNotNull { Db.teamByShort(it) }.take(8)
        listOf(
            TournamentDef("Champions League", 16, topClubs),
            TournamentDef("Europa League", 16, midClubs),
            TournamentDef("World Cup", 8, wcPool),
            TournamentDef("AFCON", 8, afconPool),
            TournamentDef("Custom 8", 8, all.shuffled().take(8))
        )
    }

    override fun show() {
        val t = game.currentTournament
        if (t != null) {
            state = t
            mode = 2
            if (t.needsAdvance) {
                advanceTournament(t)
                t.needsAdvance = false
            }
            if (t.finished) {
                game.currentTournament = null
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
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { handleBack() }; return true }
                if (playRect.contains(tmp.x, tmp.y)) { downAction = { playMatch() }; return true }
                if (exitRect.contains(tmp.x, tmp.y)) { downAction = { exitTournament() }; return true }
                itemRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    when (it.second) {
                        is TournamentDef -> downAction = { selectedDef = it.second; mode = 1 }
                        is Team -> downAction = { startTournament(it.second) }
                        is MutableList<*> -> {}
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

    private fun handleBack() {
        when (mode) {
            0 -> game.setScreen(MenuScreen(game))
            1 -> { mode = 0; selectedDef = null }
            2 -> exitTournament()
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
        val bracket = buildBracket(ordered)
        var pmIdx = -1
        for (i in bracket[0].indices) {
            val m = bracket[0][i]
            if (m.home == picked || m.away == picked) { pmIdx = i; break }
        }
        val t = TournamentState(def.name, picked, bracket, 0, pmIdx, false, false, false)
        // Simulate other matches in round 0
        simulateOtherMatches(t)
        game.currentTournament = t
        state = t
        mode = 2
    }

    private fun buildBracket(ordered: List<Team>): MutableList<MutableList<BracketMatch>> {
        val bracket = mutableListOf<MutableList<BracketMatch>>()
        val matches = mutableListOf<BracketMatch>()
        for (i in ordered.indices step 2) {
            matches.add(BracketMatch(ordered[i], ordered[i + 1]))
        }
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

    private fun simulateOtherMatches(t: TournamentState) {
        val round = t.bracket[t.currentRound]
        for (i in round.indices) {
            if (i == t.playerMatchIndex) continue
            val m = round[i]
            if (m.played) continue
            val (hg, ag) = simulateMatch(m.home, m.away)
            m.homeScore = hg; m.awayScore = ag; m.played = true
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

    private fun advanceTournament(t: TournamentState) {
        val pm = t.bracket[t.currentRound][t.playerMatchIndex]
        val playerIsHome = pm.home == t.playerTeam
        val playerScore = if (playerIsHome) pm.homeScore else pm.awayScore
        val oppScore = if (playerIsHome) pm.awayScore else pm.homeScore

        if (playerScore <= oppScore) {
            t.finished = true
            t.playerWon = false
            return
        }

        t.currentRound++
        if (t.currentRound >= t.bracket.size) {
            t.finished = true
            t.playerWon = true
            return
        }

        val prevRound = t.bracket[t.currentRound - 1]
        for (i in prevRound.indices) {
            val m = prevRound[i]
            if (!m.played) {
                val (hg, ag) = simulateMatch(m.home, m.away)
                m.homeScore = hg; m.awayScore = ag; m.played = true
            }
        }

        val nextRound = t.bracket[t.currentRound]
        for (i in nextRound.indices) {
            val w1 = prevRound[i * 2].winner
            val w2 = prevRound[i * 2 + 1].winner
            if (w1 != null && w2 != null) nextRound[i] = BracketMatch(w1, w2)
        }

        var pmIdx = -1
        for (i in nextRound.indices) {
            val m = nextRound[i]
            if (m.home == t.playerTeam || m.away == t.playerTeam) { pmIdx = i; break }
        }
        t.playerMatchIndex = pmIdx
        if (pmIdx >= 0) simulateOtherMatches(t)
    }

    private fun playMatch() {
        val t = state ?: return
        val pm = t.bracket[t.currentRound][t.playerMatchIndex]
        game.playerTeam = t.playerTeam
        game.opponentTeam = if (pm.home == t.playerTeam) pm.away else pm.home
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.currentTournament = t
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

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        val title = when (mode) {
            0 -> "TOURNAMENTS"
            1 -> "PICK YOUR TEAM"
            else -> state?.name ?: "TOURNAMENT"
        }
        layout.setText(game.font, title)
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)
        game.batch.end()

        itemRects.clear()
        when (mode) {
            0 -> renderList(proj, w, h, headerH)
            1 -> renderTeamPick(proj, w, h, headerH)
            else -> renderBracket(proj, w, h, headerH)
        }
    }

    private fun renderList(proj: com.badlogic.gdx.math.Matrix4, w: Float, h: Float, headerH: Float) {
        val margin = 60f
        val cardH = 90f
        val gap = 14f
        var y = h - headerH - 30f - cardH

        tournamentDefs.forEachIndexed { i, def ->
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
            layout.setText(game.font, "${def.teamCount} teams · knockout bracket")
            game.font.draw(game.batch, layout, rect.x + 30f, rect.y + 28f)
            game.batch.end()
            y -= cardH + gap
        }
    }

    private fun renderTeamPick(proj: com.badlogic.gdx.math.Matrix4, w: Float, h: Float, headerH: Float) {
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

    private fun renderBracket(proj: com.badlogic.gdx.math.Matrix4, w: Float, h: Float, headerH: Float) {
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
        round.forEachIndexed { i, m ->
            val isPlayerMatch = i == t.playerMatchIndex
            val rect = Rectangle(margin, y, w - margin * 2, cardH)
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
                Ui.button(game.batch, game.shapes, game.font, layout, "PLAY MATCH",
                    playRect.x, playRect.y, playRect.width, playRect.height,
                    Color(0.2f, 0.7f, 0.3f, 1f), Color.WHITE)
                game.batch.end()
            }
            y -= cardH + gap
        }
        if (!t.bracket[t.currentRound][t.playerMatchIndex].played) {
            // Placeholder so playRect is cleared if not set
        } else {
            playRect.set(0f, 0f, 0f, 0f)
        }

        exitRect.set(margin, 30f, 240f, 60f)
        game.batch.projectionMatrix = proj
        game.batch.begin()
        Ui.button(game.batch, game.shapes, game.font, layout, "EXIT TOURNAMENT",
            exitRect.x, exitRect.y, exitRect.width, exitRect.height,
            Color(0.5f, 0.15f, 0.15f, 1f), Color.WHITE)
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
