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

class TeamManagementScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    private val backRect = Rectangle()
    private val formationL = Rectangle()
    private val formationR = Rectangle()
    private val starterHitRects = mutableListOf<Pair<Rectangle, Int>>()
    private val subHitRects = mutableListOf<Pair<Rectangle, Int>>()

    private var team: Team? = null
    private var formationIndex = 0
    private var selectedStarter = -1
    private var scrollSubs = 0f
    private var maxScrollSubs = 0f

    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var pressedKey: String? = null
    private var touchMoved = false

    private val headerH = 70f
    private val infoH = 56f
    private val margin = 20f
    private val chipPad = 28f
    private val cardW = 64f
    private val cardH = 52f

    override fun show() {
        team = game.playerTeam ?: game.masterLeague?.playerTeam ?: Db.allTeams().first()
        val f = game.playerFormation ?: Db.formations.first()
        formationIndex = Db.formations.indexOfFirst { it.name == f.name }.coerceAtLeast(0)
        if (game.playerTeam == null) game.playerTeam = team
        selectedStarter = -1
        scrollSubs = 0f
        pressedKey = null

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                downX = tmp.x; downY = tmp.y
                touchMoved = false
                downAction = null
                pressedKey = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { game.setScreen(MenuScreen(game)) }
                    return true
                }
                if (formationL.contains(tmp.x, tmp.y)) {
                    pressedKey = "formL"
                    downAction = {
                        formationIndex = (formationIndex - 1 + Db.formations.size) % Db.formations.size
                        game.playerFormation = Db.formations[formationIndex]
                    }
                    return true
                }
                if (formationR.contains(tmp.x, tmp.y)) {
                    pressedKey = "formR"
                    downAction = {
                        formationIndex = (formationIndex + 1) % Db.formations.size
                        game.playerFormation = Db.formations[formationIndex]
                    }
                    return true
                }
                starterHitRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val idx = it.second
                    pressedKey = "starter:$idx"
                    downAction = { selectedStarter = if (selectedStarter == idx) -1 else idx }
                    return true
                }
                subHitRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val idx = it.second
                    pressedKey = "sub:$idx"
                    downAction = { swapWithSub(idx) }
                    return true
                }
                return true
            }

            override fun touchDragged(sx: Int, sy: Int, ptr: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                if (maxScrollSubs > 0f && selectedStarter < 0) {
                    val dy = tmp.y - downY
                    scrollSubs = (scrollSubs + dy).coerceIn(0f, maxScrollSubs)
                }
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
                }
                downY = tmp.y
                return true
            }

            override fun touchUp(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
                return true
            }
        }
    }

    private fun swapWithSub(subIdx: Int) {
        val t = team ?: return
        if (selectedStarter < 0) return
        val starters = SquadExtras.starters(t, game.playerSquad).toMutableList()
        val subs = SquadExtras.bench(t, game.playerSquad)
        if (selectedStarter >= starters.size || subIdx >= subs.size) return
        starters[selectedStarter] = subs[subIdx]
        game.playerSquad = starters.map { it.number }.toMutableList()
        selectedStarter = -1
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

    override fun render(delta: Float) {
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val t = team ?: return

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "team_management.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.58f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("team_management.png") != null
        val formation = Db.formations[formationIndex]
        val starters = SquadExtras.starters(t, game.playerSquad)
        val subs = SquadExtras.bench(t, game.playerSquad)

        val contentY = margin
        val contentH = h - headerH - infoH - margin * 2f
        val pitchW = contentH * 0.74f
        val pitchH = contentH
        val pitchX = margin
        val pitchY = contentY
        val subsX = pitchX + pitchW + 20f
        val subsW = w - subsX - margin
        val subsY = contentY
        val subsH = contentH

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        formationL.set(pitchX + 14f, pitchY + pitchH - 62f, 44f, 44f)
        formationR.set(pitchX + pitchW - 58f, pitchY + pitchH - 62f, 44f, 44f)

        starterHitRects.clear()
        subHitRects.clear()

        val subCardH = 78f
        val subCardGap = 8f
        val subCols = 3
        val subColW = (subsW - 24f - 8f * (subCols - 1)) / subCols

        val posChips = mutableListOf<Pair<Float, Float>>()
        starters.forEachIndexed { i, _ ->
            val pos = formation.positions.getOrNull(i) ?: return@forEachIndexed
            val cx = pitchX + chipPad + (1f - pos.y) * (pitchW - chipPad * 2f)
            val cy = pitchY + chipPad + pos.x * (pitchH - chipPad * 2f)
            posChips.add(cx to cy)
        }

        val subHeaderH = 44f
        val subListTop = subsY + subsH - subHeaderH - 8f
        val subListBottom = subsY + 12f
        val rows = (subs.size + subCols - 1) / subCols
        val subContentH = rows * (subCardH + subCardGap) - subCardGap
        val subVisibleH = subListTop - subListBottom
        maxScrollSubs = max(0f, subContentH - subVisibleH)
        scrollSubs = scrollSubs.coerceIn(0f, maxScrollSubs)

        val backPressed = pressedKey == "back"
        val backYOff = if (backPressed) -2f else 0f
        val formLPressed = pressedKey == "formL"
        val formRPressed = pressedKey == "formR"
        val formLYOff = if (formLPressed) -2f else 0f
        val formRYOff = if (formRPressed) -2f else 0f
        val infoY = h - headerH - infoH
        val hasTeamBadgePng = ScreenArt.getTeamBadge(t.name) != null

        // ============ PASS 1: BACKGROUND + PITCH BASE ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
                Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)
        }

        game.shapes.color = Color(0.11f, 0.42f, 0.16f, 1f)
        game.shapes.rect(pitchX, pitchY, pitchW, pitchH)
        val stripeCount = 12
        val stripeH = pitchH / stripeCount
        for (i in 0 until stripeCount step 2) {
            game.shapes.color = Color(0.13f, 0.46f, 0.18f, 1f)
            game.shapes.rect(pitchX, pitchY + i * stripeH, pitchW, stripeH)
        }

        game.shapes.end()

        // ============ PASS 2: PITCH LINES (under cards) ============
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(1f, 1f, 1f, 0.85f)
        val pl = pitchX + 10f
        val pb = pitchY + 10f
        val pw2 = pitchW - 20f
        val ph2 = pitchH - 20f
        game.shapes.rect(pl, pb, pw2, ph2)
        game.shapes.line(pl, pitchY + pitchH / 2f, pl + pw2, pitchY + pitchH / 2f)
        game.shapes.circle(pitchX + pitchW / 2f, pitchY + pitchH / 2f, 48f, 32)
        game.shapes.circle(pitchX + pitchW / 2f, pitchY + pitchH / 2f, 3f, 12)
        val paW = 130f
        val paH = 240f
        game.shapes.rect(pl, pitchY + pitchH / 2f - paH / 2f, paW, paH)
        game.shapes.rect(pl + pw2 - paW, pitchY + pitchH / 2f - paH / 2f, paW, paH)
        val gaW = 50f
        val gaH = 140f
        game.shapes.rect(pl, pitchY + pitchH / 2f - gaH / 2f, gaW, gaH)
        game.shapes.rect(pl + pw2 - gaW, pitchY + pitchH / 2f - gaH / 2f, gaW, gaH)
        game.shapes.end()

        // ============ PASS 3: HEADER, PANELS, BUTTONS, CARDS ============
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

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

        // Info bar
        Ui.shadow(game.shapes, margin, infoY, w - margin * 2f, infoH - 8f, 12f, 0.28f)
        Ui.roundedRectBordered(game.shapes, margin, infoY, w - margin * 2f, infoH - 8f, 12f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, margin + 4f, infoY + 4f, 8f, infoH - 16f, 4f, t.primary)

        // Formation buttons
        val formLBg = if (formLPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
                      else Color(0.15f, 0.22f, 0.34f, 0.92f)
        val formRBg = if (formRPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
                      else Color(0.15f, 0.22f, 0.34f, 0.92f)
        Ui.roundedRectBordered(game.shapes, formationL.x, formationL.y + formLYOff,
            formationL.width, formationL.height, 10f, formLBg, Color(1f, 1f, 1f, 0.25f), 2f)
        Ui.roundedRectBordered(game.shapes, formationR.x, formationR.y + formRYOff,
            formationR.width, formationR.height, 10f, formRBg, Color(1f, 1f, 1f, 0.25f), 2f)

        // Subs panel
        Ui.shadow(game.shapes, subsX, subsY, subsW, subsH, 14f, 0.35f)
        Ui.roundedRectBordered(game.shapes, subsX, subsY, subsW, subsH, 14f,
            Palette.SURFACE, Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, subsX + 6f, subsY + subsH - subHeaderH, subsW - 12f,
            subHeaderH, 10f, Color(0.10f, 0.14f, 0.22f, 1f))

        // Pitch player cards
        posChips.forEachIndexed { i, p ->
            val (cx, cy) = p
            val player = starters.getOrNull(i) ?: return@forEachIndexed
            val isSel = i == selectedStarter
            val isPressed = pressedKey == "starter:$i"
            val x = cx - cardW / 2f
            val y = cy - cardH / 2f
            starterHitRects.add(Rectangle(x - 4f, y - 4f, cardW + 8f, cardH + 8f) to i)

            val cardBg = if (isPressed) Color(0.05f, 0.07f, 0.11f, 1f)
                         else Color(0.08f, 0.11f, 0.17f, 1f)
            val cardBorder = if (isSel) Palette.ACCENT_GOLD else Palette.BORDER
            val cardBorderW = if (isSel) 3f else 1.5f

            Ui.shadow(game.shapes, x, y, cardW, cardH, 10f, 0.35f)
            Ui.roundedRectBordered(game.shapes, x, y, cardW, cardH, 10f,
                cardBg, cardBorder, cardBorderW)

            // Top kit strip
            Ui.roundedRectFilled(game.shapes, x + 2f, y + cardH - 16f, cardW - 4f, 14f, 6f, t.primary)
            // Rating pill
            Ui.roundedRectFilled(game.shapes, x + 3f, y + cardH - 18f, 22f, 16f, 6f,
                ratingTier(player.rating))
            // Shirt disc (if no portrait PNG)
            if (ScreenArt.getPlayerPortrait(player.name, t.name) == null) {
                game.shapes.color = t.primary
                game.shapes.circle(cx, y + 20f, 12f, 16)
                game.shapes.color = Color(0.05f, 0.08f, 0.12f, 0.85f)
                game.shapes.circle(cx, y + 20f, 9f, 16)
            }
        }

        // Sub cards
        subs.forEachIndexed { i, player ->
            val row = i / subCols
            val col = i % subCols
            val cardX = subsX + 12f + col * (subColW + 8f)
            val cardY = subListTop - subCardH - row * (subCardH + subCardGap) + scrollSubs
            if (cardY + subCardH < subListBottom || cardY > subListTop) return@forEachIndexed
            subHitRects.add(Rectangle(cardX, cardY, subColW, subCardH) to i)

            val isPressed = pressedKey == "sub:$i"
            val cardBg = if (isPressed) Color(0.09f, 0.12f, 0.20f, 1f)
                         else Color(0.13f, 0.18f, 0.28f, 1f)
            Ui.shadow(game.shapes, cardX, cardY, subColW, subCardH, 10f, 0.28f)
            Ui.roundedRectBordered(game.shapes, cardX, cardY, subColW, subCardH, 10f,
                cardBg, Palette.BORDER, 1.5f)

            val badgeS = 48f
            val badgeX = cardX + 8f
            val badgeY = cardY + (subCardH - badgeS) / 2f
            if (ScreenArt.getPlayerPortrait(player.name, t.name) == null) {
                Ui.roundedRectFilled(game.shapes, badgeX, badgeY, badgeS, badgeS, 10f,
                    ratingTier(player.rating))
            }
            Ui.roundedRectFilled(game.shapes, cardX + 62f, cardY + 8f, 46f, 20f, 10f,
                posColor(player.position))
        }

        // Scrollbar
        if (maxScrollSubs > 0f) {
            val trackX = subsX + subsW - 10f
            val trackW = 5f
            val trackTop = subListTop
            val trackBottom = subListBottom
            val trackH = trackTop - trackBottom
            val ratio = (subVisibleH / subContentH).coerceIn(0.1f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = (scrollSubs / maxScrollSubs).coerceIn(0f, 1f)
            val thumbY = trackTop - thumbH - travel * scrollRatio
            Ui.roundedRectFilled(game.shapes, trackX, trackBottom, trackW, trackH, trackW / 2f,
                Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f,
                Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        game.shapes.end()

        // ============ PASS 4: ART + TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("TEAM MANAGEMENT", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        val infoCenterY = infoY + (infoH - 8f) / 2f
        val infoBadgeX = margin + 32f
        val drewTeamBadge = ScreenArt.drawTeamBadge(
            batch = game.batch,
            teamName = t.name,
            cx = infoBadgeX,
            cy = infoCenterY,
            radius = 16f,
            fallbackLabel = t.short
        )
        val infoTextX = if (drewTeamBadge || hasTeamBadgePng) margin + 56f else margin + 22f

        drawLeft(fitText(t.name, w - infoTextX - 180f, 1.15f),
            infoTextX, infoY + (infoH - 8f) - 22f, 1.15f, Palette.TEXT_PRIMARY)
        drawLeft("OVR ${t.overall}   ATT ${t.attack}   MID ${t.midfield}   DEF ${t.defense}",
            infoTextX, infoY + 18f, 0.80f, Palette.TEXT_MUTED)

        drawCentered(fitText(formation.name, pitchW - 130f, 1.1f),
            pitchX + pitchW / 2f, pitchY + pitchH - 40f, 1.1f, Color.WHITE)
        drawCentered("<", formationL.x + formationL.width / 2f,
            formationL.y + formLYOff + formationL.height / 2f, 1.3f, Palette.TEXT_PRIMARY)
        drawCentered(">", formationR.x + formationR.width / 2f,
            formationR.y + formRYOff + formationR.height / 2f, 1.3f, Palette.TEXT_PRIMARY)

        // Pitch card portraits + text
        posChips.forEachIndexed { i, p ->
            val (cx, cy) = p
            val player = starters.getOrNull(i) ?: return@forEachIndexed
            val x = cx - cardW / 2f
            val y = cy - cardH / 2f

            val hasPortrait = ScreenArt.getPlayerPortrait(player.name, t.name) != null
            if (hasPortrait) {
                ScreenArt.drawPlayerPortrait(
                    batch = game.batch,
                    x = cx - 12f,
                    y = y + 8f,
                    width = 24f,
                    height = 24f,
                    playerName = player.name,
                    teamName = t.name
                )
            }

            drawCentered("${player.rating}", x + 14f, y + cardH - 10f, 0.62f,
                Color(0.06f, 0.08f, 0.12f, 1f))
            drawRight(player.position, x + cardW - 4f, y + cardH - 8f, 0.55f, Palette.TEXT_PRIMARY)
            if (!hasPortrait) {
                drawCentered("${player.number}", cx, y + 20f, 0.72f, Palette.TEXT_PRIMARY)
            }
            val surname = player.name.trim().split(" ").lastOrNull() ?: player.name
            drawCentered(fitText(surname, cardW + 12f, 0.62f), cx, y - 8f, 0.62f, Palette.TEXT_PRIMARY)
        }

        drawLeft("SUBSTITUTES (${subs.size})", subsX + 16f,
            subsY + subsH - subHeaderH / 2f, 1.1f, Color(0.75f, 0.85f, 0.95f, 1f))

        // Sub card portraits + text
        subs.forEachIndexed { i, player ->
            val row = i / subCols
            val col = i % subCols
            val cardX = subsX + 12f + col * (subColW + 8f)
            val cardY = subListTop - subCardH - row * (subCardH + subCardGap) + scrollSubs
            if (cardY + subCardH < subListBottom || cardY > subListTop) return@forEachIndexed

            val badgeS = 48f
            val badgeX = cardX + 8f
            val badgeY = cardY + (subCardH - badgeS) / 2f
            val hasPortrait = ScreenArt.getPlayerPortrait(player.name, t.name) != null
            if (hasPortrait) {
                ScreenArt.drawPlayerPortrait(
                    batch = game.batch,
                    x = badgeX,
                    y = badgeY,
                    width = badgeS,
                    height = badgeS,
                    playerName = player.name,
                    teamName = t.name
                )
            } else {
                drawCentered("${player.rating}", badgeX + badgeS / 2f, cardY + subCardH / 2f, 1.15f,
                    Color(0.08f, 0.08f, 0.12f, 1f))
            }
            drawCentered(player.position, cardX + 62f + 23f, cardY + 17f, 0.70f,
                Color(0.08f, 0.08f, 0.12f, 1f))
            drawLeft(fitText(player.name, subColW - 122f, 0.85f),
                cardX + 62f, cardY + subCardH - 18f, 0.85f, Palette.TEXT_PRIMARY)
        }

        if (selectedStarter >= 0) {
            drawCentered("TAP A SUBSTITUTE TO SWAP", pitchX + pitchW / 2f, pitchY - 8f,
                0.85f, Color(1f, 0.85f, 0.3f, 1f))
        }

        // Reset font state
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
