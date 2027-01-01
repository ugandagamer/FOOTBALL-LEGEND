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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class TeamNewsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()

    private val backRect = Rectangle()
    private val teamRects = mutableListOf<Pair<Rectangle, Team>>()
    private val leagueTabRects = mutableListOf<Pair<Rectangle, String>>()
    private val detailTabRects = mutableListOf<Pair<Rectangle, Int>>()
    private val formL = Rectangle()
    private val formR = Rectangle()

    private var mode = 0 // 0 list, 1 detail
    private var selectedLeague = "All"
    private var detailTeam: Team? = null
    private var detailTab = 0 // 0 squad, 1 formation
    private var formationIndex = 0

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 20f

    private fun leagueTabs(): List<String> {
        val set = LinkedHashSet<String>()
        set.add("All")
        Db.clubLeagues.forEach { set.add(it) }
        Db.leagues.forEach { if (it !in set) set.add(it) }
        return set.toList()
    }

    private fun cycleFormation(delta: Int) {
        val n = Db.formations.size
        if (n <= 0) return
        formationIndex = ((formationIndex + delta) % n + n) % n
        scroll.reset()
    }

    private fun slotCompatible(slotRole: String, playerPos: String): Boolean {
        if (slotRole == playerPos) return true
        val groups = listOf(
            setOf("GK"),
            setOf("CB", "RB", "LB", "LWB", "RWB"),
            setOf("CDM", "CM", "CAM", "LM", "RM"),
            setOf("LW", "RW", "ST", "CF")
        )
        return groups.any { slotRole in it && playerPos in it }
    }

    private fun arrangeForFormation(formation: Formation, starters: List<Player>): List<Player> {
        val available = starters.toMutableList()
        val ordered = mutableListOf<Player>()
        for (slot in formation.positions) {
            val idx = available.indexOfFirst { slotCompatible(slot.role, it.position) }
            val pick = when {
                idx >= 0 -> available.removeAt(idx)
                available.isNotEmpty() -> available.removeAt(0)
                else -> continue
            }
            ordered.add(pick)
        }
        return ordered
    }

    private fun ratingTier(r: Int): Color = when {
        r >= 85 -> Color(1f, 0.84f, 0.25f, 1f)
        r >= 75 -> Color(0.78f, 0.85f, 0.9f, 1f)
        else -> Color(0.82f, 0.58f, 0.36f, 1f)
    }

    private fun posColor(pos: String): Color = when (pos) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.3f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.3f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

    private fun contrastText(bg: Color): Color {
        val lum = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (lum > 0.55f) Color(0.06f, 0.08f, 0.12f, 1f) else Color.WHITE
    }

    override fun show() {
        mode = 0
        selectedLeague = "All"
        detailTeam = null
        detailTab = 0
        formationIndex = 0
        pressedKey = null
        downAction = null
        scroll.reset()

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y
                touchMoved = false
                downAction = null
                pressedKey = null
                scroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = {
                        if (mode == 1) {
                            mode = 0
                            detailTeam = null
                            detailTab = 0
                            formationIndex = 0
                            scroll.reset()
                        } else {
                            game.setScreen(MenuScreen(game))
                        }
                    }
                    return true
                }

                if (mode == 0) {
                    leagueTabRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val lg = it.second
                        pressedKey = "tab:$lg"
                        downAction = { selectedLeague = lg; scroll.reset() }
                        return true
                    }
                    teamRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val t = it.second
                        pressedKey = "team:${t.name}"
                        downAction = {
                            detailTeam = t
                            mode = 1
                            detailTab = 0
                            formationIndex = 0
                            scroll.reset()
                        }
                        return true
                    }
                } else {
                    detailTabRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                        val idx = it.second
                        pressedKey = "dtab:$idx"
                        downAction = { detailTab = idx; scroll.reset() }
                        return true
                    }
                    if (detailTab == 1) {
                        if (formL.contains(tmp.x, tmp.y)) {
                            pressedKey = "formL"
                            downAction = { cycleFormation(-1) }
                            return true
                        }
                        if (formR.contains(tmp.x, tmp.y)) {
                            pressedKey = "formR"
                            downAction = { cycleFormation(1) }
                            return true
                        }
                    }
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
            fileName = "team_news.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.62f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        teamRects.clear()
        leagueTabRects.clear()
        detailTabRects.clear()
        formL.set(0f, 0f, 0f, 0f)
        formR.set(0f, 0f, 0f, 0f)

        val backPressed = pressedKey == "back"
        val backYOff = if (backPressed) -2f else 0f
        val hasBgPng = ScreenArt.get("team_news.png") != null

        val team = detailTeam
        if (mode == 0 || team == null) {
            renderList(proj, w, h, backPressed, backYOff, hasBgPng)
        } else {
            renderDetail(proj, w, h, team, backPressed, backYOff, hasBgPng)
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    // ==================== LIST MODE ====================

    private fun renderList(
        proj: Matrix4, w: Float, h: Float,
        backPressed: Boolean, backYOff: Float, hasBgPng: Boolean
    ) {
        val tabs = leagueTabs()
        val tabsH = 44f
        val tabY = h - headerH - 10f - tabsH
        val tabAreaW = w - margin * 2f
        val tabW = tabAreaW / tabs.size

        val teams: List<Team> = if (selectedLeague == "All") Db.allTeams()
        else Db.teamsInLeague(selectedLeague)
        val sortedTeams = teams.sortedWith(compareBy<Team>({ it.league }, { it.name }))

        val listTop = tabY - 12f
        val contentBottom = 20f
        val cols = 2
        val gap = 14f
        val tileH = 96f
        val tileW = (w - margin * 2f - gap) / cols
        val rows = (sortedTeams.size + cols - 1) / cols
        val contentH = if (rows == 0) 0f else rows * tileH + (rows - 1) * gap
        val visibleH = (listTop - contentBottom).coerceAtLeast(1f)
        scroll.maxOffset = max(0f, contentH - visibleH)
        scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)

        // ===== SHAPES =====
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(
                game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
            )
        }

        // Tabs
        tabs.forEachIndexed { i, lg ->
            val x = margin + i * tabW
            val rect = Rectangle(x, tabY, tabW - 4f, tabsH)
            leagueTabRects.add(rect to lg)
            val sel = lg == selectedLeague
            val isPressed = pressedKey == "tab:$lg"
            val bg = when {
                sel && isPressed -> Color(0.18f, 0.48f, 0.82f, 1f)
                sel -> Color(0.24f, 0.60f, 0.98f, 1f)
                isPressed -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                else -> Palette.SURFACE
            }
            val border = if (sel) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
            Ui.roundedRectBordered(game.shapes, x, tabY, tabW - 4f, tabsH, 10f, bg, border, 2f)
        }

        // Team cards
        sortedTeams.forEachIndexed { i, t ->
            val row = i / cols
            val col = i % cols
            val x = margin + col * (tileW + gap)
            val y = listTop - tileH - row * (tileH + gap) + scroll.offset
            if (y + tileH < contentBottom || y > listTop) return@forEachIndexed

            val rect = Rectangle(x, y, tileW, tileH)
            teamRects.add(rect to t)

            val isPressed = pressedKey == "team:${t.name}"
            val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
            Ui.shadow(game.shapes, x, y, tileW, tileH, 12f, if (isPressed) 0.14f else 0.30f)
            Ui.roundedRectBordered(game.shapes, x, y, tileW, tileH, 12f, bg, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, x + 6f, y + 10f, 8f, tileH - 20f, 4f, t.primary)

            val crestCx = x + 46f
            val crestCy = y + tileH / 2f
            if (ScreenArt.getTeamBadge(t.name, t.short) == null) {
                game.shapes.color = Color(1f, 1f, 1f, 0.22f)
                game.shapes.circle(crestCx, crestCy, 23f, 26)
                game.shapes.color = t.primary
                game.shapes.circle(crestCx, crestCy, 21f, 26)
            }

            val bx = x + tileW - 14f - 58f
            val by = y + (tileH - 38f) / 2f
            Ui.roundedRectFilled(game.shapes, bx, by, 58f, 38f, 10f, ratingTier(t.overall))
        }

        // Scrollbar
        if (scroll.maxOffset > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackH = (listTop - contentBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = listTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            Ui.roundedRectFilled(game.shapes, trackX, contentBottom, trackW, trackH, trackW / 2f, Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f, Color(0.4f, 0.7f, 0.95f, 0.85f))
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

        // ===== ART + TEXT =====
        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("TEAM NEWS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        tabs.forEach { lg ->
            val rect = leagueTabRects.firstOrNull { it.second == lg }?.first ?: return@forEach
            drawCentered(fitText(lg, rect.width - 8f, 0.78f), rect.x + rect.width / 2f,
                rect.y + rect.height / 2f, 0.78f, Palette.TEXT_PRIMARY)
        }

        sortedTeams.forEach { t ->
            val rect = teamRects.firstOrNull { it.second === t }?.first ?: return@forEach
            val crestCx = rect.x + 46f
            val crestCy = rect.y + rect.height / 2f
            val bx = rect.x + rect.width - 14f - 58f
            val by = rect.y + (rect.height - 38f) / 2f

            if (!ScreenArt.drawTeamBadge(game.batch, t.name, crestCx, crestCy, 21f, t.short)) {
                drawCentered(t.short, crestCx, crestCy, 0.60f, contrastText(t.primary))
            }
            val nameX = rect.x + 82f
            val nameMaxW = (bx - nameX - 10f).coerceAtLeast(80f)
            drawLeft(fitText(t.name, nameMaxW, 0.98f), nameX, rect.y + rect.height - 28f, 0.98f, Palette.TEXT_PRIMARY)
            drawLeft(fitText("${t.league}  ·  ${t.country}", nameMaxW, 0.72f), nameX, rect.y + 28f, 0.72f, Palette.TEXT_MUTED)
            drawCentered("${t.overall}", bx + 29f, rect.y + rect.height / 2f, 1.05f, Color(0.08f, 0.10f, 0.14f, 1f))
        }

        game.batch.end()
    }

    // ==================== DETAIL MODE ====================

    private fun drawInfoCardShapes(shapes: ShapeRenderer, w: Float, team: Team, infoY: Float, infoH: Float) {
        val infoX = margin
        val infoW = w - margin * 2f
        val boxW = 72f
        val boxH = 48f
        val boxGap = 8f
        val boxesTotalW = boxW * 4 + boxGap * 3
        val boxesX = infoX + infoW - 20f - boxesTotalW
        val boxesY = infoY + infoH - 14f - boxH

        Ui.shadow(shapes, infoX, infoY, infoW, infoH, 14f, 0.35f)
        Ui.roundedRectBordered(shapes, infoX, infoY, infoW, infoH, 14f, Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(shapes, infoX + 6f, infoY + 12f, 8f, infoH - 24f, 4f, team.primary)

        if (ScreenArt.getTeamBadge(team.name, team.short) == null) {
            val badgeCx = infoX + 46f
            val badgeCy = infoY + infoH - 36f
            shapes.color = Color(1f, 1f, 1f, 0.22f)
            shapes.circle(badgeCx, badgeCy, 22f, 24)
            shapes.color = team.primary
            shapes.circle(badgeCx, badgeCy, 19f, 24)
        }

        for (i in 0 until 4) {
            val bx = boxesX + i * (boxW + boxGap)
            Ui.roundedRectBordered(shapes, bx, boxesY, boxW, boxH, 8f,
                Color(0.08f, 0.12f, 0.20f, 1f), Palette.BORDER, 1.5f)
        }
    }

    private fun drawInfoCardText(w: Float, team: Team, infoY: Float, infoH: Float) {
        val infoX = margin
        val infoW = w - margin * 2f
        val boxW = 72f
        val boxH = 48f
        val boxGap = 8f
        val boxesTotalW = boxW * 4 + boxGap * 3
        val boxesX = infoX + infoW - 20f - boxesTotalW
        val boxesY = infoY + infoH - 14f - boxH

        val badgeCx = infoX + 46f
        val badgeCy = infoY + infoH - 36f
        if (!ScreenArt.drawTeamBadge(game.batch, team.name, badgeCx, badgeCy, 20f, team.short)) {
            drawCentered(team.short, badgeCx, badgeCy, 0.58f, contrastText(team.primary))
        }

        val leftX = infoX + 80f
        val maxNameW = (boxesX - leftX - 20f).coerceAtLeast(120f)

        drawLeft(fitText(team.name, maxNameW, 1.5f), leftX, infoY + infoH - 34f, 1.5f, Palette.TEXT_PRIMARY)
        drawLeft(fitText("${team.short}  ·  ${team.league}  ·  ${team.country}", maxNameW, 0.85f),
            leftX, infoY + infoH - 64f, 0.85f, Palette.TEXT_MUTED)

        val lineLeftX = infoX + 26f
        val lineMaxW = (infoW - 60f).coerceAtLeast(200f)
        drawLeft(fitText("MANAGER: ${team.manager.ifEmpty { "—" }}", lineMaxW, 0.85f),
            lineLeftX, infoY + infoH - 92f, 0.85f, Palette.TEXT_PRIMARY)
        drawLeft(fitText("STADIUM: ${team.stadium.ifEmpty { "—" }}", lineMaxW, 0.85f),
            lineLeftX, infoY + infoH - 114f, 0.85f, Palette.TEXT_PRIMARY)
        drawLeft(fitText("LEAGUE: ${team.league}    SQUAD: ${team.players.size}", lineMaxW, 0.85f),
            lineLeftX, infoY + infoH - 136f, 0.85f, Palette.TEXT_PRIMARY)

        val labels = listOf("OVR", "ATT", "MID", "DEF")
        val values = listOf(team.overall, team.attack, team.midfield, team.defense)
        for (i in 0 until 4) {
            val bx = boxesX + i * (boxW + boxGap)
            drawCentered(labels[i], bx + boxW / 2f, boxesY + boxH - 12f, 0.62f, Palette.TEXT_MUTED)
            drawCentered("${values[i]}", bx + boxW / 2f, boxesY + 18f, 1.15f,
                if (i == 0) Palette.ACCENT_GOLD else Palette.TEXT_PRIMARY)
        }
    }

    private fun renderDetail(
        proj: Matrix4, w: Float, h: Float, team: Team,
        backPressed: Boolean, backYOff: Float, hasBgPng: Boolean
    ) {
        val infoH = 160f
        val infoY = h - headerH - 14f - infoH
        val tabW = 200f
        val tabH = 42f
        val tabY = infoY - 10f - tabH
        val contentTop = tabY - 8f
        val contentBottom = 20f

        val squadTabRect = Rectangle(margin, tabY, tabW, tabH)
        val formTabRect = Rectangle(margin + tabW + 8f, tabY, tabW, tabH)
        detailTabRects.add(squadTabRect to 0)
        detailTabRects.add(formTabRect to 1)

        if (detailTab == 0) {
            renderDetailSquad(proj, w, h, team, infoY, infoH, tabY, tabH, contentTop, contentBottom,
                backPressed, backYOff, hasBgPng, squadTabRect, formTabRect)
        } else {
            renderDetailFormation(proj, w, h, team, infoY, infoH, tabY, tabH, contentTop, contentBottom,
                backPressed, backYOff, hasBgPng, squadTabRect, formTabRect)
        }
    }

    private fun drawDetailTabsShapes(
        shapes: ShapeRenderer, squadTabRect: Rectangle, formTabRect: Rectangle
    ) {
        val p0 = pressedKey == "dtab:0"
        val p1 = pressedKey == "dtab:1"
        val bg0 = when {
            detailTab == 0 && p0 -> Color(0.18f, 0.48f, 0.82f, 1f)
            detailTab == 0 -> Color(0.24f, 0.60f, 0.98f, 1f)
            p0 -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
            else -> Palette.SURFACE
        }
        val bg1 = when {
            detailTab == 1 && p1 -> Color(0.18f, 0.48f, 0.82f, 1f)
            detailTab == 1 -> Color(0.24f, 0.60f, 0.98f, 1f)
            p1 -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
            else -> Palette.SURFACE
        }
        val b0 = if (detailTab == 0) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
        val b1 = if (detailTab == 1) Color(1f, 1f, 1f, 0.5f) else Palette.BORDER
        Ui.roundedRectBordered(shapes, squadTabRect.x, squadTabRect.y, squadTabRect.width, squadTabRect.height, 10f, bg0, b0, 2f)
        Ui.roundedRectBordered(shapes, formTabRect.x, formTabRect.y, formTabRect.width, formTabRect.height, 10f, bg1, b1, 2f)
    }

    private fun drawDetailTabsText(squadTabRect: Rectangle, formTabRect: Rectangle) {
        drawCentered("SQUAD", squadTabRect.x + squadTabRect.width / 2f,
            squadTabRect.y + squadTabRect.height / 2f, 0.95f, Palette.TEXT_PRIMARY)
        drawCentered("FORMATION", formTabRect.x + formTabRect.width / 2f,
            formTabRect.y + formTabRect.height / 2f, 0.95f, Palette.TEXT_PRIMARY)
    }

    private fun renderDetailSquad(
        proj: Matrix4, w: Float, h: Float, team: Team,
        infoY: Float, infoH: Float, tabY: Float, tabH: Float,
        contentTop: Float, contentBottom: Float,
        backPressed: Boolean, backYOff: Float, hasBgPng: Boolean,
        squadTabRect: Rectangle, formTabRect: Rectangle
    ) {
        val players = team.players.sortedWith(
            compareByDescending<Player> { it.rating }.thenBy { it.position }.thenBy { it.name }
        )
        val rowH = 40f
        val rowGap = 4f
        val rowW = w - margin * 2f
        val contentH = if (players.isEmpty()) 0f else players.size * rowH + (players.size - 1) * rowGap
        val visibleH = (contentTop - contentBottom).coerceAtLeast(1f)
        scroll.maxOffset = max(0f, contentH - visibleH)
        scroll.offset = scroll.offset.coerceIn(0f, scroll.maxOffset)

        val ratingW = 46f
        val ratingH = 26f
        val pillW = 44f
        val pillH = 22f

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)
        }

        drawInfoCardShapes(game.shapes, w, team, infoY, infoH)
        drawDetailTabsShapes(game.shapes, squadTabRect, formTabRect)

        players.forEachIndexed { i, p ->
            val y = contentTop - rowH - i * (rowH + rowGap) + scroll.offset
            if (y + rowH < contentBottom || y > contentTop) return@forEachIndexed
            val cy = y + rowH / 2f
            val pc = posColor(p.position)
            val rc = ratingTier(p.rating)

            Ui.roundedRectBordered(game.shapes, margin, y, rowW, rowH, 8f,
                Palette.SURFACE, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, margin + 4f, y + 4f, 5f, rowH - 8f, 2.5f, pc)

            val numCx = margin + 30f
            game.shapes.color = Color(1f, 1f, 1f, 0.14f)
            game.shapes.circle(numCx, cy, 15f, 22)
            game.shapes.color = Palette.SURFACE_HI
            game.shapes.circle(numCx, cy, 13f, 22)

            val pillX = margin + 52f
            Ui.roundedRectFilled(game.shapes, pillX, cy - pillH / 2f, pillW, pillH, 6f, pc)

            val ratingX = margin + rowW - 14f - ratingW
            Ui.roundedRectFilled(game.shapes, ratingX, cy - ratingH / 2f, ratingW, ratingH, 6f, rc)
        }

        if (scroll.maxOffset > 0f) {
            val trackX = w - 12f
            val trackW = 5f
            val trackH = (contentTop - contentBottom).coerceAtLeast(1f)
            val ratio = (visibleH / contentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (scroll.maxOffset > 0f) scroll.offset / scroll.maxOffset else 0f
            val thumbY = contentTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            Ui.roundedRectFilled(game.shapes, trackX, contentBottom, trackW, trackH, trackW / 2f, Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f, Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)
        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("TEAM NEWS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)
        drawInfoCardText(w, team, infoY, infoH)
        drawDetailTabsText(squadTabRect, formTabRect)

        players.forEachIndexed { i, p ->
            val y = contentTop - rowH - i * (rowH + rowGap) + scroll.offset
            if (y + rowH < contentBottom || y > contentTop) return@forEachIndexed
            val cy = y + rowH / 2f
            val numCx = margin + 30f
            val pillX = margin + 52f
            val ratingX = margin + rowW - 14f - ratingW
            val pc = posColor(p.position)

            drawCentered("${p.number}", numCx, cy, 0.85f, Palette.TEXT_PRIMARY)
            drawCentered(p.position, pillX + pillW / 2f, cy, 0.62f, contrastText(pc))

            val nameStart = pillX + pillW + 12f
            val starsW = 78f
            val nameMaxW = (ratingX - 12f - starsW - nameStart).coerceAtLeast(80f)
            drawLeft(fitText(p.name, nameMaxW, 0.92f), nameStart, cy, 0.92f, Palette.TEXT_PRIMARY)

            val stars = Forms.stars(team.short, p.number)
            val starStr = "★".repeat(stars) + "☆".repeat(5 - stars)
            drawRight(starStr, ratingX - 8f, cy, 0.55f, Palette.ACCENT_GOLD)

            drawCentered("${p.rating}", ratingX + ratingW / 2f, cy, 1.05f, Color(0.06f, 0.08f, 0.12f, 1f))
        }

        game.batch.end()
    }

    private fun renderDetailFormation(
        proj: Matrix4, w: Float, h: Float, team: Team,
        infoY: Float, infoH: Float, tabY: Float, tabH: Float,
        contentTop: Float, contentBottom: Float,
        backPressed: Boolean, backYOff: Float, hasBgPng: Boolean,
        squadTabRect: Rectangle, formTabRect: Rectangle
    ) {
        val formations = Db.formations
        val formation = if (formations.isEmpty()) Formation("4-4-2", emptyList())
        else formations[formationIndex % formations.size]

        val starters = SquadExtras.starters(team, null)
        val arranged = arrangeForFormation(formation, starters)

        val availH = (contentTop - contentBottom).coerceAtLeast(200f)
        val pitchH = (availH - 6f).coerceAtLeast(200f)
        val pitchW = pitchH * 0.74f
        val pitchX = margin + 10f
        val pitchY = contentBottom + 2f
        val panelX = pitchX + pitchW + 20f
        val panelW = (w - panelX - margin).coerceAtLeast(200f)
        val panelY = pitchY
        val panelH = pitchH
        val panelTop = panelY + panelH

        val btnSize = 42f
        formL.set(panelX + 16f, panelTop - 78f, btnSize, btnSize)
        formR.set(panelX + panelW - 16f - btnSize, panelTop - 78f, btnSize, btnSize)
        val formNameCy = formL.y + btnSize / 2f
        val listLabelCy = formL.y - 18f
        val listTop = formL.y - 34f

        val availListH = (listTop - (panelY + 12f)).coerceAtLeast(60f)
        val rowH = ((availListH / 11f) - 2f).coerceIn(18f, 28f)
        val rowGap = 2f

        // Pass 1
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)
        }

        drawInfoCardShapes(game.shapes, w, team, infoY, infoH)
        drawDetailTabsShapes(game.shapes, squadTabRect, formTabRect)

        Ui.shadow(game.shapes, panelX, panelY, panelW, panelH, 14f, 0.32f)
        Ui.roundedRectBordered(game.shapes, panelX, panelY, panelW, panelH, 14f, Palette.SURFACE, Palette.BORDER, 2f)

        game.shapes.color = Color(0.11f, 0.42f, 0.16f, 1f)
        game.shapes.rect(pitchX, pitchY, pitchW, pitchH)
        val stripeCount = 12
        val stripeH = pitchH / stripeCount
        for (i in 0 until stripeCount step 2) {
            game.shapes.color = Color(0.13f, 0.46f, 0.18f, 1f)
            game.shapes.rect(pitchX, pitchY + i * stripeH, pitchW, stripeH)
        }

        val lp = pressedKey == "formL"
        val rp = pressedKey == "formR"
        val lYOff = if (lp) -2f else 0f
        val rYOff = if (rp) -2f else 0f
        val lBg = if (lp) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Color(0.15f, 0.22f, 0.34f, 0.92f)
        val rBg = if (rp) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Color(0.15f, 0.22f, 0.34f, 0.92f)
        Ui.roundedRectBordered(game.shapes, formL.x, formL.y + lYOff, formL.width, formL.height, 10f, lBg, Color(1f, 1f, 1f, 0.25f), 2f)
        Ui.roundedRectBordered(game.shapes, formR.x, formR.y + rYOff, formR.width, formR.height, 10f, rBg, Color(1f, 1f, 1f, 0.25f), 2f)

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)
        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)

        game.shapes.end()

        // Pass 2: pitch lines
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.color = Color(1f, 1f, 1f, 0.80f)
        val pl = pitchX + 8f
        val pb = pitchY + 8f
        val pw2 = pitchW - 16f
        val ph2 = pitchH - 16f
        game.shapes.rect(pl, pb, pw2, ph2)
        game.shapes.line(pl, pitchY + pitchH / 2f, pl + pw2, pitchY + pitchH / 2f)
        game.shapes.circle(pitchX + pitchW / 2f, pitchY + pitchH / 2f, 30f, 26)
        game.shapes.circle(pitchX + pitchW / 2f, pitchY + pitchH / 2f, 2.5f, 10)
        val paW = pw2 * 0.55f
        val paH = ph2 * 0.22f
        val paX = pitchX + (pitchW - paW) / 2f
        game.shapes.rect(paX, pb, paW, paH)
        game.shapes.rect(paX, pb + ph2 - paH, paW, paH)
        val gaW = pw2 * 0.26f
        val gaH = ph2 * 0.10f
        val gaX = pitchX + (pitchW - gaW) / 2f
        game.shapes.rect(gaX, pb, gaW, gaH)
        game.shapes.rect(gaX, pb + ph2 - gaH, gaW, gaH)
        game.shapes.end()

        // Pass 3: cards + right panel rows
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        val chipPad = 30f
        val cardW = 64f
        val cardH = 52f
        arranged.forEachIndexed { i, player ->
            val pos = formation.positions.getOrNull(i) ?: return@forEachIndexed
            val cx = pitchX + chipPad + (1f - pos.y) * (pitchW - chipPad * 2f)
            val cy = pitchY + chipPad + pos.x * (pitchH - chipPad * 2f)
            val x = cx - cardW / 2f
            val y = cy - cardH / 2f
            val rc = ratingTier(player.rating)

            Ui.shadow(game.shapes, x, y, cardW, cardH, 10f, 0.30f)
            Ui.roundedRectBordered(game.shapes, x, y, cardW, cardH, 10f,
                Color(0.08f, 0.11f, 0.17f, 1f), Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, x + 2f, y + cardH - 16f, cardW - 4f, 14f, 6f, team.primary)
            Ui.roundedRectFilled(game.shapes, x + 3f, y + cardH - 18f, 22f, 16f, 6f, rc)
            game.shapes.color = team.primary
            game.shapes.circle(cx, y + 20f, 12f, 16)
            game.shapes.color = Color(0.05f, 0.08f, 0.12f, 0.85f)
            game.shapes.circle(cx, y + 20f, 9f, 16)
        }

        arranged.forEachIndexed { i, player ->
            val rowY = listTop - rowH - i * (rowH + rowGap)
            if (rowY < panelY + 6f) return@forEachIndexed
            val pc = posColor(player.position)
            Ui.roundedRectFilled(game.shapes, panelX + 12f, rowY, panelW - 24f, rowH, 5f,
                Color(0.08f, 0.12f, 0.20f, 1f))
            Ui.roundedRectFilled(game.shapes, panelX + 14f, rowY + 3f, 4f, rowH - 6f, 2f, pc)
        }

        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("TEAM NEWS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)
        drawInfoCardText(w, team, infoY, infoH)
        drawDetailTabsText(squadTabRect, formTabRect)

        drawLeft("FORMATION", panelX + 16f, panelTop - 14f, 0.72f, Palette.TEXT_MUTED)
        drawCentered(fitText(formation.name, panelW - 130f, 1.05f),
            panelX + panelW / 2f, formNameCy, 1.05f, Palette.TEXT_PRIMARY)
        drawCentered("<", formL.x + formL.width / 2f,
            formL.y + lYOff + formL.height / 2f, 1.25f, Palette.TEXT_PRIMARY)
        drawCentered(">", formR.x + formR.width / 2f,
            formR.y + rYOff + formR.height / 2f, 1.25f, Palette.TEXT_PRIMARY)
        drawLeft("STARTING XI", panelX + 16f, listLabelCy, 0.75f, Palette.TEXT_MUTED)

        arranged.forEachIndexed { i, player ->
            val rowY = listTop - rowH - i * (rowH + rowGap)
            if (rowY < panelY + 6f) return@forEachIndexed
            val cy = rowY + rowH / 2f
            val pc = posColor(player.position)

            drawCentered("${player.number}", panelX + 28f, cy, 0.68f, Palette.TEXT_PRIMARY)
            drawLeft(player.position, panelX + 44f, cy, 0.62f, pc)
            val nameX = panelX + 82f
            val maxW = (panelX + panelW - 60f - nameX).coerceAtLeast(60f)
            drawLeft(fitText(player.name, maxW, 0.76f), nameX, cy, 0.76f, Palette.TEXT_PRIMARY)
            drawRight("${player.rating}", panelX + panelW - 18f, cy, 0.85f, Palette.ACCENT_GOLD)
        }

        arranged.forEachIndexed { i, player ->
            val pos = formation.positions.getOrNull(i) ?: return@forEachIndexed
            val cx = pitchX + chipPad + (1f - pos.y) * (pitchW - chipPad * 2f)
            val cy = pitchY + chipPad + pos.x * (pitchH - chipPad * 2f)
            val x = cx - cardW / 2f
            val y = cy - cardH / 2f

            drawCentered("${player.rating}", x + 14f, y + cardH - 10f, 0.62f, Color(0.06f, 0.08f, 0.12f, 1f))
            drawRight(player.position, x + cardW - 4f, y + cardH - 8f, 0.55f, Palette.TEXT_PRIMARY)
            drawCentered("${player.number}", cx, y + 20f, 0.72f, Palette.TEXT_PRIMARY)
            val surname = player.name.trim().split(" ").lastOrNull() ?: player.name
            drawCentered(fitText(surname, cardW + 12f, 0.58f), cx, y - 8f, 0.58f, Palette.TEXT_PRIMARY)
        }

        game.batch.end()
    }

    // ==================== HELPERS ====================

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
