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

    private var movePointer = -1
    private var touchX = -1f
    private var touchY = -1f
    private var touchActive = false

    private var manualIndex = -1
    private var manualTimer = 0f

    private var shootPointer = -1
    private var shootCharging = false
    private var shootCharge = 0f

    private var shootBtnX = 0f
    private var shootBtnY = 0f
    private var shootBtnR = 85f
    private var passBtnX = 0f
    private var passBtnY = 0f
    private var passBtnR = 65f
    private var switchBtnX = 0f
    private var switchBtnY = 0f
    private var switchBtnR = 55f

    // Stats
    private var playerShots = 0
    private var opponentShots = 0
    private var playerPossessionTime = 0f
    private var opponentPossessionTime = 0f
    private var lastTouchTeam = -1
    private var lastToucher: Entity? = null
    private val homeScorers = mutableListOf<ScorerInfo>()
    private val awayScorers = mutableListOf<ScorerInfo>()

    // Announce
    private var announceText = ""
    private var announceTimer = 0f

    // Referee
    private var refereeX = 640f
    private var refereeY = 620f

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false

    private val playerSpeed = 420f
    private val aiSpeed = 340f
    private val kickPower = 720f
    private val passPower = 540f
    private val friction = 0.985f
    private val kickThreshold = 150f
    private val ballControlRange = 85f
    private val dribbleSpeed = 160f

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

        shootBtnR = 85f; passBtnR = 65f; switchBtnR = 55f
        shootBtnX = w - 110f; shootBtnY = 110f
        passBtnX = shootBtnX - shootBtnR - passBtnR - 20f; passBtnY = 110f
        switchBtnX = passBtnX; switchBtnY = passBtnY + passBtnR + switchBtnR + 20f
    }

    private fun setupEntities() {
        entities.clear()
        val homeFormation = game.playerFormation ?: Db.formations.first()
        val awayFormation = Db.formations.first()
        val homeStarters = SquadExtras.starters(homeTeam, game.playerSquad)
        val awayStarters = awayTeam.players.take(11)

        homeFormation.positions.forEachIndexed { i, pos ->
            val p = homeStarters.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(Entity(0, 0f, 0f, 1f, 0f, pos.role, pos.x, pos.y, p.number, p.name))
        }
        awayFormation.positions.forEachIndexed { i, pos ->
            val p = awayStarters.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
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
        touchActive = false; movePointer = -1
        manualIndex = -1; manualTimer = 0f
    }

    override fun show() {
        timeLeft = game.settings.matchSeconds.toFloat()
        playerScore = 0; opponentScore = 0
        gameOver = false; resetTimer = 0f
        shootCharging = false; shootCharge = 0f; shootPointer = -1
        manualIndex = -1; manualTimer = 0f
        touchActive = false; movePointer = -1
        playerShots = 0; opponentShots = 0
        playerPossessionTime = 0f; opponentPossessionTime = 0f
        lastTouchTeam = -1; lastToucher = null
        homeScorers.clear(); awayScorers.clear()
        announceText = ""; announceTimer = 0f
        refereeX = 640f; refereeY = 620f

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                val wx = tmp.x; val wy = tmp.y
                if (gameOver) { endMatch(); return true }
                if (inCircle(wx, wy, shootBtnX, shootBtnY, shootBtnR)) {
                    shootCharging = true; shootCharge = 0f; shootPointer = pointer; return true
                }
                if (inCircle(wx, wy, passBtnX, passBtnY, passBtnR)) { doPass(); return true }
                if (inCircle(wx, wy, switchBtnX, switchBtnY, switchBtnR)) { doSwitch(); return true }
                movePointer = pointer; touchX = wx; touchY = wy; touchActive = true
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (pointer == movePointer) { touchX = tmp.x; touchY = tmp.y }
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer == shootPointer && shootCharging) {
                    doShoot(shootCharge)
                    shootCharging = false; shootPointer = -1; shootCharge = 0f
                }
                if (pointer == movePointer) { touchActive = false; movePointer = -1 }
                return true
            }
        }
    }

    private fun inCircle(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = x - cx; val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    private fun applyFormAfterMatch() {
        val won = playerScore > opponentScore
        val lost = playerScore < opponentScore
        for (e in entities) {
            if (e.team != 0) continue
            if (won) Forms.adjust(homeTeam.short, e.number, 5)
            else if (lost) Forms.adjust(homeTeam.short, e.number, -5)
        }
    }

    private fun endMatch() {
        applyFormAfterMatch()
        val t = game.currentTournament
        if (t != null) {
            if (t.stage == TournamentStage.GROUP) {
                val idx = t.playerMatchIndices?.getOrNull(t.currentGroupRound) ?: -1
                if (idx >= 0) {
                    val pm = t.groupMatches!![idx]
                    pm.homeScore = playerScore; pm.awayScore = opponentScore; pm.played = true
                    pm.homeScorers = homeScorers.toMutableList()
                    pm.awayScorers = awayScorers.toMutableList()
                }
                t.needsAdvance = true
                game.setScreen(TournamentsScreen(game))
            } else {
                val pm = t.bracket[t.currentRound][t.playerMatchIndex]
                pm.homeScore = playerScore; pm.awayScore = opponentScore; pm.played = true
                pm.homeScorers = homeScorers.toMutableList()
                pm.awayScorers = awayScorers.toMutableList()
                t.needsAdvance = true
                game.setScreen(TournamentsScreen(game))
            }
        } else {
            game.setScreen(MenuScreen(game))
        }
    }

    private fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2; val dy = y1 - y2; return dx * dx + dy * dy
    }
    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float = sqrt(dist2(x1, y1, x2, y2))

    private fun nearestToBall(team: Int): Entity? {
        var best: Entity? = null; var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != team) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < bestD) { bestD = d; best = e }
        }
        return best
    }

    private fun nearestAIToBall(team: Int, exclude: Entity?): Entity? {
        var best: Entity? = null; var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != team || e === exclude) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < bestD) { bestD = d; best = e }
        }
        return best
    }

    private fun controlledEntity(): Entity? {
        if (manualTimer > 0f && manualIndex in entities.indices) return entities[manualIndex]
        return nearestToBall(0)
    }

    private fun moveToward(e: Entity, tx: Float, ty: Float, speed: Float, delta: Float) {
        val dx = tx - e.x; val dy = ty - e.y
        val d = sqrt(dx * dx + dy * dy)
        if (d > 5f) {
            val step = min(speed * delta, d)
            e.x += dx / d * step; e.y += dy / d * step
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
        var targetX: Float; var targetY: Float
        if (e.team == 0) { targetX = fieldLeft + e.baseX * fieldW; targetY = fieldBottom + e.baseY * fieldH }
        else { targetX = fieldRight - e.baseX * fieldW; targetY = fieldBottom + (1f - e.baseY) * fieldH }
        val attract = 0.3f
        targetX += (ballX - centerX) * attract
        targetY += (ballY - centerY) * attract
        moveToward(e, targetX, targetY, speed, delta)
    }

    private fun currentMinute(): Int {
        val total = game.settings.matchSeconds
        val elapsed = total - timeLeft
        return ((elapsed / total) * 90f).toInt().coerceIn(0, 90)
    }

    private fun doShoot(charge: Float) {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return

        val goalX = fieldRight
        val goalY = centerY
        val dx = goalX - controlled.x; val dy = goalY - controlled.y
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val effectiveCharge = if (charge < 0.15f) 0.4f else charge
        val power = kickPower * (0.6f + effectiveCharge * 0.8f)
        ballVX = dx / d * power
        ballVY = dy / d * power
        playerShots++
        lastTouchTeam = 0
        lastToucher = controlled
        manualTimer = 0f
    }

    private fun doPass() {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val fx = controlled.faceX; val fy = controlled.faceY
        val fLen = max(sqrt(fx * fx + fy * fy), 0.01f)
        val ux = fx / fLen; val uy = fy / fLen

        var best: Entity? = null; var bestScore = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != 0 || e === controlled) continue
            val dx = e.x - controlled.x; val dy = e.y - controlled.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 40f || d > 600f) continue
            val dot = (dx * ux + dy * uy) / d
            if (dot < 0.2f) continue
            val score = d / (dot + 0.2f)
            if (score < bestScore) { bestScore = score; best = e }
        }
        if (best != null) {
            val dx = best.x - controlled.x; val dy = best.y - controlled.y
            val d = max(sqrt(dx * dx + dy * dy), 1f)
            ballVX = dx / d * passPower; ballVY = dy / d * passPower
        } else {
            ballVX = ux * passPower * 0.85f; ballVY = uy * passPower * 0.85f
        }
        lastTouchTeam = 0; lastToucher = controlled
        manualTimer = 0f
    }

    private fun doSwitch() {
        val current = controlledEntity()
        var secondIdx = -1; var secondD = Float.MAX_VALUE
        for ((i, e) in entities.withIndex()) {
            if (e.team != 0 || e === current) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < secondD) { secondD = d; secondIdx = i }
        }
        if (secondIdx >= 0) { manualIndex = secondIdx; manualTimer = 5f }
    }

    private fun announce(text: String) {
        announceText = text
        announceTimer = 1.5f
    }

    private fun handleThrowIn(restartX: Float, restartY: Float) {
        // Opposite of last toucher gets the ball
        val throwingTeam = if (lastTouchTeam == 0) 1 else 0
        ballX = restartX; ballY = restartY
        ballVX = 0f; ballVY = 0f
        lastTouchTeam = throwingTeam
        announce("THROW-IN")
    }

    private fun handleCorner(side: Int) { // side: 0 = left corner, 1 = right corner
        val cx = if (side == 0) fieldLeft + ballR + 4f else fieldRight - ballR - 4f
        val cy = if (ballY > centerY) goalTop + ballR + 4f else goalBottom - ballR - 4f
        ballX = cx; ballY = cy
        ballVX = 0f; ballVY = 0f
        // Attacking team takes the corner — for left corner, opponent attacks; for right, we attack
        lastTouchTeam = if (side == 0) 1 else 0
        announce("CORNER")
    }

    private fun handleGoalKick(side: Int) { // side of goal that was out: 0 = left, 1 = right
        val gkX = if (side == 0) fieldLeft + 90f else fieldRight - 90f
        ballX = gkX; ballY = centerY
        ballVX = 0f; ballVY = 0f
        // Defender takes the goal kick — opposite of attacker
        lastTouchTeam = if (side == 0) 0 else 1
        announce("GOAL KICK")
    }

    private fun update(delta: Float) {
        if (shootCharging) shootCharge = (shootCharge + delta * 1.3f).coerceAtMost(1f)
        if (manualTimer > 0f) manualTimer -= delta
        if (announceTimer > 0f) announceTimer -= delta

        if (gameOver) return
        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) resetPositions()
            return
        }
        timeLeft -= delta
        if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }

        // Possession tracking
        if (lastTouchTeam == 0) playerPossessionTime += delta
        else if (lastTouchTeam == 1) opponentPossessionTime += delta

        val controlled = controlledEntity()
        val homeNearest = nearestToBall(0)
        val awayNearest = nearestToBall(1)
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

        // Referee follows ball
        refereeX += (ballX - refereeX) * 0.05f
        refereeY += ((ballY + 80f).coerceAtMost(fieldTop - 30f) - refereeY) * 0.05f

        // Ball physics
        ballX += ballVX * delta
        ballY += ballVY * delta
        ballVX *= friction
        ballVY *= friction
        if (ballVX * ballVX + ballVY * ballVY < 100f) { ballVX = 0f; ballVY = 0f }

        // Check goal mouth first
        val inGoalMouth = ballY in goalBottom..goalTop

        // Top/bottom out-of-bounds → throw-in
        if (ballY - ballR < fieldBottom) {
            handleThrowIn(ballX.coerceIn(fieldLeft + 20f, fieldRight - 20f), fieldBottom + ballR + 2f)
            return
        }
        if (ballY + ballR > fieldTop) {
            handleThrowIn(ballX.coerceIn(fieldLeft + 20f, fieldRight - 20f), fieldTop - ballR - 2f)
            return
        }

        // Right goal line out
        if (ballX + ballR > fieldRight) {
            if (inGoalMouth) {
                // GOAL for team 0
                val scorer = lastToucher
                if (scorer != null && scorer.team == 0) {
                    homeScorers.add(ScorerInfo(0, scorer.name, currentMinute()))
                }
                playerScore++
                ballX = fieldRight + ballR; ballVX = 0f; ballVY = 0f
                resetTimer = 1f
                return
            } else {
                // Out on right goal line
                if (lastTouchTeam == 0) {
                    // I put it out → opponent goal kick
                    handleGoalKick(1)
                } else {
                    // Opponent put it out → my corner
                    handleCorner(1)
                }
                return
            }
        }

        // Left goal line out
        if (ballX - ballR < fieldLeft) {
            if (inGoalMouth) {
                // GOAL for team 1
                val scorer = lastToucher
                if (scorer != null && scorer.team == 1) {
                    awayScorers.add(ScorerInfo(1, scorer.name, currentMinute()))
                }
                opponentScore++
                ballX = fieldLeft - ballR; ballVX = 0f; ballVY = 0f
                resetTimer = 1f
                return
            } else {
                // Out on left goal line
                if (lastTouchTeam == 1) {
                    // Opponent put it out → my goal kick
                    handleGoalKick(0)
                } else {
                    // I put it out → opponent corner
                    handleCorner(0)
                }
                return
            }
        }

        // Ball vs entity collision
        for (e in entities) {
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f) {
                val overlap = e.radius + ballR - d
                val nx = (ballX - e.x) / d; val ny = (ballY - e.y) / d
                ballX += nx * overlap; ballY += ny * overlap
                val currentSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
                if (currentSpeed < 100f) {
                    ballVX = nx * dribbleSpeed; ballVY = ny * dribbleSpeed
                }
                // Update last toucher
                if (lastToucher !== e) {
                    lastToucher = e
                    lastTouchTeam = e.team
                }
            }
        }

        // AI auto-kick
        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed < kickThreshold) {
            val aiHomeNearest = nearestAIToBall(0, controlled)
            if (aiHomeNearest != null && dist(aiHomeNearest.x, aiHomeNearest.y, ballX, ballY) < aiHomeNearest.radius + ballR) {
                val dx = fieldRight - aiHomeNearest.x; val dy = centerY - aiHomeNearest.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * kickPower * 0.85f
                ballVY = dy / d * kickPower * 0.85f
                lastTouchTeam = 0; lastToucher = aiHomeNearest
                playerShots++
            }
            if (awayNearest != null && dist(awayNearest.x, awayNearest.y, ballX, ballY) < awayNearest.radius + ballR) {
                val dx = fieldLeft - awayNearest.x; val dy = centerY - awayNearest.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                val power = kickPower * game.settings.difficulty.aiKickMul * 0.85f
                ballVX = dx / d * power
                ballVY = dy / d * power
                lastTouchTeam = 1; lastToucher = awayNearest
                opponentShots++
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

    private fun drawReferee() {
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0f, 0f, 0f, 0.3f)
        game.shapes.circle(refereeX + 1.5f, refereeY - 4f, 16f, 12)
        game.shapes.setColor(1f, 0.9f, 0.1f, 1f)
        game.shapes.circle(refereeX, refereeY, 14f, 16)
        game.shapes.setColor(0.15f, 0.15f, 0.15f, 1f)
        game.shapes.circle(refereeX, refereeY, 6f, 10)
        game.shapes.end()
    }

    private fun drawControls(proj: com.badlogic.gdx.math.Matrix4) {
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.9f, 0.2f, 0.2f, 0.85f)
        game.shapes.circle(shootBtnX, shootBtnY, shootBtnR, 32)
        game.shapes.setColor(0.2f, 0.5f, 0.9f, 0.85f)
        game.shapes.circle(passBtnX, passBtnY, passBtnR, 24)
        game.shapes.setColor(0.9f, 0.8f, 0.2f, 0.85f)
        game.shapes.circle(switchBtnX, switchBtnY, switchBtnR, 24)
        game.shapes.end()

        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(1.2f)
        layout.setText(game.font, "SHOOT")
        game.font.draw(game.batch, layout, shootBtnX - layout.width / 2f, shootBtnY + layout.height / 2f - 4f)
        game.font.data.setScale(1f)
        layout.setText(game.font, "PASS")
        game.font.draw(game.batch, layout, passBtnX - layout.width / 2f, passBtnY + layout.height / 2f - 4f)
        layout.setText(game.font, "SW")
        game.font.draw(game.batch, layout, switchBtnX - layout.width / 2f, switchBtnY + layout.height / 2f - 4f)
        game.batch.end()

        if (shootCharging) {
            val barW = 180f; val barH = 18f
            val barX = shootBtnX - barW / 2f; val barY = shootBtnY + shootBtnR + 14f
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.15f, 0.15f, 0.15f, 0.9f)
            game.shapes.rect(barX, barY, barW, barH)
            val charge = shootCharge
            game.shapes.setColor(0.2f + 0.8f * charge, 0.9f - 0.7f * charge, 0.2f, 1f)
            game.shapes.rect(barX, barY, barW * charge, barH)
            game.shapes.end()
            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(0.85f)
            layout.setText(game.font, "POWER")
            game.font.draw(game.batch, layout, barX + barW / 2f - layout.width / 2f, barY + barH + 22f)
            game.batch.end()
        }
    }

    private fun possessionPercent(): Int {
        val total = playerPossessionTime + opponentPossessionTime
        if (total < 0.1f) return 50
        return ((playerPossessionTime / total) * 100).toInt()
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

        drawReferee()

        for (e in entities) {
            if (e.team == 0) drawPerson(e, homeColor, homeSkin)
            else drawPerson(e, awayColor, awaySkin)
        }

        val controlled = controlledEntity()
        if (controlled != null && !gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(1f, 1f, 0f, 1f)
            game.shapes.circle(controlled.x, controlled.y, controlled.radius + 10f, 32)
            game.shapes.end()
        }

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
        } else if (announceTimer > 0f) {
            game.font.color = Color(1f, 0.9f, 0.2f, 1f)
            game.font.data.setScale(2f)
            layout.setText(game.font, announceText)
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, fieldTop - 40f)
        }
        game.batch.end()

        drawControls(proj)

        if (gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.8f)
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
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, viewport.worldHeight - 130f)

            game.font.data.setScale(2.4f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, viewport.worldHeight - 200f)

            // Stats
            game.font.data.setScale(1.2f)
            var y = viewport.worldHeight - 260f
            layout.setText(game.font, "Possession")
            game.font.draw(game.batch, layout, 150f, y)
            val pPos = possessionPercent()
            layout.setText(game.font, "$pPos%   ${100 - pPos}%")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, y)
            y -= 34f

            layout.setText(game.font, "Shots")
            game.font.draw(game.batch, layout, 150f, y)
            layout.setText(game.font, "$playerShots   $opponentShots")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, y)
            y -= 44f

            // Scorers
            game.font.data.setScale(1.1f)
            game.font.color = Color(0.9f, 0.9f, 0.9f, 1f)
            if (homeScorers.isNotEmpty()) {
                layout.setText(game.font, "${homeTeam.short}:")
                game.font.draw(game.batch, layout, 150f, y)
                y -= 28f
                for (s in homeScorers) {
                    layout.setText(game.font, "  ${s.minute}' ${s.playerName}")
                    game.font.draw(game.batch, layout, 150f, y)
                    y -= 26f
                }
            }
            if (awayScorers.isNotEmpty()) {
                layout.setText(game.font, "${awayTeam.short}:")
                game.font.draw(game.batch, layout, viewport.worldWidth - 400f, y + (if (homeScorers.isNotEmpty()) 0f else 0f))
                var ay = y
                for (s in awayScorers) {
                    layout.setText(game.font, "  ${s.minute}' ${s.playerName}")
                    game.font.draw(game.batch, layout, viewport.worldWidth - 400f, ay)
                    ay -= 26f
                }
            }

            game.font.color = Color.WHITE
            game.font.data.setScale(1.6f)
            layout.setText(game.font, "TAP TO CONTINUE")
            game.font.draw(game.batch, layout, centerX - layout.width / 2f, 60f)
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
