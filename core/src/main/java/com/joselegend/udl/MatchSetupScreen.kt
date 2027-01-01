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

class MatchSetupScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val teamRects = mutableListOf<TeamTileSlot>()
    private val leagueTabs = mutableListOf<Pair<Rectangle, String>>()
    private val formationRects = mutableListOf<Pair<Rectangle, Formation>>()
    private val backRect = Rectangle()
    private val playRect = Rectangle()

    private data class TeamTileSlot(
        val rect: Rectangle,
        val team: Team,
        val badgeCx: Float,
        val badgeCy: Float,
        val badgeR: Float
    )

    private var step = 0
    private var selectedLeague: String = Db.leagues.first()
    private var homeTeam: Team? = null
    private var awayTeam: Team? = null
    private var formation: Formation = Db.formations.first()

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedId: Any? = null
    private var touchMoved = false

    private val headerH = 70f
    private val contentBottom = 100f
    private val tileH = 100f
    private val tileGap = 12f
    private val tabsH = 48f
    private val formTileH = 150f
    private val formCols = 3
    private val teamCols = 2

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun roleColor(role: String): Color = when (role) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.3f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.3f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

    override fun show() {
        scroll.reset()
        pressedId = null
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                scroll.touchDown(tmp.y)
                downAction = null
                pressedId = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = { handleBack() }
                    pressedId = "back"
                    return true
                }
                if (step == 3 && playRect.contains(tmp.x, tmp.y)) {
                    downAction = { startMatch() }
                    pressedId = "play"
                    return true
                }

                leagueTabs.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val lg = it.second
                    downAction = { selectedLeague = lg; scroll.reset(); refreshScroll() }
                    pressedId = lg
                    return true
                }
                teamRects.firstOrNull { it.rect.contains(tmp.x, tmp.y) }?.let {
                    val team = it.team
                    downAction = { pickTeam(team) }
                    pressedId = team.name
                    return true
                }
                formationRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val f = it.second
                    downAction = { formation = f; step = 3; scroll.reset(); refreshScroll() }
                    pressedId = f.name
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedId = null
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedId = null
                return true
            }
        }
        refreshScroll()
    }

    private fun handleBack() {
        when (step) {
            0 -> game.setScreen(MenuScreen(game))
            else -> {
                step -= 1
                scroll.reset()
                refreshScroll()
            }
        }
    }

    private fun refreshScroll() {
        val h = viewport.worldHeight
        val contentTop = h - headerH - 10f
        when (step) {
            0, 1 -> {
                val listTop = contentTop - tabsH - 10f
                val visible = (listTop - contentBottom).coerceAtLeast(1f)
                val count = Db.teamsInLeague(selectedLeague).size
                val rows = (count + teamCols - 1) / teamCols
                val contentH = rows * tileH + (rows - 1) * tileGap
                scroll.maxOffset = max(0f, contentH - visible)
            }
            2 -> {
                val listTop = contentTop - 20f
                val visible = (listTop - contentBottom).coerceAtLeast(1f)
                val rows = (Db.formations.size + formCols - 1) / formCols
                val contentH = rows * formTileH + (rows - 1) * tileGap
                scroll.maxOffset = max(0f, contentH - visible)
            }
            else -> scroll.maxOffset = 0f
        }
    }

    private fun pickTeam(team: Team) {
        if (step == 0) { homeTeam = team; step = 1; scroll.reset(); refreshScroll() }
        else if (step == 1) { awayTeam = team; step = 2; scroll.reset(); refreshScroll() }
    }

    private fun startMatch() {
        val h = homeTeam ?: return
        val a = awayTeam ?: return
        game.playerTeam = h
        game.opponentTeam = a
        game.playerFormation = formation
        game.playerSquad = null
        game.currentTournament = null
        game.matchContext = MatchContext.QUICK
        game.setScreen(LineupScreen(game))
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val contentTop = h - headerH - 10f

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "quick_match.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.55f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        teamRects.clear(); leagueTabs.clear(); formationRects.clear()
        playRect.set(0f, 0f, 0f, 0f)

        val hasBgPng = ScreenArt.get("quick_match.png") != null
        val readyHome = homeTeam
        val readyAway = awayTeam
        val cardW = 400f
        val cardH = 200f
        val cardY = h - headerH - 60f - cardH
        val homeCardX = w / 2f - cardW - 30f
        val awayCardX = w / 2f + 30f
        val readyBadgeR = 34f
        val readyBadgeY = cardY + cardH / 2f
        val homeBadgeX = homeCardX + 66f
        val awayBadgeX = awayCardX + cardW - 66f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(
                game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
            )
        }

        // ---- Tabs (step 0 / 1) ----
        if (step == 0 || step == 1) {
            val tabW = (w - 40f) / Db.leagues.size
            val tabY = contentTop - tabsH
            Db.leagues.forEachIndexed { i, lg ->
                val x = 20f + i * tabW
                val sel = lg == selectedLeague
                val isPressed = pressedId == lg
                if (sel) {
                    val top = if (isPressed) Color(0.2f, 0.52f, 0.88f, 1f) else Color(0.24f, 0.6f, 0.98f, 1f)
                    val bot = if (isPressed) Color(0.06f, 0.28f, 0.68f, 1f) else Color(0.08f, 0.34f, 0.78f, 1f)
                    roundedGradient(game.shapes, x, tabY, tabW - 4f, tabsH, 8f, top, bot, 10)
                } else {
                    val bg = if (isPressed) Color(0.08f, 0.12f, 0.20f, 1f) else Palette.SURFACE
                    Ui.roundedRectBordered(
                        game.shapes, x, tabY, tabW - 4f, tabsH,
                        8f, bg, Palette.BORDER, 2f
                    )
                }
                leagueTabs.add(Rectangle(x, tabY, tabW - 4f, tabsH) to lg)
            }
        }

        // ---- Team tiles ----
        if (step == 0 || step == 1) {
            val listTop = contentTop - tabsH - 10f
            val teams = Db.teamsInLeague(selectedLeague)
            val tileW = (w - 40f - tileGap * (teamCols - 1)) / teamCols
            teams.forEachIndexed { i, team ->
                val row = i / teamCols
                val col = i % teamCols
                val x = 20f + col * (tileW + tileGap)
                val y = listTop - tileH - row * (tileH + tileGap) + scroll.offset
                if (y + tileH < contentBottom || y > listTop) return@forEachIndexed

                val badgeR = 20f
                val badgeCx = x + 36f
                val badgeCy = y + tileH / 2f
                teamRects.add(TeamTileSlot(Rectangle(x, y, tileW, tileH), team, badgeCx, badgeCy, badgeR))

                val isPressed = pressedId == team.name
                val isCurrentHome = step == 1 && homeTeam?.name == team.name
                val bg = when {
                    isPressed -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.20f)
                    isCurrentHome -> Color(0.14f, 0.22f, 0.34f, 1f)
                    else -> Palette.SURFACE
                }
                val border = if (isCurrentHome) Palette.ACCENT_GOLD else Palette.BORDER

                Ui.shadow(game.shapes, x, y, tileW, tileH, 12f, if (isPressed) 0.14f else 0.30f)
                Ui.roundedRectBordered(game.shapes, x, y, tileW, tileH, 12f, bg, border, 2f)
                Ui.roundedRectFilled(game.shapes, x + 4f, y + 10f, 10f, tileH - 20f, 5f, team.primary)

                if (ScreenArt.getTeamBadge(team.name, team.short) == null) {
                    Ui.roundedRectFilled(game.shapes, badgeCx - 5f, y + 16f, 8f, tileH - 32f, 4f, team.primary)
                }

                val bx = x + tileW - 14f - 58f
                val by = y + (tileH - 38f) / 2f
                Ui.roundedRectFilled(game.shapes, bx, by, 58f, 38f, 10f, ratingTier(team.overall))
            }
        } else if (step == 2) {
            val fW = (w - 40f - tileGap * (formCols - 1)) / formCols
            val listTop = contentTop - 20f
            Db.formations.forEachIndexed { i, f ->
                val row = i / formCols
                val col = i % formCols
                val x = 20f + col * (fW + tileGap)
                val y = listTop - formTileH - row * (formTileH + tileGap) + scroll.offset
                if (y + formTileH < contentBottom || y > listTop) return@forEachIndexed

                formationRects.add(Rectangle(x, y, fW, formTileH) to f)

                val isPressed = pressedId == f.name
                val sel = f.name == formation.name
                val bg = when {
                    isPressed -> Color(0.12f, 0.24f, 0.42f, 1f)
                    sel -> Color(0.18f, 0.34f, 0.56f, 1f)
                    else -> Palette.SURFACE
                }
                val border = if (sel) Palette.ACCENT_GOLD else Palette.BORDER

                Ui.shadow(game.shapes, x, y, fW, formTileH, 12f, if (isPressed) 0.14f else 0.30f)
                Ui.roundedRectBordered(game.shapes, x, y, fW, formTileH, 12f, bg, border, 2f)

                val pitchPad = 14f
                val pitchW = fW - pitchPad * 2f
                val pitchH = formTileH - 60f
                val pitchX = x + pitchPad
                val pitchY = y + 40f
                Ui.roundedRectFilled(
                    game.shapes, pitchX, pitchY, pitchW, pitchH, 6f,
                    Color(0.11f, 0.42f, 0.16f, 1f)
                )

                val bw = 11f
                val bh = 9f
                f.positions.forEach { pos ->
                    val cx = pitchX + 6f + (1f - pos.y) * (pitchW - 12f)
                    val cy = pitchY + 6f + pos.x * (pitchH - 12f)
                    Ui.roundedRectFilled(
                        game.shapes, cx - bw / 2f, cy - bh / 2f, bw, bh, 3f, roleColor(pos.role)
                    )
                    game.shapes.color = Color(1f, 1f, 1f, 0.95f)
                    game.shapes.circle(cx, cy, 1.9f, 8)
                }
            }
        } else if (readyHome != null && readyAway != null) {
            // ---- Ready screen ----
            Ui.shadow(game.shapes, homeCardX, cardY, cardW, cardH, 16f, 0.35f)
            roundedGradient(
                game.shapes, homeCardX, cardY, cardW, cardH, 16f,
                Color(0.18f, 0.34f, 0.56f, 1f), Color(0.08f, 0.18f, 0.34f, 1f), 14
            )
            Ui.roundedRectBordered(
                game.shapes, homeCardX, cardY, cardW, cardH,
                16f, Color(0f, 0f, 0f, 0f), Palette.BORDER, 2f
            )
            Ui.roundedRectFilled(game.shapes, homeCardX + 10f, cardY + 14f, 12f, cardH - 28f, 6f, readyHome.primary)

            Ui.shadow(game.shapes, awayCardX, cardY, cardW, cardH, 16f, 0.35f)
            roundedGradient(
                game.shapes, awayCardX, cardY, cardW, cardH, 16f,
                Color(0.56f, 0.22f, 0.22f, 1f), Color(0.30f, 0.10f, 0.10f, 1f), 14
            )
            Ui.roundedRectBordered(
                game.shapes, awayCardX, cardY, cardW, cardH,
                16f, Color(0f, 0f, 0f, 0f), Palette.BORDER, 2f
            )
            Ui.roundedRectFilled(game.shapes, awayCardX + cardW - 22f, cardY + 14f, 12f, cardH - 28f, 6f, readyAway.primary)

            Ui.roundedRectFilled(
                game.shapes, w / 2f - 44f, cardY + cardH / 2f - 44f, 88f, 88f, 44f,
                Color(0.05f, 0.08f, 0.14f, 1f)
            )

            val infoY = cardY - 40f
            val infoW = 300f
            val infoH = 44f
            val info1X = w / 2f - infoW - 10f
            val info2X = w / 2f + 10f
            Ui.roundedRectBordered(
                game.shapes, info1X, infoY - infoH, infoW, infoH,
                12f, Palette.SURFACE, Palette.BORDER, 2f
            )
            Ui.roundedRectBordered(
                game.shapes, info2X, infoY - infoH, infoW, infoH,
                12f, Palette.SURFACE, Palette.BORDER, 2f
            )

            playRect.set(w / 2f - 200f, 30f, 400f, 70f)
            val isPressed = pressedId == "play"
            val yOff = if (isPressed) -3f else 0f
            val topCol = if (isPressed) Color(0.16f, 0.58f, 0.24f, 1f) else Color(0.24f, 0.76f, 0.34f, 1f)
            val botCol = if (isPressed) Color(0.10f, 0.44f, 0.18f, 1f) else Color(0.14f, 0.56f, 0.22f, 1f)
            Ui.shadow(
                game.shapes, playRect.x, playRect.y + yOff,
                playRect.width, playRect.height, 14f,
                if (isPressed) 0.15f else 0.35f
            )
            roundedGradient(
                game.shapes, playRect.x, playRect.y + yOff,
                playRect.width, playRect.height, 14f, topCol, botCol, 12
            )
        }

        // Scrollbar
        if (scroll.maxOffset > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackTop = contentTop - (if (step == 2) 20f else tabsH + 10f)
            val trackBottom = contentBottom
            val trackH = (trackTop - trackBottom).coerceAtLeast(1f)
            val visibleH = trackH
            val contentH = visibleH + scroll.maxOffset
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scroll.offset / scroll.maxOffset).coerceIn(0f, 1f)
            val thumbY = trackTop - thumbH - travel * scrollRatio
            Ui.roundedRectFilled(game.shapes, trackX, trackBottom, trackW, trackH, trackW / 2f, Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f, Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        // Header shadow + bar
        game.shapes.color = Color(0f, 0f, 0f, 0.35f)
        game.shapes.rect(0f, h - headerH - 6f, w, 6f)
        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        // Back button
        val backPressed = pressedId == "back"
        val backYOff = if (backPressed) -2f else 0f
        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(
            game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f
        )

        game.shapes.end()

        // ============ BADGES + TEXT ============
        val drewTileBadge = BooleanArray(teamRects.size)
        var drewReadyHomeBadge = false
        var drewReadyAwayBadge = false

        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (step == 0 || step == 1) {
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
            leagueTabs.forEach { (rect, lg) ->
                drawCentered(
                    fitText(lg, rect.width - 10f, 0.95f),
                    rect.x + rect.width / 2f, rect.y + rect.height / 2f,
                    0.95f, Palette.TEXT_PRIMARY
                )
            }
            teamRects.forEachIndexed { idx, slot ->
                val rect = slot.rect
                val team = slot.team
                val textX = if (drewTileBadge[idx]) rect.x + 64f else rect.x + 22f
                drawLeft(
                    fitText(team.name, rect.width - (textX - rect.x) - 82f, 0.95f),
                    textX, rect.y + rect.height - 26f,
                    0.95f, Palette.TEXT_PRIMARY
                )
                drawLeft(
                    "ATK ${team.attack}  MID ${team.midfield}  DEF ${team.defense}",
                    textX, rect.y + 26f, 0.72f, Palette.TEXT_MUTED
                )
                drawCentered(
                    "${team.overall}",
                    rect.x + rect.width - 14f - 29f, rect.y + rect.height / 2f,
                    1.05f, Color(0.08f, 0.1f, 0.14f, 1f)
                )
            }
        } else if (step == 2) {
            formationRects.forEach { (rect, f) ->
                drawCentered(
                    fitText(f.name, rect.width - 20f, 1.05f),
                    rect.x + rect.width / 2f, rect.y + rect.height - 22f,
                    1.05f, Palette.TEXT_PRIMARY
                )
            }
        } else if (readyHome != null && readyAway != null) {
            drewReadyHomeBadge = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = readyHome.name,
                cx = homeBadgeX,
                cy = readyBadgeY,
                r = readyBadgeR,
                shortCode = readyHome.short
            )
            drewReadyAwayBadge = ScreenArt.drawTeamBadge(
                batch = game.batch,
                teamName = readyAway.name,
                cx = awayBadgeX,
                cy = readyBadgeY,
                r = readyBadgeR,
                shortCode = readyAway.short
            )

            drawCentered(
                fitText(readyHome.name, cardW - 140f, 1.55f),
                homeCardX + 95f + (cardW - 95f) / 2f, cardY + cardH - 50f,
                1.55f, Palette.TEXT_PRIMARY
            )
            drawCentered(
                "OVR ${readyHome.overall}",
                homeCardX + 95f + (cardW - 95f) / 2f, cardY + 40f,
                1.1f, Color(0.85f, 0.95f, 1f, 1f)
            )
            if (!drewReadyHomeBadge) {
                drawCentered(readyHome.short, homeBadgeX, readyBadgeY, 1.15f, Color.WHITE)
            }

            drawCentered(
                fitText(readyAway.name, cardW - 140f, 1.55f),
                awayCardX + (cardW - 95f) / 2f, cardY + cardH - 50f,
                1.55f, Palette.TEXT_PRIMARY
            )
            drawCentered(
                "OVR ${readyAway.overall}",
                awayCardX + (cardW - 95f) / 2f, cardY + 40f,
                1.1f, Color(0.85f, 0.95f, 1f, 1f)
            )
            if (!drewReadyAwayBadge) {
                drawCentered(readyAway.short, awayBadgeX, readyBadgeY, 1.15f, Color.WHITE)
            }

            drawCentered("VS", w / 2f, cardY + cardH / 2f, 1.8f, Palette.ACCENT_GOLD)

            val infoY = cardY - 40f
            val infoW = 300f
            val infoH = 44f
            val info1X = w / 2f - infoW - 10f
            val info2X = w / 2f + 10f
            drawCentered(
                "FORMATION: ${formation.name}",
                info1X + infoW / 2f, infoY - infoH / 2f, 1f, Palette.TEXT_PRIMARY
            )
            drawCentered(
                "DIFFICULTY: ${game.settings.difficulty.label}  ·  ${game.settings.matchSeconds}s",
                info2X + infoW / 2f, infoY - infoH / 2f, 0.9f, Palette.TEXT_PRIMARY
            )

            val playPressed = pressedId == "play"
            val playYOff = if (playPressed) -3f else 0f
            drawCentered(
                "KICK OFF",
                playRect.x + playRect.width / 2f,
                playRect.y + playYOff + playRect.height / 2f,
                1.5f, Palette.TEXT_PRIMARY
            )
        }

        val stepTitle = when (step) {
            0 -> "PICK YOUR TEAM"
            1 -> "PICK OPPONENT"
            2 -> "PICK FORMATION"
            else -> "READY TO PLAY"
        }
        drawCentered(stepTitle, w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)

        drawCentered(
            "<",
            backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f,
            1.4f, Palette.TEXT_PRIMARY
        )

        var sumX = backRect.x + backRect.width + 20f
        game.font.data.setScale(0.9f)
        if (homeTeam != null) {
            val txt = "YOU: ${homeTeam!!.short}"
            game.font.color = Color(0.6f, 0.9f, 0.6f, 1f)
            layout.setText(game.font, txt)
            game.font.draw(game.batch, layout, sumX, h - headerH / 2f + layout.height / 2f)
            sumX += layout.width + 20f
        }
        if (awayTeam != null) {
            val txt = "OPP: ${awayTeam!!.short}"
            game.font.color = Color(0.95f, 0.6f, 0.6f, 1f)
            layout.setText(game.font, txt)
            game.font.draw(game.batch, layout, sumX, h - headerH / 2f + layout.height / 2f)
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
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

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        refreshScroll()
    }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
