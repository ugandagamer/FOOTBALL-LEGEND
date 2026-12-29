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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class LeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val playRect = Rectangle()

    private var scrollY = 0f
    private var maxScrollY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downScrollY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null

    private val headerH = 70f
    private val margin = 20f
    private val tableBottom = 175f

    override fun show() {
        val league = game.leagueState ?: run {
            game.setScreen(MenuScreen(game))
            return
        }

        scrollY = 0f
        maxScrollY = 0f
        touchMoved = false
        downAction = null
        pressedKey = null

        game.lastResult?.let { result ->
            applyResult(league, result)
            game.lastResult = null
        }

        if (league.isComplete()) {
            val sorted = league.standings.sortedWith(
                compareByDescending<StandingsRow> { it.points }
                    .thenByDescending { it.gd }
                    .thenByDescending { it.gf }
            )
            if (sorted.firstOrNull()?.teamIdx == league.playerTeamIdx) {
                game.career.leagueTitles++
            }
            val champion = sorted.firstOrNull()?.team?.name ?: "Unknown"
            game.setScreen(
                SeasonEndScreen(game, sorted.map { it.team.name }, champion, league.name)
            )
            return
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                downScrollY = scrollY
                touchMoved = false
                downAction = null
                pressedKey = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { game.setScreen(MenuScreen(game)) }
                    return true
                }
                if (playRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "play"
                    downAction = { startNextMatch() }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                val dx = abs(tmp.x - downX)
                val dy = abs(tmp.y - downY)
                if (dx > 8f || dy > 8f) {
                    touchMoved = true
                    pressedKey = null
                }
                if (dy > dx && maxScrollY > 0f) {
                    scrollY = (downScrollY + (tmp.y - downY)).coerceIn(0f, maxScrollY)
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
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
        if (league.currentRound >= league.fixtures.size) return
        val fixture = league.playerFixture() ?: return
        val homeIdx = fixture.first
        val awayIdx = fixture.second
        val playerIdx = league.playerTeamIdx

        val playerScore = result.homeScore
        val oppScore = result.awayScore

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
        row.played++
        row.gf += gf
        row.ga += ga
        when {
            gf > ga -> row.won++
            gf < ga -> row.lost++
            else -> row.drawn++
        }
    }

    private fun simulateMatch(a: Team, b: Team): Pair<Int, Int> {
        val aStr = a.overall + Random.nextInt(-5, 6)
        val bStr = b.overall + Random.nextInt(-5, 6)
        val ag = Random.nextInt(0, 4)
        val bg = Random.nextInt(0, 4)
        return if (ag == bg) {
            if (aStr >= bStr) (ag + 1) to bg else ag to (bg + 1)
        } else ag to bg
    }

    private fun zoneColor(rank: Int, total: Int): Color = when {
        rank <= 4 -> Color(0.28f, 0.62f, 1f, 1f)
        rank == 5 -> Color(1f, 0.55f, 0.15f, 1f)
        rank == 6 -> Color(0.35f, 0.85f, 0.45f, 1f)
        rank > total - 3 -> Color(0.9f, 0.25f, 0.25f, 1f)
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val league = game.leagueState ?: return

        val headerBarH = 34f
        val tableTop = h - headerH - 110f
        val rowsTop = tableTop - headerBarH
        val rowH = 40f

        val sorted = league.standings.sortedWith(
            compareByDescending<StandingsRow> { it.points }
                .thenByDescending { it.gd }
                .thenByDescending { it.gf }
        )
        val totalH = sorted.size * rowH
        val visibleH = (rowsTop - tableBottom).coerceAtLeast(1f)
        maxScrollY = (totalH - visibleH).coerceAtLeast(0f)
        scrollY = scrollY.coerceIn(0f, maxScrollY)

        playRect.set(0f, 0f, 0f, 0f)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        val fixture = league.playerFixture()
        val hasFixture = fixture != null

        // Column layout
        val rankCx = margin + 32f       // 52
        val crestCx = margin + 68f      // 88
        val teamX = margin + 92f        // 112
        val statCols = floatArrayOf(780f, 850f, 910f, 970f, 1040f, 1110f, 1180f, 1230f)
        val statLbls = listOf("P", "W", "D", "L", "GF", "GA", "GD", "PTS")

        val fixCardH = 54f
        val fixCardY = 100f
        val fixtureCrestR = 14f
        val leftCrestX = margin + 30f
        val rightCrestX = w - margin - 30f

        val backPressed = pressedKey == "back"
        val playPressed = pressedKey == "play"
        val backYOff = if (backPressed) -2f else 0f
        val playYOff = if (playPressed) -3f else 0f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        // Column header bar
        Ui.roundedRectFilled(game.shapes, margin, tableTop, w - margin * 2f, headerBarH, 10f,
            Color(0.05f, 0.08f, 0.14f, 0.94f))
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(margin + 14f, tableTop, w - margin * 2f - 28f, 2f)

        // Rows
        sorted.forEachIndexed { i, row ->
            val rowBottom = rowsTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH
            if (rowTop <= tableBottom || rowBottom >= rowsTop) return@forEachIndexed
            val clipBottom = maxOf(rowBottom, tableBottom)
            val clipTop = minOf(rowTop, rowsTop)
            if (clipTop - clipBottom < 10f) return@forEachIndexed

            val rowY = clipBottom + 2f
            val rowHh = (clipTop - clipBottom) - 4f
            if (rowHh < 8f) return@forEachIndexed

            val rank = i + 1
            val isPlayer = row.teamIdx == league.playerTeamIdx
            val bgCol = if (isPlayer) Color(0.16f, 0.28f, 0.48f, 1f) else Color(0.08f, 0.12f, 0.20f, 1f)
            val border = if (isPlayer) Palette.ACCENT_GOLD else Color(0f, 0f, 0f, 0f)

            if (isPlayer) {
                Ui.shadow(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, 0.30f)
                Ui.roundedRectBordered(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f,
                    bgCol, border, 2f)
            } else {
                Ui.roundedRectFilled(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f, bgCol)
            }

            // Zone strip
            val zoneCol = if (isPlayer) Palette.ACCENT_GOLD else zoneColor(rank, sorted.size)
            Ui.roundedRectFilled(game.shapes, margin + 4f, rowY + 4f, 6f, rowHh - 8f, 3f, zoneCol)

            // Rank badge
            val badgeCy = rowY + rowHh / 2f
            game.shapes.color = zoneCol
            game.shapes.circle(rankCx, badgeCy, 15f, 24)
            game.shapes.color = Color(1f, 1f, 1f, 0.14f)
            game.shapes.circle(rankCx, badgeCy + 5f, 10f, 20)

            // Crest badge
            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(crestCx, badgeCy, 15f, 24)
            game.shapes.color = row.team.primary
            game.shapes.circle(crestCx, badgeCy, 13f, 24)
            game.shapes.color = Color(1f, 1f, 1f, 0.14f)
            game.shapes.circle(crestCx, badgeCy + 6f, 10f, 20)
        }

        // Scrollbar
        if (maxScrollY > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackH = (rowsTop - tableBottom).coerceAtLeast(1f)
            val ratio = (visibleH / totalH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scrollY / maxScrollY).coerceIn(0f, 1f)
            val thumbY = rowsTop - thumbH - travel * scrollRatio
            Ui.roundedRectFilled(game.shapes, trackX, tableBottom, trackW, trackH, trackW / 2f,
                Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f,
                Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        // Fixture card + play button
        if (hasFixture && fixture != null) {
            val playerIdx = league.playerTeamIdx
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val playerTeam = league.teams[playerIdx]
            val oppTeam = league.teams[oppIdx]
            val centerY = fixCardY + fixCardH / 2f

            Ui.shadow(game.shapes, margin, fixCardY, w - margin * 2f, fixCardH, 12f, 0.32f)
            Ui.roundedRectBordered(game.shapes, margin, fixCardY, w - margin * 2f, fixCardH, 12f,
                Palette.SURFACE, Palette.BORDER, 2f)

            // Crests
            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(leftCrestX, centerY, fixtureCrestR + 2f, 20)
            game.shapes.color = playerTeam.primary
            game.shapes.circle(leftCrestX, centerY, fixtureCrestR, 20)

            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(rightCrestX, centerY, fixtureCrestR + 2f, 20)
            game.shapes.color = oppTeam.primary
            game.shapes.circle(rightCrestX, centerY, fixtureCrestR, 20)

            // Play button
            playRect.set(w / 2f - 200f, 30f, 400f, 64f)
            val topCol = if (playPressed) Color(0.16f, 0.58f, 0.24f, 1f)
                         else Color(0.24f, 0.76f, 0.34f, 1f)
            val botCol = if (playPressed) Color(0.10f, 0.44f, 0.18f, 1f)
                         else Color(0.14f, 0.56f, 0.22f, 1f)
            Ui.shadow(game.shapes, playRect.x, playRect.y + playYOff,
                playRect.width, playRect.height, 14f,
                if (playPressed) 0.15f else 0.35f)
            roundedGradient(game.shapes, playRect.x, playRect.y + playYOff,
                playRect.width, playRect.height, 14f, topCol, botCol, 12)
        }

        // Header bar
        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        // Back button
        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
                     else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Column headers
        drawCentered("#", rankCx, tableTop + headerBarH / 2f, 0.85f, Palette.TEXT_MUTED)
        drawLeft("TEAM", teamX, tableTop + headerBarH / 2f, 0.85f, Palette.TEXT_MUTED)
        statLbls.forEachIndexed { i, lbl ->
            drawCentered(lbl, statCols[i], tableTop + headerBarH / 2f, 0.85f, Palette.TEXT_MUTED)
        }

        // Rows
        sorted.forEachIndexed { i, row ->
            val rowBottom = rowsTop - (i + 1) * rowH + scrollY
            val rowTop = rowBottom + rowH
            if (rowTop <= tableBottom || rowBottom >= rowsTop) return@forEachIndexed
            val clipBottom = maxOf(rowBottom, tableBottom)
            val clipTop = minOf(rowTop, rowsTop)
            if (clipTop - clipBottom < 12f) return@forEachIndexed

            val rank = i + 1
            val isPlayer = row.teamIdx == league.playerTeamIdx
            val textY = (clipBottom + clipTop) / 2f

            // Rank number on badge (dark text for readability on bright colors)
            drawCentered("$rank", rankCx, textY, 0.95f, Color(0.06f, 0.08f, 0.12f, 1f))

            // Crest short name
            val shortBright = row.team.primary.r + row.team.primary.g + row.team.primary.b
            val shortTextCol = if (shortBright > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f)
                               else Color.WHITE
            drawCentered(row.team.short, crestCx, textY, 0.62f, shortTextCol)

            // Team name
            val nameFit = fitText(row.team.name, statCols[0] - teamX - 40f, 0.95f)
            drawLeft(nameFit, teamX, textY, 0.95f,
                if (isPlayer) Palette.ACCENT_GOLD else Color.WHITE)

            // Stats
            val vals = listOf(
                "${row.played}", "${row.won}", "${row.drawn}", "${row.lost}",
                "${row.gf}", "${row.ga}", "${row.gd}"
            )
            vals.forEachIndexed { j, v ->
                drawCentered(v, statCols[j], textY, 0.85f, Color(0.92f, 0.96f, 1f, 1f))
            }
            // Points in gold
            drawCentered("${row.points}", statCols[7], textY, 1.05f, Palette.ACCENT_GOLD)
        }

        // Fixture card text
        if (hasFixture && fixture != null) {
            val playerIdx = league.playerTeamIdx
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val playerTeam = league.teams[playerIdx]
            val oppTeam = league.teams[oppIdx]
            val centerY = fixCardY + fixCardH / 2f

            // Short names on crests
            val playerBright = playerTeam.primary.r + playerTeam.primary.g + playerTeam.primary.b
            drawCentered(playerTeam.short, leftCrestX, centerY, 0.62f,
                if (playerBright > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)
            val oppBright = oppTeam.primary.r + oppTeam.primary.g + oppTeam.primary.b
            drawCentered(oppTeam.short, rightCrestX, centerY, 0.62f,
                if (oppBright > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)

            // Team names
            val availW = (w / 2f) - leftCrestX - 40f
            drawLeft(fitText(playerTeam.name, availW, 0.95f),
                leftCrestX + 22f, centerY, 0.95f, Color.WHITE)
            drawRight(fitText(oppTeam.name, availW, 0.95f),
                rightCrestX - 22f, centerY, 0.95f, Color.WHITE)

            // VS in middle
            drawCentered("VS", w / 2f, centerY, 1.15f, Palette.ACCENT_GOLD)

            // Play button label
            drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                playRect.y + playYOff + playRect.height / 2f, 1.35f, Color.WHITE)
        }

        // Header title
        drawCentered(league.name, w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawRight("ROUND ${league.currentRound + 1} / ${league.fixtures.size}",
            w - 40f, h - headerH / 2f, 1.05f, Palette.ACCENT_GOLD)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Color.WHITE)

        // Reset font
        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    // -------- helpers --------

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

class SeasonEndScreen(
    private val game: UdlGame,
    private val finalOrder: List<String>,
    private val champion: String,
    private val compName: String
) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val continueRect = Rectangle()

    private var continuePressed = false
    private var downX = 0f
    private var downY = 0f
    private var touchMoved = false

    override fun show() {
        continuePressed = false
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                continuePressed = continueRect.contains(tmp.x, tmp.y)
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    continuePressed = false
                }
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (continuePressed && !touchMoved) {
                    game.leagueState = null
                    game.masterLeague = null
                    game.setScreen(MenuScreen(game))
                }
                continuePressed = false
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 30f

        // Podium geometry — 1st centered, 2nd left, 3rd right
        val podiumBaseY = h - 300f
        val podiumH1 = 190f
        val podiumH2 = 140f
        val podiumH3 = 110f
        val pW = (w - margin * 2f - 40f) / 3f
        val p2X = margin
        val p1X = margin + pW + 20f
        val p3X = margin + 2f * (pW + 20f)

        // Banner
        val bannerY = h - 130f
        val bannerH = 74f

        // Standings panel
        val panelY = 110f
        val panelH = podiumBaseY - panelY - 10f
        val half = (finalOrder.size + 1) / 2
        val rowH = min(28f, (panelH - 70f) / half.coerceAtLeast(1))
        val topY = panelY + panelH - 52f
        val leftX = margin + 24f
        val rightX = w / 2f + 24f
        val maxW = w / 2f - margin - 60f

        // Pre-computed champion highlight row
        val champRectX = leftX - 12f
        val champRectY = topY - 22f
        val champRectW = maxW + 24f
        val champRectH = rowH - 4f

        // Continue button
        continueRect.set(w / 2f - 200f, 30f, 400f, 64f)
        val continueYOff = if (continuePressed) -3f else 0f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        // Champion banner
        Ui.shadow(game.shapes, margin, bannerY, w - margin * 2f, bannerH, 16f, 0.45f)
        roundedGradient(
            game.shapes, margin, bannerY, w - margin * 2f, bannerH, 16f,
            Color(1f, 0.85f, 0.35f, 1f), Color(0.75f, 0.5f, 0.1f, 1f), 14
        )

        // Podium 2nd (left)
        Ui.shadow(game.shapes, p2X, podiumBaseY, pW, podiumH2, 14f, 0.38f)
        roundedGradient(
            game.shapes, p2X, podiumBaseY, pW, podiumH2, 14f,
            Color(0.85f, 0.9f, 0.95f, 1f), Color(0.55f, 0.62f, 0.72f, 1f), 14
        )
        // Podium 3rd (right)
        Ui.shadow(game.shapes, p3X, podiumBaseY, pW, podiumH3, 14f, 0.38f)
        roundedGradient(
            game.shapes, p3X, podiumBaseY, pW, podiumH3, 14f,
            Color(0.85f, 0.58f, 0.32f, 1f), Color(0.55f, 0.35f, 0.15f, 1f), 14
        )
        // Podium 1st (center, tallest)
        Ui.shadow(game.shapes, p1X, podiumBaseY, pW, podiumH1, 14f, 0.42f)
        roundedGradient(
            game.shapes, p1X, podiumBaseY, pW, podiumH1, 14f,
            Color(1f, 0.85f, 0.35f, 1f), Color(0.75f, 0.5f, 0.1f, 1f), 14
        )

        // Full standings panel
        Ui.shadow(game.shapes, margin, panelY, w - margin * 2f, panelH, 16f, 0.40f)
        Ui.roundedRectBordered(game.shapes, margin, panelY, w - margin * 2f, panelH, 14f,
            Palette.SURFACE, Palette.BORDER, 2f)

        // Column separator
        game.shapes.color = Color(1f, 1f, 1f, 0.10f)
        game.shapes.rect(w / 2f - 1f, panelY + 20f, 2f, panelH - 40f)

        // Champion highlight row (pre-computed position)
        if (finalOrder.isNotEmpty()) {
            Ui.roundedRectFilled(game.shapes, champRectX, champRectY, champRectW, champRectH, 6f,
                Color(1f, 0.85f, 0.35f, 0.28f))
        }

        // CONTINUE button
        val topCol = if (continuePressed) Color(0.16f, 0.58f, 0.24f, 1f)
                     else Color(0.24f, 0.76f, 0.34f, 1f)
        val botCol = if (continuePressed) Color(0.10f, 0.44f, 0.18f, 1f)
                     else Color(0.14f, 0.56f, 0.22f, 1f)
        Ui.shadow(game.shapes, continueRect.x, continueRect.y + continueYOff,
            continueRect.width, continueRect.height, 14f,
            if (continuePressed) 0.15f else 0.35f)
        roundedGradient(game.shapes, continueRect.x, continueRect.y + continueYOff,
            continueRect.width, continueRect.height, 14f, topCol, botCol, 12)

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Competition title
        drawCentered("$compName  ·  FINAL", w / 2f, h - 40f, 1.5f, Color.WHITE)

        // Banner text
        drawCentered("CHAMPIONS", w / 2f, bannerY + bannerH - 20f, 0.95f,
            Color(0.15f, 0.1f, 0.02f, 1f))
        drawCentered(fitText(champion.uppercase(), w - margin * 2f - 100f, 1.6f),
            w / 2f, bannerY + 26f, 1.6f, Color(0.15f, 0.1f, 0.02f, 1f))

        // Podium labels
        val first = finalOrder.getOrNull(0) ?: ""
        val second = finalOrder.getOrNull(1) ?: ""
        val third = finalOrder.getOrNull(2) ?: ""
        drawPodium(p2X, podiumBaseY, pW, podiumH2, "2ND", second, Color(0.10f, 0.13f, 0.20f, 1f))
        drawPodium(p3X, podiumBaseY, pW, podiumH3, "3RD", third, Color(0.15f, 0.08f, 0.02f, 1f))
        drawPodium(p1X, podiumBaseY, pW, podiumH1, "1ST", first, Color(0.15f, 0.1f, 0.02f, 1f))

        // Full standings title
        drawCentered("FULL STANDINGS", w / 2f, panelY + panelH - 22f, 1.05f, Palette.ACCENT_GOLD)

        // Standings rows (champion highlight already drawn in shapes pass)
        finalOrder.forEachIndexed { i, name ->
            val col = if (i >= half) 1 else 0
            val rowInCol = if (col == 0) i else i - half
            val x = if (col == 0) leftX else rightX
            val y = topY - rowInCol * rowH
            if (y < panelY + 20f) return@forEachIndexed

            val rankColor = when (i) {
                0 -> Color(1f, 0.86f, 0.35f, 1f)
                1 -> Color(0.85f, 0.9f, 0.95f, 1f)
                2 -> Color(0.85f, 0.58f, 0.32f, 1f)
                else -> Color(0.65f, 0.75f, 0.88f, 1f)
            }
            drawLeft("${i + 1}", x, y, 0.95f, rankColor)
            drawLeft(fitText(name, maxW - 30f, 0.90f), x + 30f, y, 0.90f,
                if (i == 0) Color(1f, 0.92f, 0.6f, 1f) else Color.WHITE)
        }

        // Continue button label
        drawCentered("CONTINUE", continueRect.x + continueRect.width / 2f,
            continueRect.y + continueYOff + continueRect.height / 2f, 1.35f, Color.WHITE)

        // Reset font
        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawPodium(
        x: Float, baseY: Float, w: Float, h: Float,
        rank: String, name: String, textColor: Color
    ) {
        drawCentered(rank, x + w / 2f, baseY + h - 26f, 1.5f, textColor)
        drawCentered(fitText(name, w - 24f, 1.05f),
            x + w / 2f, baseY + h / 2f, 1.05f, textColor)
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

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
