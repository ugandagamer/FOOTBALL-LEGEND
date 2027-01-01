package com.joselegend.udl

import com.badlogic.gdx.Game
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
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
    var playerSquad: MutableList<Int>? = null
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

        font = BitmapFont().apply {
            region.texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
            setUseIntegerPositions(false)
            color.set(Color.WHITE)
        }

        settings = GameSettings.load()
        SaveManager.loadAll(this)
        setScreen(SplashScreen(this))
    }

    override fun dispose() {
        masterLeague?.saveToFile()
        SaveManager.saveAll(this)
        batch.dispose()
        shapes.dispose()
        font.dispose()
    }

    override fun pause() {
        masterLeague?.saveToFile()
        SaveManager.saveAll(this)
    }
}

class SplashScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val buttonRect = Rectangle()

    private var centerX = 640f
    private var centerY = 360f
    private var logoX = 0f
    private var logoY = 0f
    private var logoSize = 270f
    private var buttonX = 0f
    private var buttonY = 0f
    private var buttonW = 420f
    private var buttonH = 92f

    private var logoTex: Texture? = null
    private var initStarted = false
    private var assetsReady = false
    private var pressed = false

    private fun recompute() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        centerX = w / 2f
        centerY = h / 2f

        logoSize = (h * 0.36f).coerceIn(190f, 290f)
        logoX = centerX - logoSize / 2f
        logoY = h * 0.44f

        buttonW = (w * 0.34f).coerceIn(300f, 460f)
        buttonH = (h * 0.13f).coerceIn(76f, 104f)
        buttonX = centerX - buttonW / 2f
        buttonY = h * 0.13f
        buttonRect.set(buttonX, buttonY, buttonW, buttonH)
    }

    private fun ensureLogoLoaded() {
        if (logoTex == null && Gdx.files.internal("logo.png").exists()) {
            logoTex = runCatching {
                Texture(Gdx.files.internal("logo.png")).apply {
                    setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
                }
            }.getOrNull()
        }
    }

    override fun show() {
        viewport.update(Gdx.graphics.width, Gdx.graphics.height, true)
        recompute()
        ensureLogoLoaded()
        pressed = false

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (assetsReady && buttonRect.contains(tmp.x, tmp.y)) {
                    pressed = true
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pressed) {
                    pressed = false
                    tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                    viewport.unproject(tmp)
                    if (assetsReady && buttonRect.contains(tmp.x, tmp.y)) {
                        game.setScreen(MenuScreen(game))
                    }
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        if (!initStarted) {
            initStarted = true
            ensureLogoLoaded()
            runCatching { Match3D.ensureInit() }
            assetsReady = true
        }

        val w = viewport.worldWidth
        val h = viewport.worldHeight

        Gdx.gl.glClearColor(0.07f, 0.34f, 0.13f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        game.camera.update()
        val proj = game.camera.combined

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Green pitch stripes
        val stripes = 12
        val stripeW = w / stripes
        for (i in 0 until stripes) {
            game.shapes.color = if (i % 2 == 0) {
                Color(0.09f, 0.41f, 0.16f, 1f)
            } else {
                Color(0.13f, 0.50f, 0.20f, 1f)
            }
            game.shapes.rect(i * stripeW, 0f, stripeW + 1f, h)
        }

        // Subtle center circle & touchline accent
        game.shapes.color = Color(1f, 1f, 1f, 0.22f)
        game.shapes.circle(centerX, logoY + logoSize / 2f, logoSize * 0.72f, 64)
        game.shapes.color = Color(0.11f, 0.45f, 0.18f, 1f)
        game.shapes.circle(centerX, logoY + logoSize / 2f, logoSize * 0.69f, 64)

        // Start Game button
        val yOff = if (pressed) -3f else 0f
        val btnCol = when {
            !assetsReady -> Color(0.14f, 0.28f, 0.18f, 0.95f)
            pressed -> Color(0.09f, 0.55f, 0.25f, 1f)
            else -> Color(0.14f, 0.74f, 0.34f, 1f)
        }
        Ui.shadow(game.shapes, buttonX, buttonY + yOff, buttonW, buttonH, 16f, 0.35f)
        Ui.roundedRectBordered(
            game.shapes, buttonX, buttonY + yOff, buttonW, buttonH,
            16f, btnCol, Color(1f, 1f, 1f, 0.35f), 2f
        )

        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        logoTex?.let { tex ->
            game.batch.draw(tex, logoX, logoY, logoSize, logoSize)
        }

        val status = if (assetsReady) "READY FOR KICKOFF" else "LOADING PITCH & ASSETS..."
        drawScaledCentered(status, centerX, buttonY + buttonH + 34f, 1.0f, Color(0.92f, 1f, 0.94f, 1f))
        drawScaledCentered(
            if (assetsReady) "START GAME" else "LOADING...",
            centerX,
            buttonY + yOff + buttonH / 2f,
            1.65f,
            Color.WHITE
        )

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawScaledCentered(
        text: String,
        cx: Float,
        cy: Float,
        scale: Float,
        color: Color
    ) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, text)
        game.font.draw(
            game.batch,
            layout,
            cx - layout.width / 2f,
            cy + layout.height / 2f
        )
        game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        recompute()
    }

    override fun pause() {}
    override fun resume() {}
    override fun hide() {}

    override fun dispose() {
        logoTex?.dispose()
        logoTex = null
    }
}
