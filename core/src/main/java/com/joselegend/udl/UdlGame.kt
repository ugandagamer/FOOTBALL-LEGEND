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
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class UdlGame : Game() {
    lateinit var batch: SpriteBatch
    lateinit var shapes: ShapeRenderer
    lateinit var camera: OrthographicCamera
    lateinit var font: BitmapFont

    override fun create() {
        batch = SpriteBatch()
        shapes = ShapeRenderer()
        camera = OrthographicCamera()
        camera.setToOrtho(false, 1280f, 720f)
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
    private val viewport = FitViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val buttonX = 440f
    private val buttonY = 180f
    private val buttonW = 400f
    private val buttonH = 120f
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
        game.shapes.rect(0f, 0f, 1280f, 720f)
        game.shapes.setColor(0.9f, 0.7f, 0.1f, 1f)
        game.shapes.rect(buttonX, buttonY, buttonW, buttonH)
        game.shapes.end()

        game.batch.projectionMatrix = game.camera.combined
        game.batch.begin()

        game.font.color = Color.WHITE
        game.font.data.setScale(3.5f)
        layout.setText(game.font, "UDL")
        game.font.draw(game.batch, layout, 640f - layout.width / 2f, 500f)

        game.font.data.setScale(1.5f)
        layout.setText(game.font, "Uganda Dream League")
        game.font.draw(game.batch, layout, 640f - layout.width / 2f, 420f)

        game.font.color = Color.BLACK
        game.font.data.setScale(2f)
        layout.setText(game.font, "START")
        game.font.draw(game.batch, layout, 640f - layout.width / 2f, buttonY + buttonH / 2f + layout.height / 2f)

        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val viewport = FitViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    // Field geometry (landscape)
    private val fieldLeft = 60f
    private val fieldRight = 1220f
    private val fieldBottom = 60f
    private val fieldTop = 660f

    // Goals on left and right, centered vertically around y = 360
    private val goalTop = 460f
    private val goalBottom = 260f

    // Entities — player on left (attacks right goal), opponent on right (attacks left goal)
    private var playerX = 300f
    private var playerY = 360f
    private val playerR = 25f
    private var opponentX = 980f
    private var opponentY = 360f
    private val opponentR = 25f
    private var ballX = 640f
    private var ballY = 360f
    private var ballVX = 0f
    private var ballVY = 0f
    private val ballR = 15f

    // Touch
    private var touchX = -1f
    private var touchY = -1f
    private var touchActive = false

    // Score & time
    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var resetTimer = 0f
    private var gameOver = false

    // Tuning
    private val playerSpeed = 450f
    private val opponentSpeed = 320f
    private val playerKickPower = 750f
    private val opponentKickPower = 550f
    private val friction = 0.985f
    private val kickThreshold = 150f

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (gameOver) {
                    game.setScreen(SplashScreen(game))
                    return true
                }
                touchX = tmp.x
                touchY = tmp.y
                touchActive = true
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                touchX = tmp.x
                touchY = tmp.y
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int): Boolean {
                touchActive = false
                return true
            }
        }
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return sqrt(dx * dx + dy * dy)
    }

    private fun resetPositions() {
        playerX = 300f; playerY = 360f
        opponentX = 980f; opponentY = 360f
        ballX = 640f; ballY = 360f
        ballVX = 0f; ballVY = 0f
        touchActive = false
    }

    private fun update(delta: Float) {
        if (gameOver) return

        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) resetPositions()
            return
        }

        timeLeft -= delta
        if (timeLeft <= 0f) {
            timeLeft = 0f
            gameOver = true
            return
        }

        // Player movement toward touch
        if (touchActive) {
            val dx = touchX - playerX
            val dy = touchY - playerY
            val d = sqrt(dx * dx + dy * dy)
            if (d > 5f) {
                val step = min(playerSpeed * delta, d)
                playerX += dx / d * step
                playerY += dy / d * step
            }
        }
        playerX = playerX.coerceIn(fieldLeft + playerR, fieldRight - playerR)
        playerY = playerY.coerceIn(fieldBottom + playerR, fieldTop - playerR)

        // Opponent AI: chase ball
        run {
            val dx = ballX - opponentX
            val dy = ballY - opponentY
            val d = sqrt(dx * dx + dy * dy)
            if (d > 5f) {
                val step = min(opponentSpeed * delta, d)
                opponentX += dx / d * step
                opponentY += dy / d * step
            }
        }
        opponentX = opponentX.coerceIn(fieldLeft + opponentR, fieldRight - opponentR)
        opponentY = opponentY.coerceIn(fieldBottom + opponentR, fieldTop - opponentR)

        // Ball physics
        ballX += ballVX * delta
        ballY += ballVY * delta
        ballVX *= friction
        ballVY *= friction
        if (ballVX * ballVX + ballVY * ballVY < 100f) {
            ballVX = 0f
            ballVY = 0f
        }

        // Top/bottom wall bounces (full length)
        if (ballY - ballR < fieldBottom) {
            ballY = fieldBottom + ballR
            ballVY = -ballVY * 0.8f
        }
        if (ballY + ballR > fieldTop) {
            ballY = fieldTop - ballR
            ballVY = -ballVY * 0.8f
        }

        val inGoalMouth = ballY in goalBottom..goalTop

        // Left/right wall bounces EXCEPT in goal mouth
        if (ballX - ballR < fieldLeft && !inGoalMouth) {
            ballX = fieldLeft + ballR
            ballVX = -ballVX * 0.8f
        }
        if (ballX + ballR > fieldRight && !inGoalMouth) {
            ballX = fieldRight - ballR
            ballVX = -ballVX * 0.8f
        }

        // Player scores in the RIGHT goal
        if (ballX + ballR >= fieldRight && inGoalMouth) {
            playerScore++
            ballX = fieldRight + ballR
            ballVX = 0f; ballVY = 0f
            resetTimer = 1f
            return
        }
        // Opponent scores in the LEFT goal
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++
            ballX = fieldLeft - ballR
            ballVX = 0f; ballVY = 0f
            resetTimer = 1f
            return
        }

        // Auto-kick when ball is slow
        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed < kickThreshold) {
            if (dist(playerX, playerY, ballX, ballY) < playerR + ballR) {
                val dx = ballX - playerX
                val dy = ballY - playerY
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * playerKickPower
                ballVY = dy / d * playerKickPower
            }
            if (dist(opponentX, opponentY, ballX, ballY) < opponentR + ballR) {
                // Opponent shoots toward LEFT goal center
                val dx = fieldLeft - opponentX
                val dy = 360f - opponentY
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * opponentKickPower
                ballVY = dy / d * opponentKickPower
            }
        }
    }

    override fun render(delta: Float) {
        update(delta)

        Gdx.gl.glClearColor(0.05f, 0.35f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined

        // Pitch
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, 1280f, 720f)
        game.shapes.end()

        // Field lines
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(Color.WHITE)
        game.shapes.line(fieldLeft, fieldBottom, fieldRight, fieldBottom)
        game.shapes.line(fieldLeft, fieldTop, fieldRight, fieldTop)
        game.shapes.line(fieldLeft, fieldBottom, fieldLeft, goalBottom)
        game.shapes.line(fieldLeft, goalTop, fieldLeft, fieldTop)
        game.shapes.line(fieldRight, fieldBottom, fieldRight, goalBottom)
        game.shapes.line(fieldRight, goalTop, fieldRight, fieldTop)
        game.shapes.line(640f, fieldBottom, 640f, fieldTop)
        game.shapes.circle(640f, 360f, 60f)
        game.shapes.rect(fieldLeft, 160f, 150f, 400f)
        game.shapes.rect(fieldRight - 150f, 160f, 150f, 400f)
        game.shapes.end()

        // Goal nets
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(1f, 1f, 1f, 0.35f)
        game.shapes.rect(fieldLeft - 30f, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.rect(fieldRight, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.end()

        // Entities
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.2f, 0.4f, 0.9f, 1f)
        game.shapes.circle(playerX, playerY, playerR)
        game.shapes.setColor(0.9f, 0.2f, 0.2f, 1f)
        game.shapes.circle(opponentX, opponentY, opponentR)
        game.shapes.setColor(Color.WHITE)
        game.shapes.circle(ballX, ballY, ballR)
        game.shapes.end()

        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(Color.BLACK)
        game.shapes.circle(ballX, ballY, ballR, 16)
        game.shapes.end()

        // HUD
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.4f)

        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)

        layout.setText(game.font, "YOU $playerScore")
        game.font.draw(game.batch, layout, 40f, 700f)

        layout.setText(game.font, "$opponentScore OPP")
        game.font.draw(game.batch, layout, 1240f - layout.width, 700f)

        layout.setText(game.font, timeText)
        game.font.draw(game.batch, layout, 640f - layout.width / 2f, 700f)

        if (resetTimer > 0f) {
            game.font.color = Color.YELLOW
            game.font.data.setScale(3f)
            layout.setText(game.font, "GOAL!")
            game.font.draw(game.batch, layout, 640f - layout.width / 2f, 380f)
        }
        game.batch.end()

        // Full time overlay
        if (gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.75f)
            game.shapes.rect(0f, 0f, 1280f, 720f)
            game.shapes.end()

            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(3f)
            val result = when {
                playerScore > opponentScore -> "YOU WIN!"
                playerScore < opponentScore -> "YOU LOSE"
                else -> "DRAW"
            }
            layout.setText(game.font, result)
            game.font.draw(game.batch, layout, 640f - layout.width / 2f, 460f)

            game.font.data.setScale(2f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, 640f - layout.width / 2f, 380f)

            game.font.data.setScale(1.5f)
            layout.setText(game.font, "TAP TO RETURN")
            game.font.draw(game.batch, layout, 640f - layout.width / 2f, 260f)
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
