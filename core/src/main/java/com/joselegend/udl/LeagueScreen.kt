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
            SaveManager.saveLeague(game)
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
                SaveManager.saveCareer(game)
            }
            val sortedTeams = sorted.map { it.team }
            val champion = sortedTeams.firstOrNull()?.name ?: "Unknown"
            game.setScreen(
                SeasonEndScreen(game, sortedTeams, champion, league.name)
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

        game.setScreen(LineupScreen(game))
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

    private fun medalColor(rank: Int): Color = when (rank) {
        1 -> Color(1f, 0.84f, 0.25f, 1f)
        2 -> Color(0.85f, 0.88f, 0.92f, 1f)
        3 -> Color(0.82f, 0.58f, 0.36f, 1f)
        else -> Color(0.35f, 0.42f, 0.55f, 1f)
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    override fun render(delta: Float) {
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val league = game.leagueState ?: return

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "league.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.60f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("league.png") != null
        val headerBarH = 34f
        val infoH = 58f
        val cardGap = 12f
        val cardW = ((w - margin * 2f - cardGap * 3f) / 4f).coerceAtLeast(100f)

        val infoY = h - headerH - 8f - infoH
        val card1X = margin
        val card2X = card1X + cardW + cardGap
        val card3X = card2X + cardW + cardGap
        val card4X = card3X + cardW + cardGap

        val tableTop = infoY - 8f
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

        val playerIdx = league.playerTeamIdx
        val playerTeam = league.teams[playerIdx]
        val userRank = sorted.indexOfFirst { it.teamIdx == playerIdx } + 1
        val userRow = sorted.getOrNull((userRank - 1).coerceAtLeast(0))

        playRect.set(0f, 0f, 0f, 0f)
        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        val fixture = league.playerFixture()
        val hasFixture = fixture != null

        // Column layout for standings
        val rankCx = margin + 32f
        val crestCx = margin + 68f
        val teamX = margin + 92f
        val statCols = floatArrayOf(780f, 850f, 910f, 970f, 1040f, 1110f, 1180f, 1230f)
        val statLbls = listOf("P", "W", "D", "L", "GF", "GA", "GD", "PTS")

        val fixCardH = 54f
        val fixCardY = 100f
        val fixtureCrestR = 15f
        val leftCrestX = margin + 32f
        val rightCrestX = w - margin - 32f

        val backPressed = pressedKey == "back"
        val playPressed = pressedKey == "play"
        val backYOff = if (backPressed) -2f else 0f
        val playYOff = if (playPressed) -3f else 0f

        val headerCrestCx = w - 44f
        val headerCrestCy = h - headerH / 2f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(
                game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
            )
        }

        // 4 info cards
        Ui.shadow(game.shapes, card1X, infoY, cardW, infoH, 12f, 0.30f)
        Ui.roundedRectBordered(game.shapes, card1X, infoY, cardW, infoH, 12f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, card1X + 6f, infoY + 10f, 6f, infoH - 20f, 3f,
            Color(0.3f, 0.62f, 1f, 1f))

        Ui.shadow(game.shapes, card2X, infoY, cardW, infoH, 12f, 0.30f)
        Ui.roundedRectBordered(game.shapes, card2X, infoY, cardW, infoH, 12f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, card2X + 6f, infoY + 10f, 6f, infoH - 20f, 3f,
            Palette.ACCENT_GOLD)

        Ui.shadow(game.shapes, card3X, infoY, cardW, infoH, 12f, 0.30f)
        Ui.roundedRectBordered(game.shapes, card3X, infoY, cardW, infoH, 12f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, card3X + 6f, infoY + 10f, 6f, infoH - 20f, 3f,
            Color(0.3f, 0.85f, 0.55f, 1f))

        Ui.shadow(game.shapes, card4X, infoY, cardW, infoH, 12f, 0.30f)
        Ui.roundedRectBordered(game.shapes, card4X, infoY, cardW, infoH, 12f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, card4X + 6f, infoY + 10f, 6f, infoH - 20f, 3f,
            Color(0.85f, 0.5f, 0.95f, 1f))

        // Table column header bar
        Ui.roundedRectFilled(game.shapes, margin, rowsTop, w - margin * 2f, headerBarH, 10f,
            Color(0.05f, 0.08f, 0.14f, 0.94f))
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(margin + 14f, rowsTop, w - margin * 2f - 28f, 2f)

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

            val zoneCol = if (isPlayer) Palette.ACCENT_GOLD else zoneColor(rank, sorted.size)
            Ui.roundedRectFilled(game.shapes, margin + 4f, rowY + 4f, 6f, rowHh - 8f, 3f, zoneCol)

            val badgeCy = rowY + rowHh / 2f
            val rankCol = if (rank <= 3) medalColor(rank) else zoneCol
            game.shapes.color = Color(1f, 1f, 1f, 0.22f)
            game.shapes.circle(rankCx, badgeCy, 15f, 24)
            game.shapes.color = rankCol
            game.shapes.circle(rankCx, badgeCy, 13f, 24)

            if (ScreenArt.getTeamBadge(row.team.name, row.team.short) == null) {
                game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                game.shapes.circle(crestCx, badgeCy, 15f, 24)
                game.shapes.color = row.team.primary
                game.shapes.circle(crestCx, badgeCy, 13f, 24)
            }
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
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val oppTeam = league.teams[oppIdx]
            val centerY = fixCardY + fixCardH / 2f

            Ui.shadow(game.shapes, margin, fixCardY, w - margin * 2f, fixCardH, 12f, 0.32f)
            Ui.roundedRectBordered(game.shapes, margin, fixCardY, w - margin * 2f, fixCardH, 12f,
                Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, margin + 3f, fixCardY + 8f, 4f, fixCardH - 16f, 2f,
                Palette.ACCENT_GOLD)

            if (ScreenArt.getTeamBadge(playerTeam.name, playerTeam.short) == null) {
                game.shapes.color = Color(1f, 1f, 1f, 0.25f)
                game.shapes.circle(leftCrestX, centerY, fixtureCrestR + 3f, 22)
                game.shapes.color = playerTeam.primary
                game.shapes.circle(leftCrestX, centerY, fixtureCrestR, 22)
            }
            if (ScreenArt.getTeamBadge(oppTeam.name, oppTeam.short) == null) {
                game.shapes.color = Color(1f, 1f, 1f, 0.25f)
                game.shapes.circle(rightCrestX, centerY, fixtureCrestR + 3f, 22)
                game.shapes.color = oppTeam.primary
                game.shapes.circle(rightCrestX, centerY, fixtureCrestR, 22)
            }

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

        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
                     else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        if (ScreenArt.getTeamBadge(playerTeam.name, playerTeam.short) == null) {
            game.shapes.color = Color(1f, 1f, 1f, 0.25f)
            game.shapes.circle(headerCrestCx, headerCrestCy, 24f, 26)
            game.shapes.color = playerTeam.primary
            game.shapes.circle(headerCrestCx, headerCrestCy, 21f, 26)
        }

        game.shapes.end()

        // ============ ART + TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Info cards text
        drawLeft("LEAGUE", card1X + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
        drawLeft(fitText(league.name, cardW - 32f, 0.88f),
            card1X + 22f, infoY + 18f, 0.88f, Palette.TEXT_PRIMARY)

        drawLeft("ROUND", card2X + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
        drawLeft("${league.currentRound + 1} / ${league.fixtures.size}",
            card2X + 22f, infoY + 18f, 1.05f, Palette.TEXT_PRIMARY)

        drawLeft("POSITION", card3X + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
        drawLeft("#$userRank", card3X + 22f, infoY + 18f, 1.15f, Palette.ACCENT_GOLD)

        drawLeft("POINTS", card4X + 22f, infoY + infoH - 16f, 0.68f, Palette.TEXT_MUTED)
        drawLeft("${userRow?.points ?: 0}", card4X + 22f, infoY + 18f, 1.15f, Palette.TEXT_PRIMARY)

        // Column headers
        drawCentered("#", rankCx, rowsTop + headerBarH / 2f, 0.82f, Palette.TEXT_MUTED)
        drawLeft("TEAM", teamX, rowsTop + headerBarH / 2f, 0.82f, Palette.TEXT_MUTED)
        statLbls.forEachIndexed { i, lbl ->
            drawCentered(lbl, statCols[i], rowsTop + headerBarH / 2f, 0.82f, Palette.TEXT_MUTED)
        }

        // Rows art + text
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

            val rankCol = if (rank <= 3) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
            drawCentered("$rank", rankCx, textY, 0.95f, rankCol)

            val drewBadge = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = row.team.name,
                cx = crestCx,
                cy = textY,
                r = 14f,
                shortCode = row.team.short
            )
            if (!drewBadge) {
                drawCentered(row.team.short, crestCx, textY, 0.58f, contrastText(row.team.primary))
            }

            val nameFit = fitText(row.team.name, statCols[0] - teamX - 40f, 0.95f)
            drawLeft(nameFit, teamX, textY, 0.95f,
                if (isPlayer) Palette.ACCENT_GOLD else Color.WHITE)

            val gdStr = if (row.gd >= 0) "+${row.gd}" else "${row.gd}"
            val vals = listOf(
                "${row.played}", "${row.won}", "${row.drawn}", "${row.lost}",
                "${row.gf}", "${row.ga}", gdStr
            )
            vals.forEachIndexed { j, v ->
                drawCentered(v, statCols[j], textY, 0.85f, Color(0.92f, 0.96f, 1f, 1f))
            }
            drawCentered("${row.points}", statCols[7], textY, 1.05f, Palette.ACCENT_GOLD)
        }

        // Fixture art + text
        if (hasFixture && fixture != null) {
            val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
            val oppTeam = league.teams[oppIdx]
            val isPlayerHome = fixture.first == playerIdx
            val centerY = fixCardY + fixCardH / 2f

            val drewHome = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = playerTeam.name,
                cx = leftCrestX,
                cy = centerY,
                r = fixtureCrestR,
                shortCode = playerTeam.short
            )
            if (!drewHome) {
                drawCentered(playerTeam.short, leftCrestX, centerY, 0.60f, contrastText(playerTeam.primary))
            }

            val drewAway = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = oppTeam.name,
                cx = rightCrestX,
                cy = centerY,
                r = fixtureCrestR,
                shortCode = oppTeam.short
            )
            if (!drewAway) {
                drawCentered(oppTeam.short, rightCrestX, centerY, 0.60f, contrastText(oppTeam.primary))
            }

            val availW = (w / 2f) - leftCrestX - 50f
            drawLeft(fitText(playerTeam.name, availW, 0.92f),
                leftCrestX + 26f, centerY + 6f, 0.92f, Color.WHITE)
            drawLeft(if (isPlayerHome) "HOME" else "AWAY",
                leftCrestX + 26f, centerY - 14f, 0.62f, Palette.TEXT_MUTED)

            drawRight(fitText(oppTeam.name, availW, 0.92f),
                rightCrestX - 26f, centerY + 6f, 0.92f, Color.WHITE)
            drawRight(if (isPlayerHome) "AWAY" else "HOME",
                rightCrestX - 26f, centerY - 14f, 0.62f, Palette.TEXT_MUTED)

            drawCentered("VS", w / 2f, centerY, 1.15f, Palette.ACCENT_GOLD)

            drawCentered("PLAY MATCH", playRect.x + playRect.width / 2f,
                playRect.y + playYOff + playRect.height / 2f, 1.35f, Color.WHITE)
        }

        // Header title + club info
        drawCentered("LEAGUE", w / 2f, h - headerH / 2f, 1.7f, Color.WHITE)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Color.WHITE)

        val drewHeaderBadge = ScreenArt.drawTeamBadge(
            batch = game.batch,
            teamName = playerTeam.name,
            cx = headerCrestCx,
            cy = headerCrestCy,
            r = 21f,
            shortCode = playerTeam.short
        )
        if (!drewHeaderBadge) {
            drawCentered(playerTeam.short, headerCrestCx, headerCrestCy, 0.60f, contrastText(playerTeam.primary))
        }
        drawRight(fitText(playerTeam.name, 240f, 0.90f), headerCrestCx - 30f, headerCrestCy + 11f,
            0.90f, Palette.TEXT_PRIMARY)
        drawRight("OVR ${playerTeam.overall}", headerCrestCx - 30f, headerCrestCy - 11f,
            0.68f, Palette.ACCENT_GOLD)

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
    private val finalOrder: List<Team>,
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
                    SaveManager.clearLeague()
                    game.setScreen(MenuScreen(game))
                }
                continuePressed = false
                return true
            }
        }
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    override fun render(delta: Float) {
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 30f

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "season_end.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.58f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("season_end.png") != null
        val podiumBaseY = h - 300f
        val podiumH1 = 190f
        val podiumH2 = 140f
        val podiumH3 = 110f
        val pW = (w - margin * 2f - 40f) / 3f
        val p2X = margin
        val p1X = margin + pW + 20f
        val p3X = margin + 2f * (pW + 20f)

        val bannerY = h - 130f
        val bannerH = 74f

        val panelY = 110f
        val panelH = podiumBaseY - panelY - 10f
        val half = (finalOrder.size + 1) / 2
        val rowH = min(28f, (panelH - 70f) / half.coerceAtLeast(1))
        val topY = panelY + panelH - 52f
        val leftX = margin + 24f
        val rightX = w / 2f + 24f
        val maxW = w / 2f - margin - 60f

        val champRectX = leftX - 12f
        val champRectY = topY - 22f
        val champRectW = maxW + 24f
        val champRectH = rowH - 4f

        continueRect.set(w / 2f - 200f, 30f, 400f, 64f)
        val continueYOff = if (continuePressed) -3f else 0f

        val first = finalOrder.getOrNull(0)
        val second = finalOrder.getOrNull(1)
        val third = finalOrder.getOrNull(2)

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(
                game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
            )
        }

        // Champion banner
        Ui.shadow(game.shapes, margin, bannerY, w - margin * 2f, bannerH, 16f, 0.45f)
        roundedGradient(
            game.shapes, margin, bannerY, w - margin * 2f, bannerH, 16f,
            Color(1f, 0.85f, 0.35f, 1f), Color(0.75f, 0.5f, 0.1f, 1f), 14
        )

        if (first != null && ScreenArt.getTeamBadge(first.name, first.short) == null) {
            val crestCx = margin + 48f
            val crestCy = bannerY + bannerH / 2f
            game.shapes.color = Color(1f, 1f, 1f, 0.35f)
            game.shapes.circle(crestCx, crestCy, 30f, 28)
            game.shapes.color = first.primary
            game.shapes.circle(crestCx, crestCy, 26f, 28)
        }

        // Podiums
        Ui.shadow(game.shapes, p2X, podiumBaseY, pW, podiumH2, 14f, 0.38f)
        roundedGradient(
            game.shapes, p2X, podiumBaseY, pW, podiumH2, 14f,
            Color(0.85f, 0.9f, 0.95f, 1f), Color(0.55f, 0.62f, 0.72f, 1f), 14
        )
        Ui.shadow(game.shapes, p3X, podiumBaseY, pW, podiumH3, 14f, 0.38f)
        roundedGradient(
            game.shapes, p3X, podiumBaseY, pW, podiumH3, 14f,
            Color(0.85f, 0.58f, 0.32f, 1f), Color(0.55f, 0.35f, 0.15f, 1f), 14
        )
        Ui.shadow(game.shapes, p1X, podiumBaseY, pW, podiumH1, 14f, 0.42f)
        roundedGradient(
            game.shapes, p1X, podiumBaseY, pW, podiumH1, 14f,
            Color(1f, 0.85f, 0.35f, 1f), Color(0.75f, 0.5f, 0.1f, 1f), 14
        )

        drawPodiumCrest(second, p2X + pW / 2f, podiumBaseY + podiumH2 - 72f, 30f)
        drawPodiumCrest(third, p3X + pW / 2f, podiumBaseY + podiumH3 - 68f, 26f)
        drawPodiumCrest(first, p1X + pW / 2f, podiumBaseY + podiumH1 - 78f, 34f)

        // Full standings panel
        Ui.shadow(game.shapes, margin, panelY, w - margin * 2f, panelH, 16f, 0.40f)
        Ui.roundedRectBordered(game.shapes, margin, panelY, w - margin * 2f, panelH, 14f,
            Palette.SURFACE, Palette.BORDER, 2f)

        game.shapes.color = Color(1f, 1f, 1f, 0.10f)
        game.shapes.rect(w / 2f - 1f, panelY + 20f, 2f, panelH - 40f)

        if (finalOrder.isNotEmpty()) {
            Ui.roundedRectFilled(game.shapes, champRectX, champRectY, champRectW, champRectH, 6f,
                Color(1f, 0.85f, 0.35f, 0.28f))
        }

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

        // ============ ART + TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("$compName  ·  FINAL", w / 2f, h - 40f, 1.5f, Color.WHITE)

        drawCentered("CHAMPIONS", w / 2f + 30f, bannerY + bannerH - 20f, 0.95f,
            Color(0.15f, 0.1f, 0.02f, 1f))
        drawCentered(fitText(champion.uppercase(), w - margin * 2f - 200f, 1.6f),
            w / 2f + 30f, bannerY + 26f, 1.6f, Color(0.15f, 0.1f, 0.02f, 1f))

        if (first != null) {
            val drewBannerBadge = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = first.name,
                cx = margin + 48f,
                cy = bannerY + bannerH / 2f,
                r = 26f,
                shortCode = first.short
            )
            if (!drewBannerBadge) {
                drawCentered(first.short, margin + 48f, bannerY + bannerH / 2f, 0.65f,
                    contrastText(first.primary))
            }
        }

        drawPodiumText(p2X, podiumBaseY, pW, podiumH2, "2ND", second?.name ?: "", Color(0.10f, 0.13f, 0.20f, 1f))
        drawPodiumText(p3X, podiumBaseY, pW, podiumH3, "3RD", third?.name ?: "", Color(0.15f, 0.08f, 0.02f, 1f))
        drawPodiumText(p1X, podiumBaseY, pW, podiumH1, "1ST", first?.name ?: "", Color(0.15f, 0.1f, 0.02f, 1f))

        if (second != null) {
            val cy = podiumBaseY + podiumH2 - 72f
            if (!ScreenArt.drawTeamBadge(game.batch, second.name, p2X + pW / 2f, cy, 30f, second.short)) {
                drawCentered(second.short, p2X + pW / 2f, cy, 0.65f, contrastText(second.primary))
            }
        }
        if (third != null) {
            val cy = podiumBaseY + podiumH3 - 68f
            if (!ScreenArt.drawTeamBadge(game.batch, third.name, p3X + pW / 2f, cy, 26f, third.short)) {
                drawCentered(third.short, p3X + pW / 2f, cy, 0.60f, contrastText(third.primary))
            }
        }
        if (first != null) {
            val cy = podiumBaseY + podiumH1 - 78f
            if (!ScreenArt.drawTeamBadge(game.batch, first.name, p1X + pW / 2f, cy, 34f, first.short)) {
                drawCentered(first.short, p1X + pW / 2f, cy, 0.72f, contrastText(first.primary))
            }
        }

        drawCentered("FULL STANDINGS", w / 2f, panelY + panelH - 22f, 1.05f, Palette.ACCENT_GOLD)

        finalOrder.forEachIndexed { i, team ->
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
            drawLeft(fitText(team.name, maxW - 30f, 0.90f), x + 30f, y, 0.90f,
                if (i == 0) Color(1f, 0.92f, 0.6f, 1f) else Color.WHITE)
        }

        drawCentered("CONTINUE", continueRect.x + continueRect.width / 2f,
            continueRect.y + continueYOff + continueRect.height / 2f, 1.35f, Color.WHITE)

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawPodiumCrest(team: Team?, cx: Float, cy: Float, r: Float) {
        if (team == null) return
        if (ScreenArt.getTeamBadge(team.name, team.short) != null) return
        game.shapes.color = Color(1f, 1f, 1f, 0.25f)
        game.shapes.circle(cx, cy, r + 3f, 24)
        game.shapes.color = team.primary
        game.shapes.circle(cx, cy, r, 24)
    }

    private fun drawPodiumText(
        x: Float, baseY: Float, w: Float, h: Float,
        rank: String, name: String, textColor: Color
    ) {
        drawCentered(rank, x + w / 2f, baseY + 22f, 1.15f, textColor)
        drawCentered(fitText(name, w - 24f, 0.90f),
            x + w / 2f, baseY + h - 130f, 0.90f, textColor)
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
