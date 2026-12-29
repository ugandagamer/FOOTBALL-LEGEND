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

        // Smooth scaled text instead of pixelated nearest-neighbour font
        font = BitmapFont().apply {
            region.texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
            setUseIntegerPositions(false)
            color.set(Color.WHITE)
        }

        settings = GameSettings.load()
        setScreen(SplashScreen(this))
    }

    override fun dispose() {
    masterLeague?.saveToFile()
    batch.dispose()
    shapes.dispose()
    font.dispose()
}

override fun pause() {
    masterLeague?.saveToFile()
}

class SplashScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val buttonRect = Rectangle()

    private var centerX = 640f
    private var centerY = 360f
    private var cardX = 0f
    private var cardY = 0f
    private var cardW = 860f
    private var cardH = 560f
    private var buttonX = 0f
    private var buttonY = 0f
    private var buttonW = 480f
    private var buttonH = 110f
    private var pillX = 0f
    private var pillY = 0f
    private var pillW = 240f
    private val pillH = 44f

    private var pressed = false

    private fun recompute() {
        centerX = viewport.worldWidth / 2f
        centerY = viewport.worldHeight / 2f

        cardW = 860f.coerceAtMost((viewport.worldWidth - 120f).coerceAtLeast(600f))
        cardH = 560f.coerceAtMost((viewport.worldHeight - 120f).coerceAtLeast(420f))
        cardX = centerX - cardW / 2f
        cardY = centerY - cardH / 2f

        buttonW = (cardW * 0.55f).coerceIn(360f, 520f).coerceAtMost(cardW - 100f)
        buttonH = (cardH * 0.20f).coerceIn(86f, 120f)
        buttonX = centerX - buttonW / 2f
        buttonY = cardY + cardH * 0.12f
        buttonRect.set(buttonX, buttonY, buttonW, buttonH)

        pillW = (cardW * 0.32f).coerceIn(200f, 280f)
        pillX = centerX - pillW / 2f
        pillY = cardY + cardH * 0.44f - pillH / 2f
    }

    override fun show() {
        viewport.update(Gdx.graphics.width, Gdx.graphics.height, true)
        recompute()
        pressed = false

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (buttonRect.contains(tmp.x, tmp.y)) {
                    pressed = true
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pressed) {
                    pressed = false
                    tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                    viewport.unproject(tmp)
                    if (buttonRect.contains(tmp.x, tmp.y)) {
                        game.setScreen(MenuScreen(game))
                    }
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(
            Palette.BG_DARK.r,
            Palette.BG_DARK.g,
            Palette.BG_DARK.b,
            1f
        )
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        game.camera.update()
        val proj = game.camera.combined

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        // ---------- Shapes pass ----------
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Dark stadium background
        game.shapes.color = Palette.BG_DARK
        game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)

        // Subtle pitch stripes
        val stripes = 12
        val stripeW = viewport.worldWidth / stripes
        val stripeColor = Color(0.07f, 0.13f, 0.12f, 1f)
        for (i in 0 until stripes step 2) {
            game.shapes.color = stripeColor
            game.shapes.rect(stripeW * i, 0f, stripeW, viewport.worldHeight)
        }

        // Hero card
        Ui.shadow(game.shapes, cardX, cardY, cardW, cardH, 28f, 0.45f)
        Ui.roundedRectBordered(
            game.shapes, cardX, cardY, cardW, cardH,
            28f, Palette.SURFACE, Palette.BORDER, 2f
        )

        // "CAREER MODE" pill
        Ui.roundedRectFilled(
            game.shapes, pillX, pillY, pillW, pillH,
            pillH / 2f, Palette.PITCH_GREEN
        )

        // START button
        val yOff = if (pressed) -3f else 0f
        val btnBg = if (pressed) {
            Palette.ACCENT_GOLD.cpy().lerp(Color.BLACK, 0.22f)
        } else {
            Palette.ACCENT_GOLD
        }
        Ui.shadow(
            game.shapes, buttonX, buttonY + yOff, buttonW, buttonH,
            16f, if (pressed) 0.18f else 0.35f
        )
        Ui.roundedRectBordered(
            game.shapes, buttonX, buttonY + yOff, buttonW, buttonH,
            16f, btnBg, Color(1f, 1f, 1f, 0.28f), 2f
        )

        game.shapes.end()

        // ---------- Text pass ----------
        game.batch.projectionMatrix = proj
        game.batch.begin()

        val titleScale = (cardH / 560f * 4.4f).coerceIn(3.0f, 4.6f)
        val subtitleScale = 1.35f
        val pillScale = 1.1f
        val buttonScale = (buttonH / 110f * 2.0f).coerceIn(1.6f, 2.2f)

        val titleCy = cardY + cardH * 0.73f
        val subtitleCy = cardY + cardH * 0.57f

        drawScaledCentered("UDL", centerX, titleCy, titleScale, Palette.ACCENT_GOLD)
        drawScaledCentered(
            "UGANDA DREAM LEAGUE",
            centerX, subtitleCy, subtitleScale, Palette.TEXT_MUTED
        )
        drawScaledCentered(
            "CAREER MODE",
            centerX, pillY + pillH / 2f, pillScale, Color.WHITE
        )
        drawScaledCentered(
            "START",
            centerX, buttonY + yOff + buttonH / 2f,
            buttonScale, Palette.BG_DARK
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
    override fun dispose() {}
}
