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
                    game.setScreen(MatchScreen(game))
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

        // Full-screen pitch
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)
        // Grass stripes
        game.shapes.setColor(0.08f, 0.45f, 0.08f, 1f)
        val stripes = 12
        val sw = viewport.worldWidth / stripes
        for (i in 0 until stripes step 2) {
            game.shapes.rect(sw * i, 0f, sw, viewport.worldHeight)
        }
        // START button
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

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        recompute()
    }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    // Field bounds — recomputed from viewport each frame
    private var fieldLeft = 40f
    private var fieldRight = 1240f
    private var fieldBottom = 40f
    private var fieldTop = 680f
    private var centerX = 640f
    private var centerY = 360f
    private var goalTop = 460f
    private var goalBottom = 260f

    // Entities
    private var playerX = 300f
    private var playerY = 360f
    private val playerR = 28f
    private var playerFaceX = 1f
    private var playerFaceY = 0f

    private var opponentX = 980f
    private var opponentY = 360f
    private val opponentR = 28f
    private var opponentFaceX = -1f
    private var opponentFaceY = 0f

    private var ballX = 640f
    private var ballY = 360f
    private var ballVX = 0f
    private var ballVY = 0f
    private val ballR = 16f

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
    private var fieldInitialized = false

    // Tuning
    private val playerSpeed = 450f
    private val opponentSpeed = 320f
    private val playerKickPower = 780f
    private val opponentKickPower = 550f
    private val friction = 0.985f
    private val kickThreshold = 150f

    // Team colours
    private val playerJersey = Color(0.15f, 0.35f, 0.9f, 1f)
    private val opponentJersey = Color(0.9f, 0.15f, 0.15f, 1f)
    private val playerSkin = Color(0.78f, 0.58f, 0.42f, 1f)
    private val opponentSkin = Color(0.55f, 0.4f, 0.28f, 1f)
    private val hair = Color(0.1f, 0.06f, 0.04f, 1f)

    private fun recomputeField() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 40f
        fieldLeft = margin
        fieldRight = w - margin
        fieldBottom = margin
        fieldTop = h - margin
        centerX = w / 2f
        centerY = h / 2f
        val goalHalf = 100f
        goalTop = centerY + goalHalf
        goalBottom = centerY - goalHalf
    }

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

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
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
        playerX = fieldLeft + (fieldRight - fieldLeft) * 0.2f
        playerY = centerY
        playerFaceX = 1f; playerFaceY = 0f
        opponentX = fieldLeft + (fieldRight - fieldLeft) * 0.8f
        opponentY = centerY
        opponentFaceX = -1f; opponentFaceY = 0f
        ballX = centerX; ballY = centerY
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

        // Player movement
        if (touchActive) {
            val dx = touchX - playerX
            val dy = touchY - playerY
            val d = sqrt(dx * dx + dy * dy)
            if (d > 5f) {
                val step = min(playerSpeed * delta, d)
                playerX += dx / d * step
                playerY += dy / d * step
                playerFaceX = dx / d
                playerFaceY = dy / d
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
                opponentFaceX = dx / d
                opponentFaceY = dy / d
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
            ballVX = 0f; ballVY = 0f
        }

        // Top/bottom bounce
        if (ballY - ballR < fieldBottom) {
            ballY = fieldBottom + ballR
            ballVY = -ballVY * 0.8f
        }
        if (ballY + ballR > fieldTop) {
            ballY = fieldTop - ballR
            ballVY = -ballVY * 0.8f
        }

        val inGoalMouth = ballY in goalBottom..goalTop

        // Left/right bounce except in goal mouth
        if (ballX - ballR < fieldLeft && !inGoalMouth) {
            ballX = fieldLeft + ballR
            ballVX = -ballVX * 0.8f
        }
        if (ballX + ballR > fieldRight && !inGoalMouth) {
            ballX = fieldRight - ballR
            ballVX = -ballVX * 0.8f
        }

        // Goals
        if (ballX + ballR >= fieldRight && inGoalMouth) {
            playerScore++
            ballX = fieldRight + ballR
            ballVX = 0f; ballVY = 0f
            resetTimer = 1f
            return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++
            ballX = fieldLeft - ballR
            ballVX = 0f; ballVY = 0f
            resetTimer = 1f
            return
        }

        // Auto-kick on contact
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
                val dx = fieldLeft - opponentX
                val dy = centerY - opponentY
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * opponentKickPower
                ballVY = dy / d * opponentKickPower
            }
        }
    }

    // Draw a top-down person: shadow, shoulders, head, hair, facing arrow
    private fun drawPerson(
        cx: Float, cy: Float, r: Float,
        jersey: Color, skin: Color,
        fx: Float, fy: Float
    ) {
        val n = max(1f, sqrt(fx * fx + fy * fy))
        val ux = fx / n
        val uy = fy / n
        val px = -uy
        val py = ux

        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Shadow
        game.shapes.setColor(0f, 0f, 0f, 0.35f)
        game.shapes.circle(cx + 2f, cy - r * 0.25f, r * 1.05f, 24)

        // Shoulders (torso, jersey)
        game.shapes.setColor(jersey)
        game.shapes.circle(cx, cy, r, 24)

        // Back-of-jersey darker patch (adds depth, appears opposite facing)
        game.shapes.setColor(jersey.r * 0.7f, jersey.g * 0.7f, jersey.b * 0.7f, 1f)
        game.shapes.circle(cx - ux * r * 0.4f, cy - uy * r * 0.4f, r * 0.42f, 16)

        // Arms (small bumps perpendicular to facing)
        game.shapes.setColor(jersey.r * 0.85f, jersey.g * 0.85f, jersey.b * 0.85f, 1f)
        game.shapes.circle(cx + px * r * 0.85f, cy + py * r * 0.85f, r * 0.32f, 12)
        game.shapes.circle(cx - px * r * 0.85f, cy - py * r * 0.85f, r * 0.32f, 12)

        // Head (skin, slightly forward)
        game.shapes.setColor(skin)
        game.shapes.circle(cx + ux * r * 0.18f, cy + uy * r * 0.18f, r * 0.58f, 20)

        // Hair on the back of the head
        game.shapes.setColor(hair)
        game.shapes.circle(cx + ux * r * 0.18f - ux * r * 0.22f, cy + uy * r * 0.18f - uy * r * 0.22f, r * 0.42f, 18)

        // Facing indicator (white triangle at the front)
        game.shapes.setColor(1f, 1f, 1f, 0.95f)
        val baseX = cx + ux * r * 0.8f
        val baseY = cy + uy * r * 0.8f
        val tipX = cx + ux * r * 1.25f
        val tipY = cy + uy * r * 1.25f
        game.shapes.triangle(
            baseX + px * r * 0.25f, baseY + py * r * 0.25f,
            baseX - px * r * 0.25f, baseY - py * r * 0.25f,
            tipX, tipY
        )

        game.shapes.end()
    }

    private fun drawBall(cx: Float, cy: Float, r: Float) {
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        // Shadow
        game.shapes.setColor(0f, 0f, 0f, 0.35f)
        game.shapes.circle(cx + 1.5f, cy - r * 0.25f, r * 1.05f, 20)
        // Ball base
        game.shapes.setColor(Color.WHITE)
        game.shapes.circle(cx, cy, r, 24)
        // Classic soccer dots
        game.shapes.setColor(0.1f, 0.1f, 0.1f, 1f)
        game.shapes.circle(cx, cy, r * 0.28f, 12)
        val dotR = r * 0.2f
        for (i in 0 until 5) {
            val angle = (i * 72 + 36) * Math.PI / 180.0
            val dx = (Math.cos(angle) * r * 0.62).toFloat()
            val dy = (Math.sin(angle) * r * 0.62).toFloat()
            game.shapes.circle(cx + dx, cy + dy, dotR, 8)
        }
        game.shapes.end()
    }

    override fun render(delta: Float) {
        recomputeField()
        if (!fieldInitialized) {
            resetPositions()
            fieldInitialized = true
        }
        update(delta)

        Gdx.gl.glClearColor(0.05f, 0.35f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined

        // Full-screen pitch background
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)

        // Grass stripes (full screen)
        game.shapes.setColor(0.08f, 0.45f, 0.08f, 1f)
        val stripes = 14
        val sw = viewport.worldWidth / stripes
        for (i in 0 until stripes step 2) {
            game.shapes.rect(sw * i, 0f, sw, viewport.worldHeight)
        }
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
        game.shapes.line(centerX, fieldBottom, centerX, fieldTop)
        game.shapes.circle(centerX, centerY, 62f)
        game.shapes.circle(centerX, centerY, 6f)
        // Penalty boxes
        val penW = 150f
        val penH = 400f
        val penY = centerY - penH / 2f
        game.shapes.rect(fieldLeft, penY, penW, penH)
        game.shapes.rect(fieldRight - penW, penY, penW, penH)
        // Goal areas
        val goalAreaH = 220f
        val goalAreaW = 70f
        val gaY = centerY - goalAreaH / 2f
        game.shapes.rect(fieldLeft, gaY, goalAreaW, goalAreaH)
        game.shapes.rect(fieldRight - goalAreaW, gaY, goalAreaW, goalAreaH)
        game.shapes.end()

        // Goal nets
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(1f, 1f, 1f, 0.3f)
        game.shapes.rect(fieldLeft - 30f, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.rect(fieldRight, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.end()

        // Goal posts
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(Color.WHITE)
        val postS = 10f
        game.shapes.rect(fieldLeft - postS, goalBottom - postS / 2f, postS, postS)
        game.shapes.rect(fieldLeft - postS, goalTop - postS / 2f, postS, postS)
        game.shapes.rect(fieldRight, goalBottom - postS / 2f, postS, postS)
        game.shapes.rect(fieldRight, goalTop - postS / 2f, postS, postS)
        game.shapes.end()

        // Ball and players (draw ball first so player can stand over it)
        drawBall(ballX, ballY, ballR)
        drawPerson(playerX, playerY, playerR, playerJersey, playerSkin, playerFaceX, playerFaceY)
        drawPerson(opponentX, opponentY, opponentR, opponentJersey, opponentSkin, opponentFaceX, opponentFaceY)

        // HUD
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.4f)

        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)

        layout.setText(game.font, "YOU $playerScore")
        game.font.draw(game.batch, layout, 30f, viewport.worldHeight - 20f)

        layout.setText(game.font, "$opponentScore OPP")
        game.font.draw(game.batch, layout, viewport.worldWidth - 30f - layout.width, viewport.worldHeight - 20f)

        layout.setText(game.font, timeText)
        game.font.draw(game.batch, layout, centerX - layout.width / 2f, viewport.worldHeight - 20f)

        if (resetTimer > 0f) {
            game.font.color = Color.YELLOW
            game.font.data.setScale(3.2f)
            layout.setText(game.font, "GOAL!")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY)
        }
        game.batch.end()

        // Full time overlay
        if (gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.75f)
            game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)
            game.shapes.end()

            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(3.2f)
            val result = when {
                playerScore > opponentScore -> "YOU WIN!"
                playerScore < opponentScore -> "YOU LOSE"
                else -> "DRAW"
            }
            layout.setText(game.font, result)
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY + 110f)

            game.font.data.setScale(2.2f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY + 30f)

            game.font.data.setScale(1.6f)
            layout.setText(game.font, "TAP TO RETURN")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY - 90f)
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        recomputeField()
        if (!fieldInitialized) {
            resetPositions()
            fieldInitialized = true
        } else if (resetTimer <= 0f) {
            // Clamp entities if field resized mid-play
            playerX = playerX.coerceIn(fieldLeft + playerR, fieldRight - playerR)
            playerY = playerY.coerceIn(fieldBottom + playerR, fieldTop - playerR)
            opponentX = opponentX.coerceIn(fieldLeft + opponentR, fieldRight - opponentR)
            opponentY = opponentY.coerceIn(fieldBottom + opponentR, fieldTop - opponentR)
            ballX = ballX.coerceIn(fieldLeft + ballR, fieldRight - ballR)
            ballY = ballY.coerceIn(fieldBottom + ballR, fieldTop - ballR)
        }
    }

    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
