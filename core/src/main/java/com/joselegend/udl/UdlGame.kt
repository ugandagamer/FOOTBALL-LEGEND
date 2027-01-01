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
        ScreenArt.disposeAll()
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

    private var buttonX = 0f
    private var buttonY = 0f
    private var buttonW = 400f
    private var buttonH = 88f

    private var logoTex: Texture? = null
    private var logoLoadError: String? = null
    private var initStarted = false
    private var assetsReady = false
    private var pressed = false

    private fun recompute() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        buttonW = (w * 0.32f).coerceIn(280f, 440f)
        buttonH = (h * 0.12f).coerceIn(70f, 96f)
        buttonX = (w - buttonW) / 2f
        buttonY = h * 0.08f
        buttonRect.set(buttonX, buttonY, buttonW, buttonH)
    }

    private fun ensureLogoLoaded() {
        if (logoTex != null) return
        val handle = Gdx.files.internal("logo.png")
        if (!handle.exists()) {
            logoLoadError = "Missing assets/logo.png"
            return
        }
        try {
            logoTex = Texture(handle).apply {
                setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
            }
            logoLoadError = null
        } catch (e: Exception) {
            logoLoadError = e.message ?: "Texture decode failed"
            logoTex = null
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

        Gdx.gl.glClearColor(0.05f, 0.07f, 0.06f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        game.camera.update()
        val proj = game.camera.combined

        // 1. True full-bleed launch image
        game.batch.projectionMatrix = proj
        game.batch.begin()
        val tex = logoTex
        if (tex != null) {
            game.batch.draw(tex, 0f, 0f, w, h)
        } else if (logoLoadError != null) {
            drawScaledCentered(
                "LOGO ERR: ${logoLoadError!!.take(36)}",
                w / 2f,
                h * 0.62f,
                1.1f,
                Color.YELLOW
            )
        }
        game.batch.end()

        // 2. Bottom dark scrim + START GAME button
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        game.shapes.color = Color(0f, 0f, 0f, 0.45f)
        game.shapes.rect(0f, 0f, w, buttonY + buttonH + 46f)

        val yOff = if (pressed) -2f else 0f
        val btnCol = when {
            !assetsReady -> Color(0.20f, 0.24f, 0.22f, 0.90f)
            pressed -> Color(0.09f, 0.55f, 0.25f, 0.96f)
            else -> Color(0.14f, 0.74f, 0.34f, 0.96f)
        }
        Ui.shadow(game.shapes, buttonX, buttonY + yOff, buttonW, buttonH, 14f, 0.40f)
        Ui.roundedRectBordered(
            game.shapes, buttonX, buttonY + yOff, buttonW, buttonH,
            14f, btnCol, Color(1f, 1f, 1f, 0.35f), 2f
        )
        game.shapes.end()

        // 3. Status + START GAME label
        game.batch.projectionMatrix = proj
        game.batch.begin()

        val status = if (assetsReady) "READY" else "LOADING..."
        drawScaledCentered(status, w / 2f, buttonY + buttonH + 30f, 0.95f, Color(0.92f, 1f, 0.94f, 0.95f))
        drawScaledCentered(
            if (assetsReady) "START GAME" else "LOADING...",
            w / 2f,
            buttonY + yOff + buttonH / 2f,
            1.55f,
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
    override fun hide() {
        dispose()
    }

    override fun dispose() {
        logoTex?.dispose()
        logoTex = null
    }
}
