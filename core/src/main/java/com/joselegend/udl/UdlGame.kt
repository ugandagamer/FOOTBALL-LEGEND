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
import com.badlogic.gdx.utils.viewport.ExtendViewport

class UdlGame : Game() {
    lateinit var batch: SpriteBatch
    lateinit var shapes: ShapeRenderer
    lateinit var camera: OrthographicCamera
    lateinit var font: BitmapFont
    lateinit var settings: GameSettings

    var playerTeam: Team? = null
    var opponentTeam: Team? = null
    var playerFormation: Formation? = null
    var currentTournament: TournamentState? = null
    var leagueState: LeagueState? = null
    var masterLeague: MasterLeagueState? = null
    var career: CareerStats = CareerStats()
    var lastResult: MatchResult? = null
    var matchContext: MatchContext = MatchContext.QUICK

    override fun create() {
        batch = SpriteBatch()
        shapes = ShapeRenderer()
        camera = OrthographicCamera()
        font = BitmapFont()
        settings = GameSettings.load()
        setScreen(SplashScreen(this))
    }

    override fun dispose() {
        batch.dispose()
        shapes.dispose()
        font.dispose()
    }
}

class SplashScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val buttonW = 400f
    private val buttonH = 120f
    private var buttonX = 440f
    private var buttonY = 180f
    private var centerX = 640f
    private var centerY = 360f

    private fun recompute() {
        centerX = viewport.worldWidth / 2f
        centerY = viewport.worldHeight / 2f
        buttonX = centerX - buttonW / 2f
        buttonY = centerY - 200f
    }

    override fun show() {
        recompute()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (tmp.x >= buttonX && tmp.x <= buttonX + buttonW &&
                    tmp.y >= buttonY && tmp.y <= buttonY + buttonH) {
                    game.setScreen(MenuScreen(game))
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.35f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)
        game.shapes.setColor(0.08f, 0.45f, 0.08f, 1f)
        val stripes = 12
        val sw = viewport.worldWidth / stripes
        for (i in 0 until stripes step 2) game.shapes.rect(sw * i, 0f, sw, viewport.worldHeight)
        game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
        game.shapes.rect(buttonX, buttonY, buttonW, buttonH)
        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(4f)
        layout.setText(game.font, "UDL")
        game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY + 180f)
        game.font.data.setScale(1.6f)
        layout.setText(game.font, "Uganda Dream League")
        game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY + 90f)
        game.font.color = Color.BLACK
        game.font.data.setScale(2.2f)
        layout.setText(game.font, "START")
        game.font.draw(game.batch, layout, centerX - layout.width / 2f, buttonY + buttonH / 2f + layout.height / 2f)
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true); recompute() }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
