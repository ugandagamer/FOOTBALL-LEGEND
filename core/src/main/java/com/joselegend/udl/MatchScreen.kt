package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class Entity(
    val team: Int,
    var x: Float, var y: Float,
    var faceX: Float, var faceY: Float,
    val role: String,
    val baseX: Float, val baseY: Float,
    val number: Int, val name: String
) {
    val isGK: Boolean = role == "GK"
    val radius: Float = if (isGK) 26f else 22f
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    private var fieldLeft = 40f
    private var fieldRight = 1240f
    private var fieldBottom = 40f
    private var fieldTop = 680f
    private var centerX = 640f
    private var centerY = 360f
    private var goalTop = 460f
    private var goalBottom = 260f
    private var fieldW = 1200f
    private var fieldH = 640f

    private val entities = mutableListOf<Entity>()
    private var ballX = 640f
    private var ballY = 360f
    private var ballVX = 0f
    private var ballVY = 0f
    private val ballR = 14f

    private var touchX = -1f
    private var touchY = -1f
    private var touchActive = false
    private var lockedControlled: Entity? = null

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false

    private val playerSpeed = 420f
    private val aiSpeed = 340f
    private val kickPower = 720f
    private val friction = 0.985f
    private val kickThreshold = 150f

    private val hair = Color(0.1f, 0.06f, 0.04f, 1f)

    private val homeTeam: Team get() = game.playerTeam ?: Db.allTeams().first()
    private val awayTeam: Team get() = game.opponentTeam ?: Db.allTeams().last()
    private val homeColor: Color get() = homeTeam.primary
    private val awayColor: Color get() = awayTeam.primary
    private val homeSkin = Color(0.78f, 0.58f, 0.42f, 1f)
    private val awaySkin = Color(0.55f, 0.4f, 0.28f, 1f)

    private fun recomputeField() {
        val w = viewport.worldWidth; val h = viewport.worldHeight
        val margin = 40f
        fieldLeft = margin; fieldRight = w - margin
        fieldBottom = margin; fieldTop = h - margin
        fieldW = fieldRight - fieldLeft; fieldH = fieldTop - fieldBottom
        centerX = w / 2f; centerY = h / 2f
        goalTop = centerY + 100f; goalBottom = centerY - 100f
    }

    private fun setupEntities() {
        entities.clear()
        val homeFormation = game.playerFormation ?: Db.formations.first()
        val awayFormation = Db.formations.first()
        val homePlayers = homeTeam.players.take(11)
        val awayPlayers = awayTeam.players.take(11)

        homeFormation.positions.forEachIndexed { i, pos ->
            val p = homePlayers.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(Entity(0, 0f, 0f, 1f, 0f, pos.role, pos.x, pos.y, p.number, p.name))
        }
        awayFormation.positions.forEachIndexed { i, pos ->
            val p = awayPlayers.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(Entity(1, 0f, 0f, -1f, 0f, pos.role, pos.x, pos.y, p.number, p.name))
        }
    }

    private fun resetPositions() {
        entities.forEach { e ->
            if (e.team == 0) {
                e.x = fieldLeft + e.baseX * fieldW
                e.y = fieldBottom + e.baseY * fieldH
                e.faceX = 1f; e.faceY = 0f
            } else {
                e.x = fieldRight - e.baseX * fieldW
                e.y = fieldBottom + (1f - e.baseY) * fieldH
                e.faceX = -1f; e.faceY = 0f
            }
        }
        ballX = centerX; ballY = centerY
        ballVX = 0f; ballVY = 0f
        touchActive = false
        lockedControlled = null
    }

    override fun show() {
        timeLeft = game.settings.matchSeconds.toFloat()
        playerScore = 0; opponentScore = 0
        gameOver = false; resetTimer = 0f
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (gameOver) { endMatch(); return true }
                touchX = tmp.x; touchY = tmp.y
                touchActive = true
                lockedControlled = nearestToBall(0)
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                touchX = tmp.x; touchY = tmp.y
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                touchActive = false
                lockedControlled = null
                return true
            }
        }
    }

    private fun endMatch() {
        val t = game.currentTournament
        if (t != null) {
            val pm = t.bracket[t.currentRound][t.playerMatchIndex]
            pm.homeScore = playerScore
            pm.awayScore = opponentScore
            pm.played = true
            t.needsAdvance = true
            game.setScreen(TournamentsScreen(game))
        } else {
            game.setScreen(MenuScreen(game))
        }
    }

    private fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2; val dy = y1 - y2; return dx * dx + dy * dy
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        return sqrt(dist2(x1, y1, x2, y2))
    }

    private fun nearestToBall(team: Int): Entity? {
        var best: Entity? = null
        var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != team) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < bestD) { bestD = d; best = e }
        }
        return best
    }

    private fun moveToward(e: Entity, tx: Float, ty: Float, speed: Float, delta: Float) {
        val dx = tx - e.x; val dy = ty - e.y
        val d = sqrt(dx * dx + dy * dy)
        if (d > 5f) {
            val step = min(speed * delta, d)
            e.x += dx / d * step
            e.y += dy / d * step
            e.faceX = dx / d; e.faceY = dy / d
        }
    }

    private fun clampEntity(e: Entity) {
        e.x = e.x.coerceIn(fieldLeft + e.radius, fieldRight - e.radius)
        e.y = e.y.coerceIn(fieldBottom + e.radius, fieldTop - e.radius)
    }

    private fun updateFormationAI(e: Entity, delta: Float) {
        val speed = aiSpeed * game.settings.difficulty.aiSpeedMul
        if (e.isGK) {
            val gkX = if (e.team == 0) fieldLeft + 50f else fieldRight - 50f
            val gkY = centerY + (ballY - centerY) * 0.4f
            moveToward(e, gkX, gkY, speed * 1.1f, delta)
            return
        }
        var targetX: Float
        var targetY: Float
        if (e.team == 0) {
            targetX = fieldLeft + e.baseX * fieldW
            targetY = fieldBottom + e.baseY * fieldH
        } else {
            targetX = fieldRight - e.baseX * fieldW
            targetY = fieldBottom + (1f - e.baseY) * fieldH
        }
        val attract = 0.3f
        targetX += (ballX - centerX) * attract
        targetY += (ballY - centerY) * attract
        moveToward(e, targetX, targetY, speed, delta)
    }

    private fun update(delta: Float) {
        if (gameOver) return
        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) resetPositions()
            return
        }
        timeLeft -= delta
        if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }

        val homeNearest = nearestToBall(0)
        val awayNearest = nearestToBall(1)
        val controlled = if (touchActive && lockedControlled != null) lockedControlled else homeNearest
        val aiSpeedMul = game.settings.difficulty.aiSpeedMul

        for (e in entities) {
            when {
                e === controlled && touchActive -> moveToward(e, touchX, touchY, playerSpeed, delta)
                e === controlled -> moveToward(e, ballX, ballY, playerSpeed * 0.75f, delta)
                e === homeNearest -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul, delta)
                e === awayNearest -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul * 1.05f, delta)
                else -> updateFormationAI(e, delta)
            }
            clampEntity(e)
        }

        // Ball physics
        ballX += ballVX * delta
        ballY += ballVY * delta
        ballVX *= friction
        ballVY *= friction
        if (ballVX * ballVX + ballVY * ballVY < 100f) { ballVX = 0f; ballVY = 0f }

        // Wall bounces
        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.8f }
        if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.8f }

        val inGoalMouth = ballY in goalBottom..goalTop
        if (ballX - ballR < fieldLeft && !inGoalMouth) { ballX = fieldLeft + ballR; ballVX = -ballVX * 0.8f }
        if (ballX + ballR > fieldRight && !inGoalMouth) { ballX = fieldRight - ballR; ballVX = -ballVX * 0.8f }

        if (ballX + ballR >= fieldRight && inGoalMouth) {
            playerScore++; ballX = fieldRight + ballR; ballVX = 0f; ballVY = 0f; resetTimer = 1f; return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++; ballX = fieldLeft - ballR; ballVX = 0f; ballVY = 0f; resetTimer = 1f; return
        }

        // Ball vs entity collision (push ball out)
        for (e in entities) {
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f) {
                val overlap = e.radius + ballR - d
                val nx = (ballX - e.x) / d
                val ny = (ballY - e.y) / d
                ballX += nx * overlap
                ballY += ny * overlap
            }
        }

        // Kick logic
        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed < kickThreshold) {
            if (homeNearest != null && dist(homeNearest.x, homeNearest.y, ballX, ballY) < homeNearest.radius + ballR) {
                val dx: Float
                val dy: Float
                if (homeNearest === controlled && touchActive) {
                    dx = touchX - homeNearest.x
                    dy = touchY - homeNearest.y
                } else {
                    dx = fieldRight - homeNearest.x
                    dy = centerY - homeNearest.y
                }
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * kickPower
                ballVY = dy / d * kickPower
            }
            if (awayNearest != null && dist(awayNearest.x, awayNearest.y, ballX, ballY) < awayNearest.radius + ballR) {
                val dx = fieldLeft - awayNearest.x
                val dy = centerY - awayNearest.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                val power = kickPower * game.settings.difficulty.aiKickMul * 0.85f
                ballVX = dx / d * power
                ballVY = dy / d * power
            }
        }
    }

    private fun drawPerson(e: Entity, jersey: Color, skin: Color) {
        val cx = e.x; val cy = e.y; val r = e.radius
        val n = max(1f, sqrt(e.faceX * e.faceX + e.faceY * e.faceY))
        val ux = e.faceX / n; val uy = e.faceY / n
        val px = -uy; val py = ux

        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0f, 0f, 0f, 0.3f)
        game.shapes.circle(cx + 2f, cy - r * 0.25f, r * 1.05f, 14)
        game.shapes.setColor(jersey)
        game.shapes.circle(cx, cy, r, 16)
        game.shapes.setColor(jersey.r * 0.7f, jersey.g * 0.7f, jersey.b * 0.7f, 1f)
        game.shapes.circle(cx - ux * r * 0.4f, cy - uy * r * 0.4f, r * 0.42f, 10)
        game.shapes.setColor(skin)
        game.shapes.circle(cx + ux * r * 0.18f, cy + uy * r * 0.18f, r * 0.58f, 12)
        game.shapes.setColor(hair)
        game.shapes.circle(cx + ux * r * 0.18f - ux * r * 0.22f, cy + uy * r * 0.18f - uy * r * 0.22f, r * 0.42f, 10)
        // Facing indicator
        game.shapes.setColor(1f, 1f, 1f, 0.9f)
        val baseX = cx + ux * r * 0.8f; val baseY = cy + uy * r * 0.8f
        val tipX = cx + ux * r * 1.2f; val tipY = cy + uy * r * 1.2f
        game.shapes.triangle(baseX + px * r * 0.22f, baseY + py * r * 0.22f,
            baseX - px * r * 0.22f, baseY - py * r * 0.22f, tipX, tipY)
        game.shapes.end()
    }

    private fun drawBall(cx: Float, cy: Float, r: Float) {
        val bc = game.settings.ballColor
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0f, 0f, 0f, 0.3f)
        game.shapes.circle(cx + 1.5f, cy - r * 0.25f, r * 1.05f, 12)
        game.shapes.setColor(bc)
        game.shapes.circle(cx, cy, r, 16)
        game.shapes.setColor(0.1f, 0.1f, 0.1f, 1f)
        game.shapes.circle(cx, cy, r * 0.28f, 8)
        game.shapes.end()
    }

    override fun render(delta: Float) {
        recomputeField()
        if (!initialized) { setupEntities(); resetPositions(); initialized = true }
        update(delta)

        Gdx.gl.glClearColor(0.05f, 0.35f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)
        game.shapes.setColor(0.08f, 0.45f, 0.08f, 1f)
        val stripes = 14
        val sw = viewport.worldWidth / stripes
        for (i in 0 until stripes step 2) game.shapes.rect(sw * i, 0f, sw, viewport.worldHeight)
        game.shapes.end()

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
        val penW = 150f; val penH = 400f
        val penY = centerY - penH / 2f
        game.shapes.rect(fieldLeft, penY, penW, penH)
        game.shapes.rect(fieldRight - penW, penY, penW, penH)
        val goalAreaH = 220f; val goalAreaW = 70f
        val gaY = centerY - goalAreaH / 2f
        game.shapes.rect(fieldLeft, gaY, goalAreaW, goalAreaH)
        game.shapes.rect(fieldRight - goalAreaW, gaY, goalAreaW, goalAreaH)
        game.shapes.end()

        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(1f, 1f, 1f, 0.3f)
        game.shapes.rect(fieldLeft - 30f, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.rect(fieldRight, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.end()

        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(Color.WHITE)
        val postS = 10f
        game.shapes.rect(fieldLeft - postS, goalBottom - postS / 2f, postS, postS)
        game.shapes.rect(fieldLeft - postS, goalTop - postS / 2f, postS, postS)
        game.shapes.rect(fieldRight, goalBottom - postS / 2f, postS, postS)
        game.shapes.rect(fieldRight, goalTop - postS / 2f, postS, postS)
        game.shapes.end()

        // Entities
        for (e in entities) {
            if (e.team == 0) drawPerson(e, homeColor, homeSkin)
            else drawPerson(e, awayColor, awaySkin)
        }

        // Controlled player highlight ring
        val controlled = if (touchActive && lockedControlled != null) lockedControlled else nearestToBall(0)
        if (controlled != null && !gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(1f, 1f, 0f, 0.9f)
            game.shapes.circle(controlled.x, controlled.y, controlled.radius + 8f, 24)
            game.shapes.end()
        }

        // Draw ball on top
        drawBall(ballX, ballY, ballR)

        // HUD
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.3f)
        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)

        layout.setText(game.font, "${homeTeam.short} $playerScore")
        game.font.draw(game.batch, layout, 30f, viewport.worldHeight - 20f)
        layout.setText(game.font, "$opponentScore ${awayTeam.short}")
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

        // Full-time overlay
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
            layout.setText(game.font, "TAP TO CONTINUE")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, centerY - 90f)
            game.batch.end()
        }
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        recomputeField()
    }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
