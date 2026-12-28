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

class SettingsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()
    private val rows = mutableListOf<Triple<Rectangle, String, () -> Unit>>()

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) { game.settings.save(); game.setScreen(MenuScreen(game)); return true }
                rows.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.third?.invoke()
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.05f, 0.10f, 0.15f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.end()

        val headerH = 70f
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.05f, 0.08f, 0.95f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.end()

        backRect.set(18f, h - headerH + 7f, 56f, 56f)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.2f, 0.4f, 0.6f, 1f)
        game.shapes.rect(backRect.x, backRect.y, backRect.width, backRect.height)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.8f)
        layout.setText(game.font, "SETTINGS")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h - headerH / 2f + layout.height / 2f)
        game.font.data.setScale(1.4f)
        layout.setText(game.font, "<")
        game.font.draw(game.batch, layout, backRect.x + backRect.width / 2f - layout.width / 2f, backRect.y + backRect.height / 2f + layout.height / 2f)
        game.batch.end()

        rows.clear()
        val rowH = 74f
        val rowGap = 12f
        val margin = 80f
        val rowW = w - margin * 2
        var y = h - headerH - 40f - rowH
        val s = game.settings

        fun addRow(label: String, value: String, onClick: () -> Unit) {
            val rect = Rectangle(margin, y, rowW, rowH)
            rows.add(Triple(rect, label, onClick))
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.16f, 0.22f, 1f)
            game.shapes.rect(margin, y, rowW, rowH)
            game.shapes.setColor(0.2f, 0.5f, 0.8f, 1f)
            game.shapes.rect(margin, y, 8f, rowH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(1.2f)
            layout.setText(game.font, label)
            game.font.draw(game.batch, layout, margin + 24f, y + rowH / 2f + layout.height / 2f)
            game.font.color = Color(0.9f, 0.7f, 0.1f, 1f)
            layout.setText(game.font, value)
            game.font.draw(game.batch, layout, margin + rowW - layout.width - 24f, y + rowH / 2f + layout.height / 2f)
            game.batch.end()
            y -= rowH + rowGap
        }

        addRow("Difficulty: ${s.difficulty.label}", "TAP TO CYCLE") {
            val all = Difficulty.values()
            s.difficulty = all[(s.difficulty.ordinal + 1) % all.size]
            s.save()
        }

        val durations = listOf(40, 60, 90, 180, 300, 480, 600)
        addRow("Match Duration: ${s.matchSeconds}s", "TAP TO CYCLE") {
            val idx = durations.indexOf(s.matchSeconds)
            s.matchSeconds = durations[(idx + 1) % durations.size]
            s.save()
        }

        addRow("Camera: ${s.camera.label}", "TAP TO CYCLE") {
            val all = CameraAngle.values()
            s.camera = all[(s.camera.ordinal + 1) % all.size]
            s.save()
        }

        val colors = listOf("White" to Color.WHITE, "Yellow" to Color.YELLOW, "Orange" to Color.ORANGE, "Cyan" to Color.CYAN, "Pink" to Color.PINK)
        addRow("Ball Color: ${colors.firstOrNull { it.second == s.ballColor }?.first ?: "White"}", "TAP TO CYCLE") {
            val idx = colors.indexOfFirst { it.second == s.ballColor }
            s.ballColor = colors[(idx + 1) % colors.size].second
            s.save()
        }

        addRow("Sound: ${if (s.soundOn) "ON" else "OFF"}", "TAP TO TOGGLE") {
            s.soundOn = !s.soundOn
            s.save()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
