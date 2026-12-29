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

class MasterLeagueScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val backRect = Rectangle()
    private val transfersRect = Rectangle()
    private val squadRect = Rectangle()
    private val teamMgmtRect = Rectangle()
    private val playRect = Rectangle()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()
    private val leagueRects = mutableListOf<Pair<Rectangle, String>>()

    private var mode = 0
    private var selectedLeague: String? = null
    private var downX = 0f; private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 30f
    private val tileH = 80f
    private val tileGap = 12f
    private val cols = 2
    private val rowH = 34f
    private val tableBottom = 200f

    override fun show() {
        scroll.reset()
        pressedKey = null
        downAction = null
        val ml = game.masterLeague
        if (ml != null) {
            mode = 1; selectedLeague = null
            game.lastResult?.let { applyResult(ml.league, it); game.lastResult = null }
            if (ml.league.isComplete()) {
                val sorted = ml.league.standings.sortedWith(
                    compareByDescending<StandingsRow> { it.points }
                        .thenByDescending { it.gd }
                        .thenByDescending { it.gf }
                )
                if (sorted.firstOrNull()?.teamIdx == ml.league.playerTeamIdx) game.career.leagueTitles++
                val teams = ml.league.teams
                ml.league = Db.generateLeague(ml.league.name, teams, ml.league.playerTeamIdx)
                ml.seasonNumber++
            }
        } else { mode = 0; selectedLeague = null }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false; downAction = null; pressedKey = null
                scroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { handleBack() }
                    return true
                }
                if (mode == 1) {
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
                } else {
                    leagueRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second
                        pressedKey = "lg:$lg"
                        downAction = { selectedLeague = lg; scroll.reset() }
                        return true
                    }
                    teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val team = it.second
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

    private fun handleBack() {
        when {
            mode == 1 -> game.setScreen(MenuScreen(game))
            selectedLeague != null -> { selectedLeague = null; scroll.reset() }
            else -> game.setScreen(MenuScreen(game))
        }
    }

    private fun startMasterLeague(team: Team) {
        val lg = selectedLeague ?: "Premier League"
        val teams = Db.leagueTeams(lg, Int.MAX_VALUE)
        val playerIdx = teams.indexOf(team)
        if (playerIdx < 0) return
        val league = Db.generateLeague(lg, teams, playerIdx)
        game.masterLeague = MasterLeagueState(league, budget = 50_000_000, playerTeam = team)
        game.playerTeam = team
        game.playerSquad = null
        game.matchContext = MatchContext.MASTER_LEAGUE
        mode = 1; selectedLeague = null; scroll.reset()
    }

    private fun startNextMatch() {
        val ml = game.masterLeague ?: return
        val fixture = ml.league.playerFixture() ?: return
        val playerIdx = ml.league.playerTeamIdx
        val oppIdx = if (fixture.first == playerIdx) fixture.second else fixture.first
        game.playerTeam = ml.playerTeam
        game.opponentTeam = ml.league.teams[oppIdx]
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.matchContext = MatchContext.MASTER_LEAGUE
        game.setScreen(MatchScreen(game))
    }

    private fun applyResult(league: LeagueState, result: MatchResult) {
        if (league.currentRound >= league.fixtures.size) return
        val fixture = league.playerFixture() ?: return
        val homeIdx = fixture.first; val awayIdx = fixture.second; val playerIdx = league.playerTeamIdx
        val pScore = result.homeScore; val oScore = result.awayScore
        if (playerIdx == homeIdx) {
            applyToStanding(league.standings[homeIdx], pScore, oScore)
            applyToStanding(league.standings[awayIdx], oScore, pScore)
        } else {
            applyToStanding(league.standings[awayIdx], pScore, oScore)
            applyToStanding(league.standings[homeIdx], oScore, pScore)
        }
        val roundFixtures = league.fixtures[league.currentRound]
        for ((a, b) in roundFixtures) {
            if ((a == homeIdx && b == awayIdx) || (a == awayIdx && b == homeIdx)) continue
            val sa = kotlin.random.Random.nextInt(0, 4); val sb = kotlin.random.Random.nextInt(0, 4)
            applyToStanding(league.standings[a], sa, sb)
            applyToStanding(league.standings[b], sb, sa)
        }
        league.currentRound++
    }

    private fun applyToStanding(row: StandingsRow, gf: Int, ga: Int) {
        row.played++; row.gf += gf; row.ga += ga
        when { gf > ga -> row.won++; gf < ga -> row.lost++; else -> row.drawn++ }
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

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        val ml = game.masterLeague
        val lgName = selectedLeague
        val selectedLeagueTeams = if (mode == 0 && lgName != null) {
            Db.leagueTeams(lgName, Int.MAX_VALUE)
        } else emptyList()
        val mlSorted = if (mode == 1 && ml != null) {
            ml.league.standings.sortedWith(
                compareByDescending<StandingsRow> { it.points }
                    .thenByDescending { it.gd }
                    .thenByDescending { it.gf }
            )
        } else emptyList()
        val mlFixture = if (mode == 1 && ml != null) ml.league.playerFixture() else null
        val mlPlayerIdx = if (mode == 1 && ml != null) ml.league.playerTeamIdx else -1
        val mlPlayerRow = if (mlPlayerIdx >= 0) mlSorted.firstOrNull { it.teamIdx == mlPlayerIdx } else null
        val mlPlayerRankRaw = if (mlPlayerIdx >= 0) mlSorted.indexOfFirst { it.teamIdx == mlPlayerIdx } else -1
        val mlPlayerRank = if (mlPlayerRankRaw >= 0) mlPlayerRankRaw + 1 else 0

        // Dashboard geometry (computed before scroll metrics so dashTableTop is in scope)
        val dashInfoY = h - headerH - 30f - 60f
        val dashPosY = dashInfoY - 18f - 42f
        val dashTableTop = dashPosY - 20f
        val dashFixtureY = 125f
        val dashFixtureH = 56f
        val dashBtnY = 40f
        val btnGap = 12f
        val btnH = 70f
        val tBtnW = 180f
        val playBtnW = (w - margin * 2f - tBtnW * 3f - btnGap * 3f).coerceAtLeast(160f)
        val btn1X = margin
        val btn2X = btn1X + tBtnW + btnGap
        val btn3X = btn2X + tBtnW + btnGap
        val btn4X = btn3X + tBtnW + btnGap

        val budgetCardW = 280f
        val seasonCardW = 200f
        val seasonX = margin + budgetCardW + 15f
        val teamCardX = seasonX + seasonCardW + 15f
        val teamCardW = w - margin - teamCardX

        // Scroll metrics (declared once)
        var contentH = 0f
        var visibleH = 1f
        var trackBottom = 0f
        var trackTop = 0f
        var showScroll = false

        if (mode == 0 && lgName != null) {
            val listTop = h - headerH - 20f
            val teamsCount = selectedLeagueTeams.size
            val rows = (teamsCount + cols - 1) / cols
            contentH = rows * tileH + (rows - 1) * tileGap
            visibleH = (listTop - 20f).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = 20f
            trackTop = listTop
            showScroll = scroll.maxOffset > 0f
        } else if (mode == 1 && ml != null) {
            val rows = ml.league.standings.size
            contentH = rows * rowH
            visibleH = (dashTableTop - tableBottom).coerceAtLeast(1f)
            scroll.maxOffset = maxOf(0f, contentH - visibleH)
            scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)
            trackBottom = tableBottom
            trackTop = dashTableTop
            showScroll = scroll.maxOffset > 0f
        } else {
            scroll.maxOffset = 0f
            scroll.offset = 0f
        }

        leagueRects.clear()
        teamRects.clear()
        playRect.set(0f, 0f, 0f, 0f)
        transfersRect.set(0f, 0f, 0f, 0f)
        squadRect.set(0f, 0f, 0f, 0f)
        teamMgmtRect.set(0f, 0f, 0f, 0f)

        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        val backPressed = pressedKey == "back"
        val transferPressed = pressedKey == "transfers"
        val squadPressed = pressedKey == "squad"
        val teamPressed = pressedKey == "team"
        val playPressed = pressedKey == "play"
        val backYOff = if (backPressed) -2f else 0f
        val tYOff = if (transferPressed) -2f else 0f
        val sqYOff = if (squadPressed) -2f else 0f
        val tmYOff = if (teamPressed) -2f else 0f
        val pYOff = if (playPressed) -2f else 0f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

        if (mode == 0 && lgName == null) {
            var y = h - headerH - 20f - 76f + scroll.offset
            Db.clubLeagues.forEach { lg ->
                val rect = Rectangle(margin, y, w - margin * 2f, 76f)
                if (rect.y + rect.height > 0f && rect.y < h - headerH) {
                    leagueRects.add(rect to lg)
                    val isPressed = pressedKey == "lg:$lg"
                    val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                    Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 14f,
                        if (isPressed) 0.14f else 0.32f)
                    Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height,
                        14f, bg, Palette.BORDER, 2f)
                    Ui.roundedRectFilled(game.shapes, rect.x + 6f, rect.y + 12f, 8f, rect.height - 24f,
                        4f, Palette.ACCENT_GOLD)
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
                    teamRects.add(Rectangle(x, y, tileW, tileH) to team)
                    val isPressed = pressedKey == "team:${team.name}"
                    val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
                    Ui.shadow(game.shapes, x, y, tileW, tileH, 12f,
                        if (isPressed) 0.14f else 0.30f)
                    Ui.roundedRectBordered(game.shapes, x, y, tileW, tileH, 12f, bg, Palette.BORDER, 2f)
                    Ui.roundedRectFilled(game.shapes, x + 6f, y + 10f, 8f, tileH - 20f, 4f, team.primary)
                    val bx = x + tileW - 14f - 60f
                    val by = y + (tileH - 40f) / 2f
                    Ui.roundedRectFilled(game.shapes, bx, by, 60f, 40f, 10f, ratingTier(team.overall))
                }
            }
        } else if (mode == 1 && ml != null) {
            // Info cards
            Ui.shadow(game.shapes, margin, dashInfoY, budgetCardW, 60f, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, margin, dashInfoY, budgetCardW, 60f, 12f,
                Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, margin + 6f, dashInfoY + 10f, 6f, 40f, 3f,
                Palette.ACCENT_GOLD)

            Ui.shadow(game.shapes, seasonX, dashInfoY, seasonCardW, 60f, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, seasonX, dashInfoY, seasonCardW, 60f, 12f,
                Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, seasonX + 6f, dashInfoY + 10f, 6f, 40f, 3f,
                Color(0.3f, 0.62f, 1f, 1f))

            Ui.shadow(game.shapes, teamCardX, dashInfoY, teamCardW, 60f, 12f, 0.30f)
            Ui.roundedRectBordered(game.shapes, teamCardX, dashInfoY, teamCardW, 60f, 12f,
                Palette.SURFACE, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, teamCardX + 6f, dashInfoY + 10f, 6f, 40f, 3f,
                ml.playerTeam.primary)

            // Position strip
            if (mlPlayerRow != null && mlPlayerRank > 0) {
                Ui.shadow(game.shapes, margin, dashPosY, w - margin * 2f, 42f, 12f, 0.28f)
                Ui.roundedRectBordered(game.shapes, margin, dashPosY, w - margin * 2f, 42f, 12f,
                    Color(0.14f, 0.20f, 0.34f, 1f), Palette.ACCENT_GOLD, 2f)
                Ui.roundedRectFilled(game.shapes, margin + 6f, dashPosY + 8f, 6f, 26f, 3f,
                    Palette.ACCENT_GOLD)
            }

            // Standings rows
            mlSorted.forEachIndexed { i, row ->
                val rowBottom = dashTableTop - (i + 1) * rowH + scroll.offset
                val rowTop = rowBottom + rowH
                if (rowTop <= tableBottom || rowBottom >= dashTableTop) return@forEachIndexed
                val rank = i + 1
                val isPlayer = row.teamIdx == ml.league.playerTeamIdx
                val clipBottom = maxOf(rowBottom, tableBottom)
                val clipTop = minOf(rowTop, dashTableTop)
                if (clipTop - clipBottom < 8f) return@forEachIndexed
                val rowY = clipBottom + 2f
                val rowHh = (clipTop - clipBottom) - 4f
                if (rowHh < 8f) return@forEachIndexed
                if (isPlayer) {
                    Ui.roundedRectBordered(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f,
                        Color(0.16f, 0.28f, 0.48f, 1f), Palette.ACCENT_GOLD, 2f)
                } else {
                    Ui.roundedRectFilled(game.shapes, margin, rowY, w - margin * 2f, rowHh, 8f,
                        Color(0.08f, 0.12f, 0.20f, 1f))
                }
                val zoneCol = if (isPlayer) Palette.ACCENT_GOLD else zoneColor(rank, mlSorted.size)
                Ui.roundedRectFilled(game.shapes, margin + 4f, rowY + 4f, 6f, rowHh - 8f, 3f, zoneCol)
            }

            // Next fixture strip
            if (mlFixture != null) {
                val fixCy = dashFixtureY + 15f
                val leftCrestX = margin + 26f
                val rightCrestX = w - margin - 26f
                val fixPlayerIdx = ml.league.playerTeamIdx
                val oppIdx = if (mlFixture.first == fixPlayerIdx) mlFixture.second else mlFixture.first
                val fixPlayerTeam = ml.league.teams[fixPlayerIdx]
                val fixOppTeam = ml.league.teams[oppIdx]

                Ui.shadow(game.shapes, margin, dashFixtureY, w - margin * 2f, dashFixtureH, 12f, 0.30f)
                Ui.roundedRectBordered(game.shapes, margin, dashFixtureY, w - margin * 2f, dashFixtureH,
                    12f, Palette.SURFACE, Palette.BORDER, 2f)

                // Left crest
                game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                game.shapes.circle(leftCrestX, fixCy, 18f, 22)
                game.shapes.color = fixPlayerTeam.primary
                game.shapes.circle(leftCrestX, fixCy, 16f, 22)

                // Right crest
                game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                game.shapes.circle(rightCrestX, fixCy, 18f, 22)
                game.shapes.color = fixOppTeam.primary
                game.shapes.circle(rightCrestX, fixCy, 16f, 22)
            }

            // Buttons
            transfersRect.set(btn1X, dashBtnY, tBtnW, btnH)
            squadRect.set(btn2X, dashBtnY, tBtnW, btnH)
            teamMgmtRect.set(btn3X, dashBtnY, tBtnW, btnH)
            if (mlFixture != null) {
                playRect.set(btn4X, dashBtnY, playBtnW, btnH)
            }

            val tBg = if (transferPressed) Color(0.14f, 0.42f, 0.42f, 1f) else Color(0.20f, 0.55f, 0.55f, 1f)
            Ui.shadow(game.shapes, transfersRect.x, transfersRect.y + tYOff, transfersRect.width, transfersRect.height, 12f,
                if (transferPressed) 0.14f else 0.30f)
            Ui.roundedRectBordered(game.shapes, transfersRect.x, transfersRect.y + tYOff, transfersRect.width, transfersRect.height,
                12f, tBg, Color(0.5f, 0.85f, 0.85f, 0.4f), 2f)

            val sqBg = if (squadPressed) Color(0.30f, 0.24f, 0.14f, 1f) else Color(0.42f, 0.34f, 0.20f, 1f)
            Ui.shadow(game.shapes, squadRect.x, squadRect.y + sqYOff, squadRect.width, squadRect.height, 12f,
                if (squadPressed) 0.14f else 0.30f)
            Ui.roundedRectBordered(game.shapes, squadRect.x, squadRect.y + sqYOff, squadRect.width, squadRect.height,
                12f, sqBg, Color(0.9f, 0.75f, 0.4f, 0.4f), 2f)

            val tmBg = if (teamPressed) Color(0.14f, 0.24f, 0.42f, 1f) else Color(0.20f, 0.34f, 0.58f, 1f)
            Ui.shadow(game.shapes, teamMgmtRect.x, teamMgmtRect.y + tmYOff, teamMgmtRect.width, teamMgmtRect.height, 12f,
                if (teamPressed) 0.14f else 0.30f)
            Ui.roundedRectBordered(game.shapes, teamMgmtRect.x, teamMgmtRect.y + tmYOff, teamMgmtRect.width, teamMgmtRect.height,
                12f, tmBg, Color(0.45f, 0.62f, 0.85f, 0.4f), 2f)

            if (mlFixture != null) {
                val pBg = if (playPressed) Color(0.16f, 0.56f, 0.24f, 1f) else Color(0.22f, 0.72f, 0.30f, 1f)
                Ui.shadow(game.shapes, playRect.x, playRect.y + pYOff, playRect.width, playRect.height, 12f,
                    if (playPressed) 0.14f else 0.32f)
                Ui.roundedRectBordered(game.shapes, playRect.x, playRect.y + pYOff, playRect.width, playRect.height,
                    12f, pBg, Color(0.5f, 0.95f, 0.55f, 0.4f), 2f)
            }
        }

        // Scrollbar
        if (showScroll) {
            val trackX = w - 12f; val trackW = 5f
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

        // Header
        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (mode == 0 && lgName == null) {
            leagueRects.forEach { (rect, lg) ->
                drawLeft(lg, rect.x + 28f, rect.y + rect.height / 2f, 1.35f, Palette.TEXT_PRIMARY)
                drawRight(">>", rect.x + rect.width - 20f, rect.y + rect.height / 2f, 1.4f,
                    Color(1f, 1f, 1f, 0.5f))
            }
        } else if (mode == 0 && lgName != null) {
            teamRects.forEach { (rect, team) ->
                drawLeft(fitText(team.name, rect.width - 110f, 1.05f),
                    rect.x + 22f, rect.y + rect.height - 26f, 1.05f, Palette.TEXT_PRIMARY)
                drawLeft("ATK ${team.attack}  MID ${team.midfield}  DEF ${team.defense}",
                    rect.x + 22f, rect.y + 26f, 0.72f, Palette.TEXT_MUTED)
                val bx = rect.x + rect.width - 14f - 60f
                drawCentered("${team.overall}", bx + 30f, rect.y + rect.height / 2f,
                    1.1f, Color(0.08f, 0.10f, 0.14f, 1f))
            }
        } else if (mode == 1 && ml != null) {
            // Info cards
            drawLeft("BUDGET", margin + 22f, dashInfoY + 42f, 0.75f, Palette.TEXT_MUTED)
            drawLeft("\$${"%,d".format(ml.budget)}", margin + 22f, dashInfoY + 18f, 1.15f, Palette.TEXT_PRIMARY)

            drawLeft("SEASON", seasonX + 22f, dashInfoY + 42f, 0.75f, Palette.TEXT_MUTED)
            drawLeft("${ml.seasonNumber}  ·  R${ml.league.currentRound + 1}/${ml.league.fixtures.size}",
                seasonX + 22f, dashInfoY + 18f, 0.95f, Palette.TEXT_PRIMARY)

            drawLeft("CLUB", teamCardX + 22f, dashInfoY + 42f, 0.75f, Palette.TEXT_MUTED)
            drawLeft(fitText(ml.playerTeam.name, teamCardW - 180f, 1.1f),
                teamCardX + 22f, dashInfoY + 18f, 1.1f, Palette.TEXT_PRIMARY)
            drawRight("OVR ${ml.playerTeam.overall}", teamCardX + teamCardW - 16f,
                dashInfoY + 18f, 1.1f, Palette.ACCENT_GOLD)

            // Position strip
            if (mlPlayerRow != null && mlPlayerRank > 0) {
                drawLeft("LEAGUE POSITION", margin + 22f, dashPosY + 30f, 0.70f, Palette.TEXT_MUTED)
                drawLeft("#$mlPlayerRank", margin + 22f, dashPosY + 10f, 1.30f, Palette.ACCENT_GOLD)
                val gdStr = if (mlPlayerRow.gd >= 0) "+${mlPlayerRow.gd}" else "${mlPlayerRow.gd}"
                drawRight("${mlPlayerRow.points} PTS  ·  GD $gdStr  ·  ${mlPlayerRow.played} PLAYED",
                    w - margin - 20f, dashPosY + 21f, 0.95f, Palette.TEXT_PRIMARY)
            }

            // Standings header
            val colX = floatArrayOf(50f, 130f, 700f, 770f, 840f, 910f, 990f, 1070f, 1150f, 1220f)
            drawCentered("#", colX[0], dashTableTop + 14f, 0.75f, Palette.TEXT_MUTED)
            drawLeft("TEAM", colX[1], dashTableTop + 14f, 0.75f, Palette.TEXT_MUTED)
            val statLbls = listOf("P", "W", "D", "L", "GF", "GA", "GD", "PTS")
            statLbls.forEachIndexed { j, lbl ->
                drawCentered(lbl, colX[j + 2], dashTableTop + 14f, 0.75f, Palette.TEXT_MUTED)
            }

            // Standings rows
            mlSorted.forEachIndexed { i, row ->
                val rowBottom = dashTableTop - (i + 1) * rowH + scroll.offset
                val rowTop = rowBottom + rowH
                if (rowTop <= tableBottom || rowBottom >= dashTableTop) return@forEachIndexed
                val clipBottom = maxOf(rowBottom, tableBottom)
                val clipTop = minOf(rowTop, dashTableTop)
                if (clipTop - clipBottom < 12f) return@forEachIndexed
                val rank = i + 1
                val isPlayer = row.teamIdx == ml.league.playerTeamIdx
                val textY = (clipBottom + clipTop) / 2f

                drawCentered("$rank", colX[0], textY, 0.95f,
                    if (isPlayer) Palette.ACCENT_GOLD else zoneColor(rank, mlSorted.size))
                drawLeft(fitText(row.team.name, 540f, 0.95f), colX[1], textY, 0.95f,
                    if (isPlayer) Palette.ACCENT_GOLD else Palette.TEXT_PRIMARY)
                drawCentered("${row.played}", colX[2], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.won}", colX[3], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.drawn}", colX[4], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.lost}", colX[5], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.gf}", colX[6], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.ga}", colX[7], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.gd}", colX[8], textY, 0.90f, Palette.TEXT_PRIMARY)
                drawCentered("${row.points}", colX[9], textY, 1.05f, Palette.ACCENT_GOLD)
            }

            // Fixture text
            if (mlFixture != null) {
                val fixCy = dashFixtureY + 15f
                val leftCrestX = margin + 26f
                val rightCrestX = w - margin - 26f
                val fixPlayerIdx = ml.league.playerTeamIdx
                val oppIdx = if (mlFixture.first == fixPlayerIdx) mlFixture.second else mlFixture.first
                val fixPlayerTeam = ml.league.teams[fixPlayerIdx]
                val fixOppTeam = ml.league.teams[oppIdx]

                val pb = fixPlayerTeam.primary.r + fixPlayerTeam.primary.g + fixPlayerTeam.primary.b
                drawCentered(fixPlayerTeam.short, leftCrestX, fixCy, 0.55f,
                    if (pb > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)
                val ob = fixOppTeam.primary.r + fixOppTeam.primary.g + fixOppTeam.primary.b
                drawCentered(fixOppTeam.short, rightCrestX, fixCy, 0.55f,
                    if (ob > 1.6f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE)

                val availW = w / 2f - margin - 90f
                drawLeft(fitText(fixPlayerTeam.name, availW, 0.95f),
                    leftCrestX + 22f, fixCy, 0.95f, Palette.TEXT_PRIMARY)
                drawRight(fitText(fixOppTeam.name, availW, 0.95f),
                    rightCrestX - 22f, fixCy, 0.95f, Palette.TEXT_PRIMARY)
                drawCentered("VS", w / 2f, fixCy, 1.0f, Palette.ACCENT_GOLD)

                drawCentered("NEXT MATCH  ·  ROUND ${ml.league.currentRound + 1}  ·  ${ml.league.name}",
                    w / 2f, dashFixtureY + dashFixtureH - 12f, 0.70f, Palette.TEXT_MUTED)
            }

            // Button labels
            drawCentered("TRANSFERS", transfersRect.x + transfersRect.width / 2f,
                transfersRect.y + tYOff + transfersRect.height / 2f, 1.0f, Palette.TEXT_PRIMARY)
            drawCentered("SQUAD", squadRect.x + squadRect.width / 2f,
                squadRect.y + sqYOff + squadRect.height / 2f, 1.0f, Palette.TEXT_PRIMARY)
            drawCentered("TEAM", teamMgmtRect.x + teamMgmtRect.width / 2f,
                teamMgmtRect.y + tmYOff + teamMgmtRect.height / 2f, 1.0f, Palette.TEXT_PRIMARY)
            if (mlFixture != null) {
                drawCentered("PLAY NEXT MATCH", playRect.x + playRect.width / 2f,
                    playRect.y + pYOff + playRect.height / 2f, 1.25f, Palette.TEXT_PRIMARY)
            }
        }

        // Header title
        drawCentered("MASTER LEAGUE", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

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
