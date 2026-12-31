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
import kotlin.math.min
import kotlin.math.sqrt

class SquadScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val resetRect = Rectangle()
    private val kickoffRect = Rectangle()
    private val starterRects = mutableListOf<Pair<Rectangle, Player>>()
    private val benchRects = mutableListOf<Pair<Rectangle, Player>>()

    private val benchScroll = ScrollState()
    private var scrollStartedOnBench = false

    private var selectedStarter: Player? = null
    private var team: Team = Db.allTeams().first()
    private var isPreMatch = false

    private var downX = 0f
    private var downY = 0f
    private var pressedKey: String? = null
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    private val headerH = 70f
    private val margin = 40f
    private val rowH = 42f
    private val rowGap = 4f

    // layout helpers populated each frame
    private var colWFrame = 0f
    private var leftXFrame = 0f
    private var rightXFrame = 0f
    private var listTopFrame = 0f
    private var benchVisibleBottom = 60f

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

    private fun resolveLiveTeam(): Team {
        val ml = game.masterLeague ?: game.masterWorld
        val liveTeam = ml?.playerTeam ?: game.playerTeam ?: Db.allTeams().first()
        if (ml != null) {
            game.masterLeague = ml
            game.masterWorld = ml
        }
        game.playerTeam = liveTeam

        // Deduplicate by name so newly committed signings never get dropped or double-counted
        val uniqueByName = linkedMapOf<String, Player>()
        for (p in liveTeam.players) {
            uniqueByName.putIfAbsent(p.name, p)
        }
        if (uniqueByName.size != liveTeam.players.size) {
            liveTeam.players.clear()
            liveTeam.players.addAll(uniqueByName.values)
        }
        return liveTeam
    }

    private fun isSamePlayer(a: Player?, b: Player?): Boolean {
        if (a == null || b == null) return false
        return a === b || (a.name == b.name && a.position == b.position)
    }

    override fun show() {
        team = resolveLiveTeam()
        isPreMatch = game.opponentTeam != null && game.matchContext != MatchContext.QUICK
        selectedStarter = null
        pressedKey = null
        downAction = null
        benchScroll.reset()
        scrollStartedOnBench = false

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y
                touchMoved = false
                downAction = null
                pressedKey = null

                // Did this touch start inside the bench area?
                scrollStartedOnBench = tmp.x >= rightXFrame && tmp.y <= listTopFrame
                if (scrollStartedOnBench) benchScroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { handleBack() }
                    return true
                }
                if (isPreMatch && kickoffRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "kickoff"
                    downAction = { launchMatch() }
                    return true
                }
                if (resetRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "reset"
                    downAction = { game.playerSquad = null; selectedStarter = null }
                    return true
                }
                benchRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val benchPlayer = it.second
                    pressedKey = "bench:${benchPlayer.name}:${benchPlayer.number}"
                    downAction = {
                        val sel = selectedStarter
                        if (sel != null) {
                            swapPlayers(sel, benchPlayer)
                            selectedStarter = null
                        }
                    }
                    return true
                }
                starterRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let {
                    val starterPlayer = it.second
                    pressedKey = "starter:${starterPlayer.name}:${starterPlayer.number}"
                    downAction = { selectedStarter = starterPlayer }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (scrollStartedOnBench) benchScroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                benchScroll.touchUp()
                scrollStartedOnBench = false
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedKey = null
                return true
            }
        }
    }

    private fun handleBack() {
        if (isPreMatch) {
            game.opponentTeam = null
            when (game.matchContext) {
                MatchContext.MASTER_LEAGUE -> game.setScreen(MasterLeagueScreen(game))
                MatchContext.LEAGUE -> game.setScreen(LeagueScreen(game))
                MatchContext.TOURNAMENT -> game.setScreen(TournamentsScreen(game))
                else -> game.setScreen(MenuScreen(game))
            }
        } else {
            game.setScreen(MenuScreen(game))
        }
    }

    private fun launchMatch() {
        game.playerFormation = game.playerFormation ?: Db.formations.first()
        game.setScreen(MatchScreen(game))
    }

    private fun swapPlayers(starter: Player, benchPlayer: Player) {
        val currentSquad = game.playerSquad?.toMutableList() ?: run {
            SquadExtras.starters(team, null).map { it.number }.toMutableList()
        }
        val idx = currentSquad.indexOf(starter.number)
        if (idx >= 0) {
            currentSquad[idx] = benchPlayer.number
            game.playerSquad = currentSquad
        }
        game.masterLeague?.let { MasterLeagueLoopHooks.onSaveAll(it) }
    }

    /** Convert world rect to screen pixels and enable scissor clipping. */
    private fun enableBenchScissor(x: Float, y: Float, w: Float, h: Float) {
        val screenW = Gdx.graphics.width.toFloat()
        val screenH = Gdx.graphics.height.toFloat()
        val scaleX = screenW / viewport.worldWidth
        val scaleY = screenH / viewport.worldHeight
        val sX = (x * scaleX).toInt()
        val sW = (w * scaleX).toInt()
        val sH = (h * scaleY).toInt()
        val sY = (screenH - (y + h) * scaleY).toInt()
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST)
        Gdx.gl.glScissor(sX.coerceAtLeast(0), sY.coerceAtLeast(0), sW.coerceAtLeast(0), sH.coerceAtLeast(0))
    }

    override fun render(delta: Float) {
        benchScroll.update(delta)
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        team = resolveLiveTeam()

        val starters = SquadExtras.starters(team, game.playerSquad)
        val bench = SquadExtras.bench(team, game.playerSquad)

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        if (isPreMatch) {
            kickoffRect.set(w - 196f, h - headerH + 14f, 180f, 42f)
            resetRect.set(w - 332f, h - headerH + 14f, 124f, 42f)
        } else {
            kickoffRect.set(0f, 0f, 0f, 0f)
            resetRect.set(w - 180f, h - headerH + 14f, 164f, 42f)
        }

        val colW = w / 2f - margin * 1.5f
        val leftX = margin
        val rightX = w / 2f + margin / 2f
        val sectionHeaderCy = h - headerH - 30f
        val listTop = sectionHeaderCy - 26f

        // Store layout for touch handling
        colWFrame = colW
        leftXFrame = leftX
        rightXFrame = rightX
        listTopFrame = listTop
        benchVisibleBottom = 60f

        // Compute bench scroll range
        val benchContentH = bench.size * (rowH + rowGap)
        val benchVisibleH = (listTop - benchVisibleBottom).coerceAtLeast(1f)
        benchScroll.maxOffset = maxOf(0f, benchContentH - benchVisibleH)
        benchScroll.offset = benchScroll.offset.coerceIn(0f, benchScroll.maxOffset)

        starterRects.clear()
        benchRects.clear()

        val backPressed = pressedKey == "back"
        val resetPressed = pressedKey == "reset"
        val kickoffPressed = pressedKey == "kickoff"
        val backYOff = if (backPressed) -2f else 0f
        val resetYOff = if (resetPressed) -2f else 0f
        val kickoffYOff = if (kickoffPressed) -2f else 0f

        val numBadgeOffset = 28f
        val pillXOffset = 52f
        val pillW = 44f
        val pillH = 22f
        val ratingW = 44f
        val ratingH = 26f
        val ratingRightPad = 14f

        // ============ SHAPES ============
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        roundedGradient(game.shapes, 0f, 0f, w, h, 0f,
            Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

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

        // Reset button
        val resetBg = if (resetPressed) Color(0.35f, 0.13f, 0.13f, 1f)
                      else Color(0.55f, 0.20f, 0.20f, 1f)
        Ui.roundedRectBordered(game.shapes, resetRect.x, resetRect.y + resetYOff,
            resetRect.width, resetRect.height, 10f, resetBg,
            Color(0.95f, 0.4f, 0.4f, 0.55f), 2f)

        // Kickoff button (pre-match only)
        if (isPreMatch) {
            val kickBg = if (kickoffPressed) Color(0.16f, 0.56f, 0.24f, 1f)
                         else Color(0.22f, 0.72f, 0.30f, 1f)
            Ui.roundedRectBordered(game.shapes, kickoffRect.x, kickoffRect.y + kickoffYOff,
                kickoffRect.width, kickoffRect.height, 10f, kickBg,
                Color(0.5f, 0.95f, 0.55f, 0.55f), 2f)
        }

        // Starter rows (fixed, no scroll)
        starters.forEachIndexed { i, p ->
            val rowY = listTop - rowH - i * (rowH + rowGap)
            val rect = Rectangle(leftX, rowY, colW, rowH)
            starterRects.add(rect to p)
            val isSel = isSamePlayer(selectedStarter, p)
            val isPressed = pressedKey == "starter:${p.name}:${p.number}"
            val bg = when {
                isPressed -> Palette.SURFACE.cpy().lerp(Color.BLACK, 0.25f)
                isSel -> Color(0.22f, 0.17f, 0.07f, 1f)
                else -> Palette.SURFACE
            }
            val border = if (isSel) Palette.ACCENT_GOLD else Palette.BORDER
            val borderW = if (isSel) 2.5f else 1.5f
            val pc = posColor(p.position)
            val rc = ratingTier(p.rating)
            val numCy = rect.y + rect.height / 2f

            Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 8f,
                if (isPressed) 0.14f else 0.28f)
            Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height,
                8f, bg, border, borderW)
            Ui.roundedRectFilled(game.shapes, rect.x + 3f, rect.y + 7f, 4f, rect.height - 14f, 2f, pc)

            game.shapes.color = Color(1f, 1f, 1f, 0.14f)
            game.shapes.circle(rect.x + numBadgeOffset, numCy, 16f, 20)
            game.shapes.color = Palette.SURFACE_HI
            game.shapes.circle(rect.x + numBadgeOffset, numCy, 14f, 20)

            Ui.roundedRectFilled(game.shapes, rect.x + pillXOffset, numCy - pillH / 2f,
                pillW, pillH, 6f, pc)

            val ratingX = rect.x + rect.width - ratingW - ratingRightPad
            Ui.roundedRectFilled(game.shapes, ratingX, numCy - ratingH / 2f,
                ratingW, ratingH, 6f, rc)
        }

        // Bench rows WITH scissor clipping + scroll offset
        enableBenchScissor(rightX - 4f, benchVisibleBottom, colW + 8f, listTop - benchVisibleBottom + 4f)
        bench.forEachIndexed { i, p ->
            val rowY = listTop - rowH - i * (rowH + rowGap) + benchScroll.offset
            val rowTop = rowY + rowH
            if (rowTop <= benchVisibleBottom || rowY >= listTop) return@forEachIndexed

            val rect = Rectangle(rightX, rowY, colW, rowH)
            benchRects.add(rect to p)
            val isPressed = pressedKey == "bench:${p.name}:${p.number}"
            val canSwap = selectedStarter != null
            val bg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.25f)
                     else Palette.SURFACE
            val border = if (canSwap) Color(1f, 0.85f, 0.3f, 0.55f) else Palette.BORDER
            val pc = posColor(p.position)
            val rc = ratingTier(p.rating)
            val numCy = rect.y + rect.height / 2f

            Ui.shadow(game.shapes, rect.x, rect.y, rect.width, rect.height, 8f,
                if (isPressed) 0.14f else 0.28f)
            Ui.roundedRectBordered(game.shapes, rect.x, rect.y, rect.width, rect.height,
                8f, bg, border, 1.5f)
            Ui.roundedRectFilled(game.shapes, rect.x + 3f, rect.y + 7f, 4f, rect.height - 14f, 2f, pc)

            game.shapes.color = Color(1f, 1f, 1f, 0.14f)
            game.shapes.circle(rect.x + numBadgeOffset, numCy, 16f, 20)
            game.shapes.color = Palette.SURFACE_HI
            game.shapes.circle(rect.x + numBadgeOffset, numCy, 14f, 20)

            Ui.roundedRectFilled(game.shapes, rect.x + pillXOffset, numCy - pillH / 2f,
                pillW, pillH, 6f, pc)

            val ratingX = rect.x + rect.width - ratingW - ratingRightPad
            Ui.roundedRectFilled(game.shapes, ratingX, numCy - ratingH / 2f,
                ratingW, ratingH, 6f, rc)
        }
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST)

        // Bench scrollbar (drawn after clip is disabled)
        if (benchScroll.maxOffset > 0f) {
            val trackX = rightX + colW + 6f
            val trackW = 5f
            val trackH = (listTop - benchVisibleBottom).coerceAtLeast(1f)
            val ratio = (benchVisibleH / benchContentH).coerceIn(0.05f, 1f)
            val thumbH = (trackH * ratio).coerceAtLeast(28f)
            val travel = (trackH - thumbH).coerceAtLeast(1f)
            val scrollRatio = if (benchScroll.maxOffset > 0f) benchScroll.offset / benchScroll.maxOffset else 0f
            val thumbY = listTop - thumbH - travel * scrollRatio.coerceIn(0f, 1f)
            Ui.roundedRectFilled(game.shapes, trackX, benchVisibleBottom, trackW, trackH, trackW / 2f,
                Color(1f, 1f, 1f, 0.10f))
            Ui.roundedRectFilled(game.shapes, trackX, thumbY, trackW, thumbH, trackW / 2f,
                Color(0.4f, 0.7f, 0.95f, 0.85f))
        }

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        val title = if (isPreMatch) "PRE-MATCH LINEUP" else "MY SQUAD"
        val titleX = if (isPreMatch) w * 0.36f else w / 2f
        drawCentered(title, titleX, h - headerH / 2f, 1.55f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)
        drawCentered("RESET", resetRect.x + resetRect.width / 2f,
            resetRect.y + resetYOff + resetRect.height / 2f, 0.95f, Palette.TEXT_PRIMARY)
        if (isPreMatch) {
            drawCentered("KICK OFF", kickoffRect.x + kickoffRect.width / 2f,
                kickoffRect.y + kickoffYOff + kickoffRect.height / 2f, 0.95f, Palette.TEXT_PRIMARY)
        }

        // Section headers
        drawLeft("STARTING XI", leftX, sectionHeaderCy, 1.25f, Palette.ACCENT_GOLD)
        drawRight("${starters.size}", leftX + colW, sectionHeaderCy, 0.95f, Palette.TEXT_MUTED)
        drawLeft("BENCH", rightX, sectionHeaderCy, 1.25f, Palette.ACCENT_GOLD)
        drawRight("${bench.size}", rightX + colW, sectionHeaderCy, 0.95f, Palette.TEXT_MUTED)

        // Starter text
        starterRects.forEach { (rect, p) ->
            val numCy = rect.y + rect.height / 2f
            val pillX = rect.x + pillXOffset
            val ratingX = rect.x + rect.width - ratingW - ratingRightPad
            val pillTextCol = if (p.position == "GK") Color(0.06f, 0.08f, 0.12f, 1f)
                              else Color.WHITE

            drawCentered("${p.number}", rect.x + numBadgeOffset, numCy, 0.85f, Palette.TEXT_PRIMARY)
            drawCentered(p.position, pillX + pillW / 2f, numCy, 0.62f, pillTextCol)

            val nameStart = pillX + pillW + 12f
            val starsW = 80f
            val nameMaxW = ratingX - 12f - starsW - nameStart
            drawLeft(fitText(p.name, nameMaxW, 0.92f), nameStart, numCy, 0.92f, Palette.TEXT_PRIMARY)

            val stars = Forms.stars(team.short, p.number)
            val starStr = "★".repeat(stars) + "☆".repeat(5 - stars)
            drawRight(starStr, ratingX - 10f, numCy, 0.55f, Palette.ACCENT_GOLD)

            drawCentered("${p.rating}", ratingX + ratingW / 2f, numCy, 1.05f,
                Color(0.06f, 0.08f, 0.12f, 1f))
        }

        // Bench text WITH scissor
        enableBenchScissor(rightX - 4f, benchVisibleBottom, colW + 8f, listTop - benchVisibleBottom + 4f)
        benchRects.forEach { (rect, p) ->
            val numCy = rect.y + rect.height / 2f
            val pillX = rect.x + pillXOffset
            val ratingX = rect.x + rect.width - ratingW - ratingRightPad
            val pillTextCol = if (p.position == "GK") Color(0.06f, 0.08f, 0.12f, 1f)
                              else Color.WHITE

            drawCentered("${p.number}", rect.x + numBadgeOffset, numCy, 0.85f, Palette.TEXT_PRIMARY)
            drawCentered(p.position, pillX + pillW / 2f, numCy, 0.62f, pillTextCol)

            val nameStart = pillX + pillW + 12f
            val starsW = 80f
            val nameMaxW = ratingX - 12f - starsW - nameStart
            drawLeft(fitText(p.name, nameMaxW, 0.92f), nameStart, numCy, 0.92f, Palette.TEXT_PRIMARY)

            val stars = Forms.stars(team.short, p.number)
            val starStr = "★".repeat(stars) + "☆".repeat(5 - stars)
            drawRight(starStr, ratingX - 10f, numCy, 0.55f, Palette.ACCENT_GOLD)

            drawCentered("${p.rating}", ratingX + ratingW / 2f, numCy, 1.05f,
                Color(0.06f, 0.08f, 0.12f, 1f))
        }
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST)

        // Hint
        if (selectedStarter != null) {
            drawCentered("TAP A BENCH PLAYER TO SWAP", w / 2f, 30f, 1.05f,
                Color(1f, 0.85f, 0.3f, 1f))
        } else {
            drawCentered("Tap a starter, then a bench player to swap", w / 2f, 30f, 0.85f,
                Palette.TEXT_MUTED)
        }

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
                    inset = maxOf(inset, r - sqrt(maxOf(0f, r * r - d * d)))
                }
                if (distTop < r) {
                    val d = r - distTop
                    inset = maxOf(inset, r - sqrt(maxOf(0f, r * r - d * d)))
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
