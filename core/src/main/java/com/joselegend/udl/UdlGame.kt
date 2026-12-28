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
    private val tmp = Vector3()

    // Field geometry
    private val fieldLeft = 40f
    private val fieldRight = 680f
    private val fieldBottom = 40f
    private val fieldTop = 1240f
    private val goalWidth = 200f
    private val goalLeft = 360f - goalWidth / 2f
    private val goalRight = 360f + goalWidth / 2f

    // Entities
    private var playerX = 360f
    private var playerY = 300f
    private val playerR = 25f
    private var opponentX = 360f
    private var opponentY = 980f
    private val opponentR = 25f
    private var ballX = 360f
    private var ballY = 640f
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
        playerX = 360f; playerY = 300f
        opponentX = 360f; opponentY = 980f
        ballX = 360f; ballY = 640f
        ballVX = 0f; ballVY = 0f
        touchActive = false
    }

    private fun update(delta: Float) {
        if (gameOver) return

        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) {
                resetPositions()
            }
            return
        }

        // Timer countdown
        timeLeft -= delta
        if (timeLeft <= 0f) {
            timeLeft = 0f
            gameOver = true
            return
        }

        // Player movement toward touch point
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

        // Opponent AI: chase the ball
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

        // Side wall bounces
        if (ballX - ballR < fieldLeft) {
            ballX = fieldLeft + ballR
            ballVX = -ballVX * 0.8f
        }
        if (ballX + ballR > fieldRight) {
            ballX = fieldRight - ballR
            ballVX = -ballVX * 0.8f
        }

        val inGoalX = ballX in goalLeft..goalRight

        // Top/bottom bounces except in goal mouth
        if (ballY + ballR > fieldTop && !inGoalX) {
            ballY = fieldTop - ballR
            ballVY = -ballVY * 0.8f
        }
        if (ballY - ballR < fieldBottom && !inGoalX) {
            ballY = fieldBottom + ballR
            ballVY = -ballVY * 0.8f
        }

        // Goal detection (whole ball past line)
        if (ballY - ballR >= fieldTop && inGoalX) {
            playerScore++
            ballY = fieldTop + ballR
            ballVX = 0f; ballVY = 0f
            resetTimer = 1f
            return
        }
        if (ballY + ballR <= fieldBottom && inGoalX) {
            opponentScore++
            ballY = fieldBottom - ballR
            ballVX = 0f; ballVY = 0f
            resetTimer = 1f
            return
        }

        // Auto-kick: only when ball is slow enough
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
                val dx = 360f - opponentX
                val dy = fieldBottom - opponentY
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

        // Pitch background
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, 720f, 1280f)
        game.shapes.end()

        // Field lines
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(Color.WHITE)
        game.shapes.line(fieldLeft, fieldBottom, fieldLeft, fieldTop)
        game.shapes.line(fieldRight, fieldBottom, fieldRight, fieldTop)
        game.shapes.line(fieldLeft, fieldBottom, goalLeft, fieldBottom)
        game.shapes.line(goalRight, fieldBottom, fieldRight, fieldBottom)
        game.shapes.line(fieldLeft, fieldTop, goalLeft, fieldTop)
        game.shapes.line(goalRight, fieldTop, fieldRight, fieldTop)
        game.shapes.line(fieldLeft, 640f, fieldRight, 640f)
        game.shapes.circle(360f, 640f, 60f)
        game.shapes.rect(180f, fieldBottom, 360f, 150f)
        game.shapes.rect(180f, fieldTop - 150f, 360f, 150f)
        game.shapes.end()

        // Goal nets (semi-transparent)
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(1f, 1f, 1f, 0.35f)
        game.shapes.rect(goalLeft, fieldBottom - 30f, goalWidth, 30f)
        game.shapes.rect(goalLeft, fieldTop, goalWidth, 30f)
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

        // Ball outline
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
        val timeText = String.format("%02d:%02d", mins, secs)

        layout.setText(game.font, "YOU $playerScore")
        game.font.draw(game.batch, layout, 20f, 1270f)

        layout.setText(game.font, "$opponentScore OPP")
        game.font.draw(game.batch, layout, 700f - layout.width, 1270f)

        layout.setText(game.font, timeText)
        game.font.draw(game.batch, layout, 360f - layout.width / 2f, 1270f)

        if (resetTimer > 0f) {
            game.font.color = Color.YELLOW
            game.font.data.setScale(3f)
            layout.setText(game.font, "GOAL!")
            game.font.draw(game.batch, layout, 360f - layout.width / 2f, 700f)
        }
        game.batch.end()

        // Full time overlay
        if (gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.75f)
            game.shapes.rect(0f, 0f, 720f, 1280f)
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
            game.font.draw(game.batch, layout, 360f - layout.width / 2f, 780f)

            game.font.data.setScale(2f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, 360f - layout.width / 2f, 650f)

            game.font.data.setScale(1.5f)
            layout.setText(game.font, "TAP TO RETURN")
            game.font.draw(game.batch, layout, 360f - layout.width / 2f, 500f)
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
