package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport

class SplashScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tapPos = Vector3()
    private val startBtn = Rectangle(460f, 108f, 360f, 84f)

    private var logoTex: Texture? = null
    private var initStarted = false
    private var assetsReady = false

    override fun show() {
        if (logoTex == null && Gdx.files.internal("logo.png").exists()) {
            logoTex = runCatching { Texture(Gdx.files.internal("logo.png")) }.getOrNull()
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tapPos.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tapPos)
                if (assetsReady && startBtn.contains(tapPos.x, tapPos.y)) {
                    game.setScreen(MenuScreen(game))
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        if (!initStarted) {
            initStarted = true
            runCatching { Match3D.ensureInit() }
            assetsReady = true
        }

        val w = viewport.worldWidth
        val h = viewport.worldHeight

        Gdx.gl.glClearColor(0.08f, 0.36f, 0.14f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        game.camera.update()
        val proj = game.camera.combined

        // Green pitch framing & Start button
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.11f, 0.46f, 0.18f, 1f)
        game.shapes.rect(36f, 36f, w - 72f, h - 72f)

        // Subtle center circle accent
        game.shapes.setColor(1f, 1f, 1f, 0.16f)
        game.shapes.circle(w / 2f, h * 0.56f, 185f, 64)
        game.shapes.setColor(0.11f, 0.46f, 0.18f, 1f)
        game.shapes.circle(w / 2f, h * 0.56f, 179f, 64)

        // Start Game button
        val btnCol = if (assetsReady) Color(0.12f, 0.72f, 0.34f, 1f) else Color(0.16f, 0.34f, 0.22f, 1f)
        game.shapes.setColor(btnCol)
        game.shapes.rect(startBtn.x, startBtn.y, startBtn.width, startBtn.height)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        logoTex?.let { tex ->
            val size = 280f
            game.batch.draw(tex, (w - size) / 2f, h * 0.56f - size / 2f, size, size)
        }

        val status = if (assetsReady) "READY FOR KICKOFF" else "LOADING PITCH & ASSETS..."
        game.font.data.setScale(0.75f)
        game.font.color = Color(0.92f, 1f, 0.94f, 1f)
        layout.setText(game.font, status)
        game.font.draw(game.batch, layout, (w - layout.width) / 2f, startBtn.y + startBtn.height + 42f)

        val btnLabel = if (assetsReady) "START GAME" else "LOADING..."
        game.font.data.setScale(1.05f)
        game.font.color = Color.WHITE
        layout.setText(game.font, btnLabel)
        game.font.draw(
            game.batch,
            layout,
            startBtn.x + (startBtn.width - layout.width) / 2f,
            startBtn.y + (startBtn.height + layout.height) / 2f
        )
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
    }

    override fun pause() {}
    override fun resume() {}
    override fun hide() {}

    override fun dispose() {
        logoTex?.dispose()
        logoTex = null
    }
}
