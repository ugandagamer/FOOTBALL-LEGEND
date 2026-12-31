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

class SettingsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val scroll = ScrollState()

    private data class SettingRow(
        val rect: Rectangle,
        val title: String,
        val subtitle: String,
        val value: String,
        val accent: Color,
        val minusRect: Rectangle? = null,
        val plusRect: Rectangle? = null,
        val action: () -> Unit
    )
    private val rows = mutableListOf<SettingRow>()

    private var downX = 0f
    private var downY = 0f
    private var pressedKey: String? = null
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false

    private val headerH = 70f
    private val rowH = 78f
    private val rowGap = 14f
    private val margin = 80f

    private val durationMinutes = listOf(1, 5, 8, 10, 15)
    private val durationSeconds = durationMinutes.map { it * 60 }

    private val ballColors = listOf(
        "White" to Color.WHITE,
        "Yellow" to Color.YELLOW,
        "Orange" to Color.ORANGE,
        "Cyan" to Color.CYAN,
        "Pink" to Color.PINK
    )

    private val cameraOrder = listOf("TV", "GOAL_TO_GOAL", "SIDELINE", "BALL")

    override fun show() {
        pressedKey = null
        downAction = null
        scroll.reset()

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                downAction = null
                pressedKey = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = {
                        game.settings.save()
                        game.setScreen(MenuScreen(game))
                    }
                    return true
                }

                if (tmp.y < viewport.worldHeight - headerH) {
                    scroll.touchDown(tmp.y)
                }

                rows.firstOrNull { it.rect.contains(tmp.x, tmp.y) }?.let { row ->
                    when {
                        row.minusRect?.contains(tmp.x, tmp.y) == true -> {
                            pressedKey = "minus:${row.title}"
                            downAction = { adjustCameraDistance(-5) }
                        }
                        row.plusRect?.contains(tmp.x, tmp.y) == true -> {
                            pressedKey = "plus:${row.title}"
                            downAction = { adjustCameraDistance(+5) }
                        }
                        else -> {
                            pressedKey = "row:${row.title}"
                            downAction = { row.action() }
                        }
                    }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 14f || abs(tmp.y - downY) > 14f) {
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

    private fun snapDistance(value: Int): Int =
        (Math.round(value / 5f) * 5).coerceIn(10, 100)

    private fun adjustCameraDistance(delta: Int) {
        val s = game.settings
        val current = readCameraDistance(s)
        val rawNext = current + delta
        val next = when {
            rawNext > 100 -> 10
            rawNext < 10 -> 100
            else -> snapDistance(rawNext)
        }
        writeCameraDistance(s, next)
        s.save()
    }

    private fun readCameraDistance(s: Any): Int {
        val raw = runCatching { s.javaClass.getField("cameraDistance").getInt(s) }
            .getOrElse { Gdx.app.getPreferences("udl_settings").getInteger("cameraDistance", 50) }
        return snapDistance(raw)
    }

    private fun writeCameraDistance(s: Any, value: Int) {
        val snapped = snapDistance(value)
        runCatching { s.javaClass.getField("cameraDistance").setInt(s, snapped) }
        Gdx.app.getPreferences("udl_settings").putInteger("cameraDistance", snapped).flush()
    }

    private fun currentCameraKey(angle: CameraAngle): String {
        val pref = Gdx.app.getPreferences("udl_settings").getString("camera_mode", "")
        if (pref in cameraOrder) return pref
        return when {
            angle.name.contains("GOAL", true) -> "GOAL_TO_GOAL"
            angle.name.contains("SIDE", true) -> "SIDELINE"
            angle.name.contains("BALL", true) -> "BALL"
            angle.name.contains("TV", true) -> "TV"
            else -> "TV"
        }
    }

    private fun cameraLabelFromKey(key: String): String = when (key) {
        "GOAL_TO_GOAL" -> "Goal to Goal"
        "SIDELINE" -> "Sideline"
        "BALL" -> "Ball"
        else -> "TV"
    }

    private fun cycleCameraMode() {
        val s = game.settings
        val curKey = currentCameraKey(s.camera)
        val nextKey = cameraOrder[(cameraOrder.indexOf(curKey) + 1).coerceAtLeast(0) % cameraOrder.size]
        Gdx.app.getPreferences("udl_settings").putString("camera_mode", nextKey).flush()

        val all = CameraAngle.values()
        val matched = all.firstOrNull { enumVal ->
            when (nextKey) {
                "GOAL_TO_GOAL" -> enumVal.name.contains("GOAL", true)
                "SIDELINE" -> enumVal.name.contains("SIDE", true)
                "BALL" -> enumVal.name.contains("BALL", true)
                else -> enumVal.name.contains("TV", true)
            }
        }
        if (matched != null) {
            s.camera = matched
        } else if (all.isNotEmpty()) {
            s.camera = all[(s.camera.ordinal + 1) % all.size]
        }
        s.save()
    }

    private fun readBoolPref(fieldName: String, defaultVal: Boolean): Boolean =
        runCatching { game.settings.javaClass.getField(fieldName).getBoolean(game.settings) }
            .getOrElse { Gdx.app.getPreferences("udl_settings").getBoolean(fieldName, defaultVal) }

    private fun writeBoolPref(fieldName: String, value: Boolean) {
        runCatching { game.settings.javaClass.getField(fieldName).setBoolean(game.settings, value) }
        Gdx.app.getPreferences("udl_settings").putBoolean(fieldName, value).flush()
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
        val s = game.settings

        backRect.set(16f, h - headerH + 8f, 56f, 54f)
        rows.clear()

        val ballColorName = ballColors.firstOrNull { it.second == s.ballColor }?.first ?: "White"
        val currentMin = (s.matchSeconds / 60).let { m -> if (m in durationMinutes) m else 5 }
        val camKey = currentCameraKey(s.camera)
        val camDist = readCameraDistance(s)
        val autoSubs = readBoolPref("autoSubs", false)
        val aiSubs = readBoolPref("aiSubsEnabled", true)

        val rowW = w - margin * 2f
        val topPad = 28f
        var y = h - headerH - topPad - rowH + scroll.offset

        fun addRow(
            title: String,
            subtitle: String,
            value: String,
            accent: Color,
            stepControls: Boolean = false,
            action: () -> Unit
        ) {
            val rect = Rectangle(margin, y, rowW, rowH)
            val minusRect = if (stepControls) Rectangle(rect.x + rect.width - 330f, rect.y + 18f, 50f, 42f) else null
            val plusRect = if (stepControls) Rectangle(rect.x + rect.width - 74f, rect.y + 18f, 50f, 42f) else null
            rows.add(SettingRow(rect, title, subtitle, value, accent, minusRect, plusRect, action))
            y -= rowH + rowGap
        }

        addRow("DIFFICULTY", "tap to change", s.difficulty.label, Palette.ACCENT_GOLD) {
            val all = Difficulty.values()
            s.difficulty = all[(s.difficulty.ordinal + 1) % all.size]
            s.save()
        }

        addRow("MATCH DURATION", "1, 5, 8, 10, or 15 min", "$currentMin min", Color(0.3f, 0.62f, 1f, 1f)) {
            val idx = durationSeconds.indexOf(s.matchSeconds)
            val nextIdx = if (idx == -1) 1 else (idx + 1) % durationSeconds.size
            s.matchSeconds = durationSeconds[nextIdx]
            s.save()
        }

        addRow("CAMERA VIEW", "TV, Goal to Goal, Sideline, Ball", cameraLabelFromKey(camKey), Color(0.3f, 0.85f, 0.45f, 1f)) {
            cycleCameraMode()
        }

        addRow("CAMERA DISTANCE", "range 10–100 (step -5 / +5)", "$camDist", Color(0.35f, 0.82f, 0.95f, 1f), stepControls = true) {
            adjustCameraDistance(+5)
        }

        addRow("QUICK SUBS", "user substitutions mode", if (autoSubs) "AUTO" else "MANUAL",
            if (autoSubs) Palette.ACCENT_GREEN else Palette.ACCENT_GOLD
        ) {
            writeBoolPref("autoSubs", !autoSubs)
            s.save()
        }

        addRow("AI SUBS", "show AI teams making subs", if (aiSubs) "ON" else "OFF",
            if (aiSubs) Palette.ACCENT_GREEN else Palette.DANGER_RED
        ) {
            writeBoolPref("aiSubsEnabled", !aiSubs)
            s.save()
        }

        addRow("BALL COLOR", "tap to change", ballColorName, s.ballColor.cpy()) {
            val idx = ballColors.indexOfFirst { it.second == s.ballColor }
            s.ballColor = ballColors[(idx + 1) % ballColors.size].second
            s.save()
        }

        addRow("SOUND", "tap to change", if (s.soundOn) "ON" else "OFF",
            if (s.soundOn) Palette.ACCENT_GREEN else Palette.DANGER_RED
        ) {
            s.soundOn = !s.soundOn
            s.save()
        }

        val contentHeight = rows.size * rowH + (rows.size - 1).coerceAtLeast(0) * rowGap + topPad * 2f
        scroll.updateMax(contentHeight, h - headerH)

        val backPressed = pressedKey == "back"
        val backYOff = if (backPressed) -2f else 0f

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        roundedGradient(game.shapes, 0f, 0f, w, h, 0f, Color(0.10f, 0.15f, 0.24f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18)

        rows.forEach { row ->
            if (row.rect.y + row.rect.height < 0f || row.rect.y > h - headerH) return@forEach
            val isPressed = pressedKey == "row:${row.title}"
            val cardBg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
            Ui.shadow(game.shapes, row.rect.x, row.rect.y, row.rect.width, row.rect.height, 14f, if (isPressed) 0.15f else 0.32f)
            Ui.roundedRectBordered(game.shapes, row.rect.x, row.rect.y, row.rect.width, row.rect.height, 14f, cardBg, Palette.BORDER, 2f)
            Ui.roundedRectFilled(game.shapes, row.rect.x + 6f, row.rect.y + 10f, 8f, row.rect.height - 20f, 4f, row.accent)

            val borderCol = row.accent.cpy().apply { a = 0.7f }
            if (row.minusRect != null && row.plusRect != null) {
                val pillW = 196f
                val pillH = 42f
                val pillX = row.minusRect.x + row.minusRect.width + 6f
                val pillY = row.rect.y + (row.rect.height - pillH) / 2f
                val minusBg = if (pressedKey == "minus:${row.title}") Color(0.22f, 0.30f, 0.44f, 1f) else Color(0.14f, 0.20f, 0.30f, 1f)
                val plusBg = if (pressedKey == "plus:${row.title}") Color(0.22f, 0.30f, 0.44f, 1f) else Color(0.14f, 0.20f, 0.30f, 1f)
                Ui.roundedRectBordered(game.shapes, row.minusRect.x, row.minusRect.y, row.minusRect.width, row.minusRect.height, 10f, minusBg, borderCol, 2f)
                Ui.roundedRectBordered(game.shapes, pillX, pillY, pillW, pillH, pillH / 2f, Color(0.08f, 0.12f, 0.20f, 1f), borderCol, 2f)
                Ui.roundedRectBordered(game.shapes, row.plusRect.x, row.plusRect.y, row.plusRect.width, row.plusRect.height, 10f, plusBg, borderCol, 2f)
            } else {
                val pillW = 200f
                val pillH = 42f
                val pillX = row.rect.x + row.rect.width - pillW - 20f
                val pillY = row.rect.y + (row.rect.height - pillH) / 2f
                Ui.roundedRectBordered(game.shapes, pillX, pillY, pillW, pillH, pillH / 2f, Color(0.08f, 0.12f, 0.20f, 1f), borderCol, 2f)
            }
        }

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        val backBg = if (backPressed) Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f) else Palette.SURFACE
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y + backYOff, backRect.width, backRect.height, 10f, backBg, Palette.BORDER, 2f)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        rows.forEach { row ->
            if (row.rect.y + row.rect.height < 0f || row.rect.y > h - headerH) return@forEach
            drawLeft(row.title, row.rect.x + 30f, row.rect.y + row.rect.height / 2f + 12f, 1.05f, Palette.TEXT_PRIMARY)
            drawLeft(row.subtitle, row.rect.x + 30f, row.rect.y + row.rect.height / 2f - 18f, 0.72f, Palette.TEXT_MUTED)

            if (row.minusRect != null && row.plusRect != null) {
                drawCentered("-5", row.minusRect.x + row.minusRect.width / 2f, row.minusRect.y + row.minusRect.height / 2f, 0.82f, row.accent)
                val pillW = 196f
                val pillX = row.minusRect.x + row.minusRect.width + 6f
                drawCentered(row.value, pillX + pillW / 2f, row.rect.y + row.rect.height / 2f, 1.05f, row.accent)
                drawCentered("+5", row.plusRect.x + row.plusRect.width / 2f, row.plusRect.y + row.plusRect.height / 2f, 0.82f, row.accent)
            } else {
                val pillW = 200f
                val pillX = row.rect.x + row.rect.width - pillW - 20f
                val pillCy = row.rect.y + row.rect.height / 2f
                drawCentered(fitText(row.value, pillW - 30f, 1.05f), pillX + pillW / 2f, pillCy, 1.05f, row.accent)
            }
        }

        drawCentered("SETTINGS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)
        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun roundedGradient(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, radius: Float, topColor: Color, bottomColor: Color, steps: Int) {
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
                if (distBottom < r) { val d = r - distBottom; inset = maxOf(inset, r - sqrt(maxOf(0f, r * r - d * d))) }
                if (distTop < r) { val d = r - distTop; inset = maxOf(inset, r - sqrt(maxOf(0f, r * r - d * d))) }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) { game.font.data.setScale(1f); return str }
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) { game.font.data.setScale(1f); return "$s.." }
        }
        game.font.data.setScale(1f)
        return "$s.."
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color.set(color); layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f); game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
