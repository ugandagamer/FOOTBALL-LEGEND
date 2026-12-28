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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

class LeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()
    private var seasonComplete = false

    private var scrollY = 0f
    private var maxScrollY = 0f
    private var downX = 0f; private var downY = 0f; private var downScrollY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null

    override fun show() {
        val league = game.leagueState ?: run { game.setScreen(MenuScreen(game)); return }
        scrollY = 0f; maxScrollY = 0f; touchMoved = false; downAction = null
        game.lastResult?.let { applyResult(league, it); game.lastResult = null }
        if (league.isComplete()) {
            seasonComplete = true
            val sorted = league.standings.sortedWith(
                compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf }
            )
            if (sorted.firstOrNull()?.teamIdx == league.playerTeamIdx) game.career.leagueTitles++
            val champion = sorted.firstOrNull()?.team?.name ?: "Unknown"
            game.setScreen(SeasonEndScreen(game, sorted.map { it.team.name }, champion, league.name))
            return
        }
        seasonComplete = false
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; downScrollY = scrollY; touchMoved = false; downAction = null
                if (backRect.contains(tmp.x, tmp.y)) { downAction = { game.setScreen(MenuScreen(game)) }; return true }
                if (playRect.contains(tmp.x, tmp.y)) { downAction = { startNextMatch() }; return true }
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                val dx = abs(tmp.x - downX); val dy = abs(tmp.y - downY)
                if (dx > 8f || dy > 8f) touchMoved = true
                if (dy > dx && maxScrollY > 0f) scrollY = (downScrollY + (tmp.y - downY)).coerceIn(0f, maxScrollY)
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
                return true
            }
        }
    }

    private fun startNextMatch() {
        val league = game.leagueState ?: return
        val fixture = league.playerFixture() ?: return
        val playerIdx = league.playerTeamIdx
        val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
        game.playerTeam = league.teams[playerIdx]
        game.opponentTeam = league.teams[oppIdx]
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.matchContext = MatchContext.LEAGUE
        game.setScreen(MatchScreen(game))
    }

    private fun applyResult(league: LeagueState, result: MatchResult) {
        val fixture = league.playerFixture() ?: return
        val homeIdx = fixture.first; val awayIdx = fixture.second; val playerIdx = league.playerTeamIdx
        val playerScore = result.homeScore; val oppScore = result.awayScore
        if (playerIdx == homeIdx) {
            applyToStanding(league.standings[homeIdx], playerScore, oppScore)
            applyToStanding(league.standings[awayIdx], oppScore, playerScore)
        } else {
            applyToStanding(league.standings[awayIdx], playerScore, oppScore)
            applyToStanding(league.standings[homeIdx], oppScore, playerScore)
        }
        val roundFixtures = league.fixtures[league.currentRound]
        for ((a, b) in roundFixtures) {
            if ((a == homeIdx && b == awayIdx) || (a == awayIdx && b == homeIdx)) continue
            val (sa, sb) = simulateMatch(league.teams[a], league.teams[b])
            applyToStanding(league.standings[a], sa, sb)
            applyToStanding(league.standings[b], sb, sa)
        }
        league.currentRound++
    }

    private fun applyToStanding(row: StandingsRow, gf: Int, ga: Int) {
        row.played++; row.gf += gf; row.ga += ga
        when { gf > ga -> row.won++; gf < ga -> row.lost++; else -> row.drawn++ }
    }

    private fun simulateMatch(a: Team, b: Team): Pair<Int, Int> {
        val aStr = a.overall + Random.nextInt(-5, 6)
        val bStr = b.overall + Random.nextInt(-5, 6)
        val ag = Random.nextInt(0, 4); val bg = Random.nextInt(0, 4)
        return if (ag == bg) { if (aStr >= bStr) (ag + 1) to bg else ag to (bg + 1) } else ag to bg
    }

    private fun zoneColor(rank: Int, total: Int): Color = when {
        rank <= 4 -> Color(0.28f, 0.62f, 1f, 1f)          // Champions League
        rank == 5 -> Color(1f, 0.55f, 0.15f, 1f)          // Europa
        rank == 6 -> Color(0.35f, 0.85f, 0.45f, 1f)       // Conference
        rank > total - 3 -> Color(0.9f, 0.25f, 0.25f, 1f) // Relegation
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.04f, 0.06f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val league = game.leagueState ?: return

        val headerH = 70f
        val tableTop = h - headerH - 110f
        val tableBottom = 175f
        val rowH = 40f
        val sorted = league.standings.sortedWith(
            compareByDescending<StandingsRow> { it.points }.thenByDescending { it.gd }.thenByDescending { it.gf }
        )
        val totalH = sorted.size * rowH
        val visibleH = (tableTop - tableBottom).coerceAtLeast(1f)
        maxScrollY = (totalH - visibleH).coerceAtLeast(0f)
        scrollY = scrollY.coerceIn(0f, maxScrollY)

        playRect.set(0f, 0f, 0f, 0f)

        // ===== SHAPES =====
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        roundedRect(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f,
            Color(0.16f, 0.22f, 0.32f, 1f))

        // Header strip (column titles) — subtle bar
        roundedRect(game.shapes, 20f, tableTop - 4f, w - 40f, 32f, 8f, Color(0.12f, 0.16f, 0.24f, 1f))

        // Rows
        sorted.forEachIndexed { i, row ->
            val rowBottom = tableTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH
            if (rowTop <= tableBottom || rowBottom >= tableTop) return@forEachIndexed

            val rank = i + 1
            val isPlayer = row.teamIdx == league.playerTeamIdx
            val clipBottom = maxOf(rowBottom, tableBottom)
            val clipTop = minOf(rowTop, tableTop)
            if (clipTop <= clipBottom) return@forEachIndexed

            val rowRectY = clipBottom + 2f
            val rowRectH = (clipTop - clipBottom) - 4f
            if (rowRectH < 8f) return@forEachIndexed

            // Row background
            if (isPlayer) {
                roundedRect(game.shapes, 20f, rowRectY, w - 40f, rowRectH, 8f, Color(0.18f, 0.30f, 0.48f, 0.85f))
            } else {
                roundedRect(game.shapes, 20f, rowRectY, w - 40f, rowRectH, 8f, Color(0.09f, 0.13f, 0.20f, 1f))
            }
            // Left zone stripe
            roundedRect(game.shapes, 20f, rowRectY, 6f, rowRectH, 3f, zoneColor(rank, sorted.size))
            // Team color chip
            roundedRect(game.shapes, 32f, rowRectY + rowRectH / 2f - 8f, 16f, 16f, 4f, row.team.primary)
        }

        // Scrollbar
        if (maxScrollY > 0f) {
            val trackX = w - 12f; val trackW = 5f
            val trackTop = tableTop; val trackBottom = tableBottom
            val trackH = trackTop - trackBottom
            val ratio = (visibleH / totalH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scrollY / maxScrollY).coerceIn(0f, 1f)
            val thumbY = trackTop - thumbH - travel * scrollRatio
            game.shapes.setColor(1f, 1f, 1f, 0.10f)
            game.shapes.rect(trackX, trackBottom, trackW, trackH)
            game.shapes.setColor(0.4f, 0.7f, 0.95f, 0.85f)
            game.shapes.rect(trackX, thumbY, trackW, thumbH)
        }

        // Play button
        val fixture = league.playerFixture()
        if (fixture != null) {
            playRect.set(w / 2f - 200f, 40f, 400f, 70f)
            game.shapes.setColor(0.4f, 0.85f, 0.5f, 1f)
            roundedRect(game.shapes, playRect.x - 2f, playRect.y - 2f,
                playRect.width + 4f, playRect.height + 4f, 16f, Color(0.4f, 0.85f, 0.5f, 1f))
            roundedRect(game.shapes, playRect.x, playRect.y, playRect.width, playRect.height, 14f,
                Color(0.2f, 0.7f, 0.3f, 1f))
        }

        game.shapes.end()

        // ===== TEXT =====
        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered(league.name, w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backRect.height / 2f, 1.4f, Color.WHITE)

        // Round pill top right
        drawRight("ROUND ${league.currentRound + 1} / ${league.fixtures.size}",
            w - 40f, h - headerH / 2f, 1.05f, Color(0.85f, 0.7f, 0.15f, 1f))

        // Column headers
        val colX = floatArrayOf(40f, 130f, 780f, 850f, 910f, 970f, 1040f, 1110f, 1180f, 1230f)
        val colLbls = listOf("#", "TEAM", "P", "W", "D", "L", "GF", "GA", "GD", "PTS")
        game.font.data.setScale(0.85f)
        game.font.color = Color(0.6f, 0.7f, 0.85f, 1f)
        colLbls.forEachIndexed { i, lbl ->
            layout.setText(game.font, lbl)
            val x = if (i < 2) colX[i] else colX[i] - layout.width / 2f
            game.font.draw(game.batch, layout, x, tableTop + 12f)
        }

        // Rows text
        sorted.forEachIndexed { i, row ->
            val rowBottom = tableTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH
            if (rowTop <= tableBottom || rowBottom >= tableTop) return@forEachIndexed
            val clipBottom = maxOf(rowBottom, tableBottom)
            val clipTop = minOf(rowTop, tableTop)
            if (clipTop - clipBottom < 12f) return@forEachIndexed

            val rank = i + 1
            val isPlayer = row.teamIdx == league.playerTeamIdx
            val textY = (clipBottom + clipTop) / 2f

            // Rank
            drawCentered("$rank", colX[0], textY, 1f, zoneColor(rank, sorted.size))
            // Team name
            game.font.data.setScale(1f)
            game.font.color = if (isPlayer) Color.WHITE else Color(0.92f, 0.96f, 1f, 1f)
            layout.setText(game.font, fitText(row.team.name, 620f, 1f))
            game.font.draw(game.batch, layout, colX[1], textY + layout.height / 2f)

            // Stats
            val vals = listOf("${row.played}", "${row.won}", "${row.drawn}", "${row.lost}", "${row.gf}", "${row.ga}", "${row.gd}", "${row.points}")
            vals.forEachIndexed { j, v ->
                game.font.color = if (j == 7) Color(1f, 0.86f, 0.35f, 1f) else Color(0.92f, 0.96f, 1f, 1f)
                game.font.data.setScale(if (j == 7) 1.05f else 0.95f)
                layout.setText(game.font, v)
                game.font.draw(game.batch, layout, colX[j + 2] - layout.width / 2f, textY + layout.height / 2f)
            }
        }

        // Fixture + button label
        if (fixture != null) {
            val playerIdx = league.playerTeamIdx
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val oppTeam = league.teams[oppIdx]
            val playerTeam = league.teams[playerIdx]
            drawCentered("NEXT: ${playerTeam.name} vs ${oppTeam.name}", w / 2f, 130f, 1.15f, Color.WHITE)
            drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                playRect.y + playRect.height / 2f, 1.35f, Color.WHITE)
        }

        game.batch.end()
    }

    // -------- helpers --------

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
