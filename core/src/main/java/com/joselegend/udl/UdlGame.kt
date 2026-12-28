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
    lateinit var hudCamera: OrthographicCamera
    lateinit var font: BitmapFont
    lateinit var layout: GlyphLayout

    val save = SaveState()
    var matchOpponent: TeamInfo = GameDatabase.teams[1]

    override fun create() {
        batch = SpriteBatch()
        shapes = ShapeRenderer()
        hudCamera = OrthographicCamera()
        font = BitmapFont()
        layout = GlyphLayout()
        save.load()
        matchOpponent = GameDatabase.teams.firstOrNull { it.id != save.selectedTeamId } ?: GameDatabase.teams[1]
        setScreen(SplashScreen(this))
    }

    override fun dispose() {
        batch.dispose()
        shapes.dispose()
        font.dispose()
    }
}

class SplashScreen(private val game: UdlGame) : Screen {
    private val viewport = FitViewport(1280f, 720f, game.hudCamera)
    private val tmp = Vector3()
    private val buttonW = 420f
    private val buttonH = 115f
    private val buttonX = 430f
    private val buttonY = 180f

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (tmp.x >= buttonX && tmp.x <= buttonX + buttonW &&
                    tmp.y >= buttonY && tmp.y <= buttonY + buttonH) {
                    game.setScreen(MainMenuScreen(game))
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.12f, 0.22f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.hudCamera.update()

        game.shapes.projectionMatrix = game.hudCamera.combined
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.08f, 0.42f, 0.14f, 1f)
        game.shapes.rect(0f, 0f, 1280f, 720f)
        game.shapes.setColor(0.9f, 0.72f, 0.12f, 1f)
        game.shapes.rect(buttonX, buttonY, buttonW, buttonH)
        game.shapes.end()

        Ui.label(game, "UDL", 640f, 520f, 4.5f, Color.WHITE, centerX = true)
        Ui.label(game, "UGANDA DREAM LEAGUE", 640f, 445f, 1.6f, Color(1f, 0.9f, 0.3f, 1f), centerX = true)
        Ui.label(game, "11 v 11 • Premier League • La Liga • Bundesliga", 640f, 395f, 1.1f, Color(0.85f, 0.95f, 1f, 1f), centerX = true)
        Ui.label(game, "START", 640f, buttonY + 48f, 2.2f, Color.BLACK, centerX = true)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
