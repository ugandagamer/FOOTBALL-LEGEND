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

    private data class SettingRow(
        val rect: Rectangle,
        val title: String,
        val value: String,
        val accent: Color,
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

    override fun show() {
        pressedKey = null
        downAction = null
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y
                touchMoved = false
                downAction = null
                pressedKey = null

                if (backRect.contains(tmp.x, tmp.y)) {
                    pressedKey = "back"
                    downAction = { game.settings.save(); game.setScreen(MenuScreen(game)) }
                    return true
                }
                rows.firstOrNull { it.rect.contains(tmp.x, tmp.y) }?.let { row ->
                    pressedKey = "row:${row.title}"
                    downAction = { row.action() }
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedKey = null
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

    override fun render(delta: Float) {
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

        val durations = listOf(40, 60, 90, 180, 300, 480, 600)
        val ballColors = listOf(
            "White" to Color.WHITE,
            "Yellow" to Color.YELLOW,
            "Orange" to Color.ORANGE,
            "Cyan" to Color.CYAN,
            "Pink" to Color.PINK
        )
        val ballColorName = ballColors.firstOrNull { it.second == s.ballColor }?.first ?: "White"

        val rowW = w - margin * 2f
        var y = h - headerH - 40f - rowH

        fun addRow(title: String, value: String, accent: Color, action: () -> Unit) {
            val rect = Rectangle(margin, y, rowW, rowH)
            rows.add(SettingRow(rect, title, value, accent, action))
            y -= rowH + rowGap
        }

        addRow("DIFFICULTY", s.difficulty.label, Palette.ACCENT_GOLD) {
            val all = Difficulty.values()
            s.difficulty = all[(s.difficulty.ordinal + 1) % all.size]
            s.save()
        }
        addRow("MATCH DURATION", "${s.matchSeconds}s", Color(0.3f, 0.62f, 1f, 1f)) {
            val idx = durations.indexOf(s.matchSeconds)
            s.matchSeconds = durations[(idx + 1) % durations.size]
            s.save()
        }
        addRow("CAMERA", s.camera.label, Color(0.3f, 0.85f, 0.45f, 1f)) {
            val all = CameraAngle.values()
            s.camera = all[(s.camera.ordinal + 1) % all.size]
            s.save()
        }
        addRow("BALL COLOR", ballColorName, s.ballColor.cpy()) {
            val idx = ballColors.indexOfFirst { it.second == s.ballColor }
            s.ballColor = ballColors[(idx + 1) % ballColors.size].second
            s.save()
        }
        addRow("SOUND", if (s.soundOn) "ON" else "OFF",
            if (s.soundOn) Palette.ACCENT_GREEN else Palette.DANGER_RED
        ) {
            s.soundOn = !s.soundOn
            s.save()
        }

        val backPressed = pressedKey == "back"
        val backYOff = if (backPressed) -2f else 0f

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

        // Rows
        rows.forEach { row ->
            val isPressed = pressedKey == "row:${row.title}"
            val cardBg = if (isPressed) Palette.SURFACE.cpy().lerp(Color.BLACK, 0.2f)
                         else Palette.SURFACE
            Ui.shadow(game.shapes, row.rect.x, row.rect.y, row.rect.width, row.rect.height,
                14f, if (isPressed) 0.15f else 0.32f)
            Ui.roundedRectBordered(game.shapes, row.rect.x, row.rect.y,
                row.rect.width, row.rect.height, 14f, cardBg, Palette.BORDER, 2f)

            // Accent strip
            Ui.roundedRectFilled(game.shapes, row.rect.x + 6f, row.rect.y + 10f,
                8f, row.rect.height - 20f, 4f, row.accent)

            // Value pill
            val pillW = 200f
            val pillH = 42f
            val pillX = row.rect.x + row.rect.width - pillW - 20f
            val pillY = row.rect.y + (row.rect.height - pillH) / 2f
            val borderCol = row.accent.cpy().apply { a = 0.7f }
            Ui.roundedRectBordered(game.shapes, pillX, pillY, pillW, pillH, pillH / 2f,
                Color(0.08f, 0.12f, 0.20f, 1f), borderCol, 2f)
        }

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("SETTINGS", w / 2f, h - headerH / 2f, 1.7f, Palette.TEXT_PRIMARY)
        drawCentered("<", backRect.x + backRect.width / 2f,
            backRect.y + backYOff + backRect.height / 2f, 1.4f, Palette.TEXT_PRIMARY)

        rows.forEach { row ->
            drawLeft(row.title, row.rect.x + 30f, row.rect.y + row.rect.height / 2f + 12f,
                1.05f, Palette.TEXT_PRIMARY)
            drawLeft("tap to change", row.rect.x + 30f, row.rect.y + row.rect.height / 2f - 18f,
                0.72f, Palette.TEXT_MUTED)

            val pillW = 200f
            val pillX = row.rect.x + row.rect.width - pillW - 20f
            val pillCy = row.rect.y + row.rect.height / 2f
            drawCentered(fitText(row.value, pillW - 30f, 1.05f),
                pillX + pillW / 2f, pillCy, 1.05f, row.accent)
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

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
