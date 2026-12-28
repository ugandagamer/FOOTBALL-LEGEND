package com.joselegend.udl

import com.badlogic.gdx.Game
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.FitViewport

class UdlGame : Game() {
    lateinit var batch: SpriteBatch
    lateinit var shapes: ShapeRenderer
    lateinit var camera: OrthographicCamera
    lateinit var font: BitmapFont

    override fun create() {
        batch = SpriteBatch()
        shapes = ShapeRenderer()
        camera = OrthographicCamera()
        camera.setToOrtho(false, 720f, 1280f)
        font = BitmapFont()
        setScreen(SplashScreen(this))
    }

    override fun dispose() {
        batch.dispose()
        shapes.dispose()
        font.dispose()
    }
}

class SplashScreen(private val game: UdlGame) : Screen {
    private val viewport = FitViewport(720f, 1280f, game.camera)
    private val layout = GlyphLayout()
    private val buttonX = 160f
    private val buttonY = 380f
    private val buttonW = 400f
    private val buttonH = 140f
    private val tmp = Vector3()

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (tmp.x >= buttonX && tmp.x <= buttonX + buttonW &&
                    tmp.y >= buttonY && tmp.y <= buttonY + buttonH) {
                    game.setScreen(MatchScreen(game))
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.1f, 0.3f, 0.1f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()

        game.shapes.projectionMatrix = game.camera.combined
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, 720f, 1280f)
        game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
        game.shapes.rect(buttonX, buttonY, buttonW, buttonH)
        game.shapes.end()

        game.batch.projectionMatrix = game.camera.combined
        game.batch.begin()

        game.font.color = Color.WHITE
        game.font.data.setScale(3.5f)
        layout.setText(game.font, "UDL")
        game.font.draw(game.batch, layout, 360f - layout.width / 2f, 950f)

        game.font.data.setScale(1.5f)
        layout.setText(game.font, "Uganda Dream League")
        game.font.draw(game.batch, layout, 360f - layout.width / 2f, 860f)

        game.font.color = Color.BLACK
        game.font.data.setScale(2f)
        layout.setText(game.font, "START")
        game.font.draw(game.batch, layout, 360f - layout.width / 2f, buttonY + buttonH / 2f + layout.height / 2f)

        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val viewport = FitViewport(720f, 1280f, game.camera)
    private val layout = GlyphLayout()

    override fun show() {
        Gdx.input.inputProcessor = null
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.4f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()

        game.batch.projectionMatrix = game.camera.combined
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(2.5f)
        layout.setText(game.font, "MATCH READY")
        game.font.draw(game.batch, layout, 360f - layout.width / 2f, 640f)
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
