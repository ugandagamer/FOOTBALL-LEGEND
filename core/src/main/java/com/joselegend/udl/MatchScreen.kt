package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class Entity(
    val team: Int,
    var x: Float, var y: Float,
    var faceX: Float, var faceY: Float,
    val role: String,
    val baseX: Float, val baseY: Float,
    val number: Int, val name: String,
    val rating: Int = 75
) {
    val isGK: Boolean = role == "GK"
    val radius: Float = if (isGK) 26f else 22f
    var animPhase: Float = (number * 1.7f)
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    // World physics field (unchanged logic space)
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

    // Perspective screen rect for pitch trapezoid
    private var pitchScreenBottomY = 95f
    private var pitchScreenTopY = 560f
    private var pitchBottomLeftX = 24f
    private var pitchBottomRightX = 1256f
    private var pitchTopLeftX = 190f
    private var pitchTopRightX = 1090f

    private val entities = mutableListOf<Entity>()
    private var ballX = 640f
    private var ballY = 360f
    private var ballVX = 0f
    private var ballVY = 0f
    private var ballZ = 0f
    private var ballVZ = 0f
    private val ballR = 14f

    // Joystick (bottom-left)
    private var joyPointer = -1
    private var joyCenterX = 210f
    private var joyCenterY = 175f
    private val joyOuterR = 110f
    private val joyKnobR = 44f
    private var joyVectorX = 0f
    private var joyVectorY = 0f
    private var joyActive = false

    // Action buttons (bottom-right) — DLS style
    private var btnAPointer = -1
    private var btnBPointer = -1
    private var btnCPointer = -1
    private var shootCharging = false
    private var shootCharge = 0f

    private var btnAX = 1140f; private var btnAY = 130f; private val btnAR = 78f
    private var btnBX = 960f;  private var btnBY = 150f; private val btnBR = 62f
    private var btnCX = 1090f; private var btnCY = 300f; private val btnCR = 62f

    // Top HUD
    private val pauseRect = com.badlogic.gdx.math.Rectangle()
    private val boostRect = com.badlogic.gdx.math.Rectangle()
    private var speedBoost = false
    private var paused = false
    private var pauseResumeRect = com.badlogic.gdx.math.Rectangle()
    private var pauseExitRect = com.badlogic.gdx.math.Rectangle()

    private var manualIndex = -1
    private var manualTimer = 0f

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var totalSeconds = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false
    private var matchTime = 0f

    // Stats
    private val goals = mutableListOf<GoalEvent>()
    private var homeShots = 0
    private var awayShots = 0
    private var homePossessionTime = 0f
    private var awayPossessionTime = 0f
    private var lastKickerName = ""
    private var lastKickerTeam = 0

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
    private val homeShorts = Color.WHITE
    private val awayShorts = Color(0.08f, 0.1f, 0.15f, 1f)
    private val homeSkin = Color(0.78f, 0.58f, 0.42f, 1f)
    private val awaySkin = Color(0.55f, 0.4f, 0.28f, 1f)

    private fun recomputeField() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 40f
        fieldLeft = margin; fieldRight = w - margin
        fieldBottom = margin; fieldTop = h - margin
        fieldW = fieldRight - fieldLeft; fieldH = fieldTop - fieldBottom
        centerX = w / 2f; centerY = h / 2f
        goalTop = centerY + 100f; goalBottom = centerY - 100f

        // DLS perspective screen pitch
        pitchScreenBottomY = 90f
        pitchScreenTopY = h - 155f
        pitchBottomLeftX = 28f
        pitchBottomRightX = w - 28f
        pitchTopLeftX = w * 0.15f
        pitchTopRightX = w * 0.85f

        // Virtual joystick bottom-left
        joyCenterX = 210f
        joyCenterY = 175f

        // Action buttons bottom-right
        btnAX = w - 125f; btnAY = 130f
        btnBX = w - 295f; btnBY = 148f
        btnCX = w - 165f; btnCY = 295f

        pauseRect.set(20f, h - 64f, 48f, 44f)
        boostRect.set(w - 74f, h - 64f, 54f, 44f)
    }

    private fun slotCompatible(slotRole: String, playerPos: String): Boolean {
        if (slotRole == playerPos) return true
        val groups = listOf(
            setOf("GK"),
            setOf("CB", "RB", "LB", "LWB", "RWB"),
            setOf("CDM", "CM", "CAM", "LM", "RM"),
            setOf("LW", "RW", "ST", "CF")
        )
        return groups.any { slotRole in it && playerPos in it }
    }

    private fun arrangeForFormation(formation: Formation, starters: List<Player>): List<Player> {
        val available = starters.toMutableList()
        val ordered = mutableListOf<Player>()
        for (slot in formation.positions) {
            val idx = available.indexOfFirst { slotCompatible(slot.role, it.position) }
            val pick = if (idx >= 0) available.removeAt(idx) else available.removeAt(0)
            ordered.add(pick)
        }
        return ordered
    }

    private fun setupEntities() {
        entities.clear()
        val homeFormation = game.playerFormation ?: Db.formations.first()
        val awayFormation = Db.formations.first()

        val homeStarters = SquadExtras.starters(homeTeam, game.playerSquad)
        val awayStarters = SquadExtras.starters(awayTeam, null)

        val homeOrdered = arrangeForFormation(homeFormation, homeStarters)
        val awayOrdered = arrangeForFormation(awayFormation, awayStarters)

        homeFormation.positions.forEachIndexed { i, pos ->
            val p = homeOrdered.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(Entity(0, 0f, 0f, 1f, 0f, pos.role, pos.x, pos.y, p.number, p.name, p.rating))
        }
        awayFormation.positions.forEachIndexed { i, pos ->
            val p = awayOrdered.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(Entity(1, 0f, 0f, -1f, 0f, pos.role, pos.x, pos.y, p.number, p.name, p.rating))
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
        ballZ = 0f; ballVZ = 0f
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        manualIndex = -1; manualTimer = 0f
    }

    override fun show() {
        totalSeconds = game.settings.matchSeconds.toFloat()
        timeLeft = totalSeconds
        playerScore = 0; opponentScore = 0
        gameOver = false; paused = false; resetTimer = 0f
        shootCharging = false; shootCharge = 0f
        btnAPointer = -1; btnBPointer = -1; btnCPointer = -1
        manualIndex = -1; manualTimer = 0f
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        goals.clear()
        homeShots = 0; awayShots = 0
        homePossessionTime = 0f; awayPossessionTime = 0f
        lastKickerName = ""; lastKickerTeam = 0
        initialized = false
        matchTime = 0f
        speedBoost = false

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                val wx = tmp.x; val wy = tmp.y

                // Pause overlay first
                if (paused) {
                    if (pauseResumeRect.contains(wx, wy)) { paused = false; return true }
                    if (pauseExitRect.contains(wx, wy)) { game.setScreen(MenuScreen(game)); return true }
                    return true
                }
                // Game over tap
                if (gameOver) { endMatch(); return true }

                // Top buttons
                if (pauseRect.contains(wx, wy)) { paused = true; return true }
                if (boostRect.contains(wx, wy)) { speedBoost = !speedBoost; return true }

                // Right action buttons
                if (inCircle(wx, wy, btnAX, btnAY, btnAR)) {
                    shootCharging = true; shootCharge = 0f; btnAPointer = pointer
                    return true
                }
                if (inCircle(wx, wy, btnBX, btnBY, btnBR)) {
                    btnBPointer = pointer; doLowPass(); return true
                }
                if (inCircle(wx, wy, btnCX, btnCY, btnCR)) {
                    btnCPointer = pointer; doLoftedKick(); return true
                }

                // Virtual joystick: any touch in left half activates dynamic joystick
                if (wx < viewport.worldWidth * 0.48f) {
                    joyPointer = pointer
                    joyActive = true
                    joyCenterX = wx.coerceIn(100f, 360f)
                    joyCenterY = wy.coerceIn(120f, 320f)
                    joyVectorX = 0f; joyVectorY = 0f
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (pointer == joyPointer && joyActive) {
                    val dx = tmp.x - joyCenterX
                    val dy = tmp.y - joyCenterY
                    val d = sqrt(dx * dx + dy * dy)
                    if (d > 1f) {
                        val clamped = min(d, joyOuterR)
                        joyVectorX = (dx / d) * (clamped / joyOuterR)
                        joyVectorY = (dy / d) * (clamped / joyOuterR)
                    }
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer == btnAPointer && shootCharging) {
                    doHardKick(shootCharge)
                    shootCharging = false; btnAPointer = -1; shootCharge = 0f
                }
                if (pointer == joyPointer) {
                    joyActive = false; joyPointer = -1
                    joyVectorX = 0f; joyVectorY = 0f
                }
                if (pointer == btnBPointer) btnBPointer = -1
                if (pointer == btnCPointer) btnCPointer = -1
                return true
            }
        }
    }

    private fun inCircle(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = x - cx; val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    private fun endMatch() {
        val homePoss = if (homePossessionTime + awayPossessionTime > 0f)
            homePossessionTime / (homePossessionTime + awayPossessionTime)
        else 0.5f
        val result = MatchResult(
            homeTeam = homeTeam,
            awayTeam = awayTeam,
            homeScore = playerScore,
            awayScore = opponentScore,
            goals = goals.toList(),
            homeShots = homeShots,
            awayShots = awayShots,
            homePossession = homePoss
        )
        game.lastResult = result
        game.career.recordMatch(playerScore, opponentScore)
        for (g in goals) {
            if (g.team == 0) {
                homeTeam.players.firstOrNull { it.name == g.scorer }?.let {
                    it.form = (it.form + 1).coerceAtMost(3)
                }
            }
        }
        game.setScreen(ResultsScreen(game))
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
            e.animPhase += delta * 12f
        }
    }

    private fun moveByVector(e: Entity, vx: Float, vy: Float, speed: Float, delta: Float) {
        val len = sqrt(vx * vx + vy * vy)
        if (len > 0.05f) {
            val step = speed * delta * min(1f, len)
            e.x += (vx / len) * step
            e.y += (vy / len) * step
            e.faceX = vx / len
            e.faceY = vy / len
            e.animPhase += delta * 13f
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
        if (e.team == 0) {
            targetX = fieldLeft + e.baseX * fieldW; targetY = fieldBottom + e.baseY * fieldH
        } else {
            targetX = fieldRight - e.baseX * fieldW; targetY = fieldBottom + (1f - e.baseY) * fieldH
        }
        targetX += (ballX - centerX) * 0.3f
        targetY += (ballY - centerY) * 0.3f
        moveToward(e, targetX, targetY, speed, delta)
    }

    private fun doHardKick(charge: Float) {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val goalX = fieldRight; val goalY = centerY
        val dx = goalX - controlled.x; val dy = goalY - controlled.y
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val effectiveCharge = if (charge < 0.15f) 0.45f else charge
        val power = kickPower * (0.65f + effectiveCharge * 0.85f)
        ballVX = dx / d * power
        ballVY = dy / d * power
        ballVZ = 90f + effectiveCharge * 90f
        homeShots++
        lastKickerName = controlled.name
        lastKickerTeam = 0
        manualTimer = 0f
    }

    private fun doLowPass() {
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
            if (d < 40f || d > 620f) continue
            val dot = (dx * ux + dy * uy) / d
            if (dot < 0.15f) continue
            val score = d / (dot + 0.25f)
            if (score < bestScore) { bestScore = score; best = e }
        }
        if (best != null) {
            val dx = best.x - controlled.x; val dy = best.y - controlled.y
            val d = max(sqrt(dx * dx + dy * dy), 1f)
            ballVX = dx / d * passPower; ballVY = dy / d * passPower
        } else {
            ballVX = ux * passPower * 0.85f; ballVY = uy * passPower * 0.85f
        }
        ballVZ = 0f; ballZ = 0f
        lastKickerName = controlled.name
        lastKickerTeam = 0
        manualTimer = 0f
    }

    private fun doLoftedKick() {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val fx = controlled.faceX; val fy = controlled.faceY
        val fLen = max(sqrt(fx * fx + fy * fy), 0.01f)
        val ux = fx / fLen; val uy = fy / fLen

        // Find teammate further forward
        var target: Entity? = null
        var bestScore = -Float.MAX_VALUE
        for (e in entities) {
            if (e.team != 0 || e === controlled) continue
            val dx = e.x - controlled.x; val dy = e.y - controlled.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 80f || d > 700f) continue
            val dot = (dx * ux + dy * uy) / d
            if (dot < 0.0f) continue
            val forwardBonus = dx * 0.5f
            val score = dot * 400f + forwardBonus - d * 0.3f
            if (score > bestScore) { bestScore = score; target = e }
        }
        val tx = target?.x ?: (controlled.x + ux * 420f)
        val ty = target?.y ?: (controlled.y + uy * 420f)
        val dx = tx - controlled.x; val dy = ty - controlled.y
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val power = passPower * 1.15f
        ballVX = dx / d * power; ballVY = dy / d * power
        ballVZ = 220f
        lastKickerName = controlled.name
        lastKickerTeam = 0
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

    private fun update(delta: Float) {
        matchTime += delta
        if (paused) return
        if (shootCharging) shootCharge = (shootCharge + delta * 1.3f).coerceAtMost(1f)
        if (manualTimer > 0f) manualTimer -= delta

        if (gameOver) return
        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) resetPositions()
            return
        }
        timeLeft -= delta
        if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }

        val homeNear = nearestToBall(0)
        val awayNear = nearestToBall(1)
        if (homeNear != null && awayNear != null) {
            val hd = dist2(homeNear.x, homeNear.y, ballX, ballY)
            val ad = dist2(awayNear.x, awayNear.y, ballX, ballY)
            if (hd < ad) homePossessionTime += delta else awayPossessionTime += delta
        }

        val controlled = controlledEntity()
        val boostMul = if (speedBoost) 1.18f else 1.0f
        val aiSpeedMul = game.settings.difficulty.aiSpeedMul * boostMul

        for (e in entities) {
            when {
                e === controlled && joyActive -> {
                    // Joystick Y is screen-up, world Y is up
                    moveByVector(e, joyVectorX, joyVectorY, playerSpeed * boostMul, delta)
                }
                e === controlled -> moveToward(e, ballX, ballY, playerSpeed * 0.75f * boostMul, delta)
                e === homeNear -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul, delta)
                e === awayNear -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul * 1.05f, delta)
                else -> updateFormationAI(e, delta)
            }
            clampEntity(e)
        }

        ballX += ballVX * delta
        ballY += ballVY * delta
        ballVX *= friction
        ballVY *= friction
        if (ballVX * ballVX + ballVY * ballVY < 100f) { ballVX = 0f; ballVY = 0f }

        // Loft physics
        if (ballZ > 0f || ballVZ > 0f) {
            ballZ += ballVZ * delta
            ballVZ -= 520f * delta
            if (ballZ <= 0f) { ballZ = 0f; ballVZ = 0f }
        }

        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.8f }
        if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.8f }

        val inGoalMouth = ballY in goalBottom..goalTop
        if (ballX - ballR < fieldLeft && !inGoalMouth) { ballX = fieldLeft + ballR; ballVX = -ballVX * 0.8f }
        if (ballX + ballR > fieldRight && !inGoalMouth) { ballX = fieldRight - ballR; ballVX = -ballVX * 0.8f }

        val elapsed = totalSeconds - timeLeft
        val minute = (elapsed * 90f / totalSeconds).toInt().coerceIn(1, 90)

        if (ballX + ballR >= fieldRight && inGoalMouth) {
            playerScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Player" }, 0, minute))
            ballX = fieldRight + ballR; ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f
            resetTimer = 1f
            return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Opponent" }, 1, minute))
            ballX = fieldLeft - ballR; ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f
            resetTimer = 1f
            return
        }

        for (e in entities) {
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f && ballZ < 38f) {
                val overlap = e.radius + ballR - d
                val nx = (ballX - e.x) / d; val ny = (ballY - e.y) / d
                ballX += nx * overlap; ballY += ny * overlap
                val currentSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
                if (currentSpeed < 100f) { ballVX = nx * dribbleSpeed; ballVY = ny * dribbleSpeed }
                lastKickerName = e.name
                lastKickerTeam = e.team
            }
        }

        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed < kickThreshold && ballZ < 20f) {
            val aiHomeNearest = nearestAIToBall(0, controlled)
            if (aiHomeNearest != null && dist(aiHomeNearest.x, aiHomeNearest.y, ballX, ballY) < aiHomeNearest.radius + ballR) {
                val dx = fieldRight - aiHomeNearest.x; val dy = centerY - aiHomeNearest.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * kickPower * 0.85f; ballVY = dy / d * kickPower * 0.85f
                homeShots++; lastKickerName = aiHomeNearest.name; lastKickerTeam = 0
            }
            if (awayNear != null && dist(awayNear.x, awayNear.y, ballX, ballY) < awayNear.radius + ballR) {
                val dx = fieldLeft - awayNear.x; val dy = centerY - awayNear.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                val power = kickPower * game.settings.difficulty.aiKickMul * 0.85f
                ballVX = dx / d * power; ballVY = dy / d * power
                awayShots++; lastKickerName = awayNear.name; lastKickerTeam = 1
            }
        }
    }

    // ==================== PERSPECTIVE PROJECTION ====================

    /** Map world (x,y) to screen (sx,sy) in DLS angled perspective. */
    private fun project(wx: Float, wy: Float, out: FloatArray) {
        val nx = ((wx - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val ny = ((wy - fieldBottom) / fieldH).coerceIn(0f, 1f)

        val sy = pitchScreenBottomY + (pitchScreenTopY - pitchScreenBottomY) * ny
        val leftX = pitchBottomLeftX + (pitchTopLeftX - pitchBottomLeftX) * ny
        val rightX = pitchBottomRightX + (pitchTopRightX - pitchBottomRightX) * ny
        val sx = leftX + (rightX - leftX) * nx

        out[0] = sx
        out[1] = sy
        out[2] = 0.62f + 0.48f * (1f - ny) // depth scale: larger near bottom
    }

    private val pA = FloatArray(3)
    private val pB = FloatArray(3)
    private val pC = FloatArray(3)
    private val pD = FloatArray(3)
    private val pTmp = FloatArray(3)

    private fun fillQuad(shapes: ShapeRenderer, ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float, color: Color) {
        shapes.setColor(color)
        shapes.triangle(ax, ay, bx, by, cx, cy)
        shapes.triangle(ax, ay, cx, cy, dx, dy)
    }

    private fun drawPitch(shapes: ShapeRenderer, w: Float, h: Float) {
        // Sky / stadium back
        shapes.setColor(0.06f, 0.09f, 0.14f, 1f)
        shapes.rect(0f, 0f, w, h)

        // Stadium stands behind top touchline
        val standBottom = pitchScreenTopY
        val standTop = h
        shapes.setColor(0.08f, 0.12f, 0.18f, 1f)
        shapes.rect(0f, standBottom, w, standTop - standBottom)

        // Crowd tiers (speckled bands)
        val tiers = 4
        val th = (standTop - standBottom) / tiers
        for (t in 0 until tiers) {
            val y = standBottom + t * th
            val c = if (t % 2 == 0) Color(0.11f, 0.16f, 0.24f, 1f) else Color(0.09f, 0.13f, 0.2f, 1f)
            shapes.setColor(c)
            shapes.rect(0f, y, w, th)

            // Crowd speckles
            var x = 12f + t * 7f
            while (x < w - 12f) {
                val shade = 0.25f + ((x.toInt() * 13 + t * 7) % 35) / 100f
                shapes.setColor(shade, shade * 1.1f, shade * 0.9f, 0.85f)
                val cw = 6f + ((x.toInt() * 3) % 5)
                val ch = 5f + ((t * 3 + x.toInt()) % 4)
                shapes.rect(x, y + th * 0.25f, cw, ch)
                x += 14f
            }
        }

        // Stadium roof / floodlight strip at very top
        shapes.setColor(0.04f, 0.06f, 0.1f, 1f)
        shapes.rect(0f, h - 22f, w, 22f)

        // Tunnel / centre feature in stand
        shapes.setColor(0.15f, 0.17f, 0.2f, 1f)
        shapes.rect(w / 2f - 52f, standBottom, 104f, 44f)
        shapes.setColor(0.08f, 0.09f, 0.11f, 1f)
        shapes.rect(w / 2f - 38f, standBottom + 4f, 76f, 30f)

        // Advertising boards at top touchline
        shapes.setColor(0.9f, 0.92f, 0.95f, 1f)
        shapes.rect(pitchTopLeftX - 20f, pitchScreenTopY - 10f, pitchTopRightX - pitchTopLeftX + 40f, 12f)
        shapes.setColor(0.08f, 0.45f, 0.2f, 1f)
        shapes.rect(pitchTopLeftX, pitchScreenTopY - 8f, (pitchTopRightX - pitchTopLeftX) * 0.32f, 8f)
        shapes.setColor(0.1f, 0.25f, 0.55f, 1f)
        shapes.rect(pitchTopLeftX + (pitchTopRightX - pitchTopLeftX) * 0.36f, pitchScreenTopY - 8f,
            (pitchTopRightX - pitchTopLeftX) * 0.28f, 8f)

        // Surrounding dark grass outside pitch
        shapes.setColor(0.07f, 0.28f, 0.1f, 1f)
        fillQuad(
            shapes,
            0f, 0f,
            w, 0f,
            pitchBottomRightX + 14f, pitchScreenBottomY - 18f,
            pitchBottomLeftX - 14f, pitchScreenBottomY - 18f
        )

        // Pitch stripes in perspective (14 vertical stripes)
        val stripes = 14
        for (i in 0 until stripes) {
            val nx0 = i / stripes.toFloat()
            val nx1 = (i + 1) / stripes.toFloat()
            val wx0 = fieldLeft + nx0 * fieldW
            val wx1 = fieldLeft + nx1 * fieldW

            project(wx0, fieldBottom, pA)
            project(wx1, fieldBottom, pB)
            project(wx1, fieldTop, pC)
            project(wx0, fieldTop, pD)

            val col = if (i % 2 == 0) Color(0.15f, 0.48f, 0.17f, 1f) else Color(0.12f, 0.41f, 0.14f, 1f)
            fillQuad(shapes, pA[0], pA[1], pB[0], pB[1], pC[0], pC[1], pD[0], pD[1], col)
        }
    }

    private fun drawPitchLines(shapes: ShapeRenderer) {
        shapes.begin(ShapeRenderer.ShapeType.Line)
        shapes.setColor(1f, 1f, 1f, 0.9f)

        // Outer touchlines & goal lines
        project(fieldLeft, fieldBottom, pA)
        project(fieldRight, fieldBottom, pB)
        project(fieldRight, fieldTop, pC)
        project(fieldLeft, fieldTop, pD)
        shapes.line(pA[0], pA[1], pB[0], pB[1])
        shapes.line(pB[0], pB[1], pC[0], pC[1])
        shapes.line(pC[0], pC[1], pD[0], pD[1])
        shapes.line(pD[0], pD[1], pA[0], pA[1])

        // Halfway line
        project(centerX, fieldBottom, pA)
        project(centerX, fieldTop, pB)
        shapes.line(pA[0], pA[1], pB[0], pB[1])

        // Center circle (perspective ellipse)
        project(centerX, centerY, pTmp)
        val localScale = pTmp[2]
        val rx = 62f * (fieldW / fieldH) * 0.52f * localScale
        val ry = 62f * 0.42f * localScale
        shapes.ellipse(pTmp[0] - rx, pTmp[1] - ry, rx * 2f, ry * 2f, 36)
        shapes.circle(pTmp[0], pTmp[1], 2.5f, 10)

        // Penalty boxes
        val penW = 150f
        val penH = 400f
        val penY0 = centerY - penH / 2f
        val penY1 = centerY + penH / 2f
        for (boxLeft in listOf(fieldLeft, fieldRight - penW)) {
            project(boxLeft, penY0, pA)
            project(boxLeft + penW, penY0, pB)
            project(boxLeft + penW, penY1, pC)
            project(boxLeft, penY1, pD)
            shapes.line(pA[0], pA[1], pB[0], pB[1])
            shapes.line(pB[0], pB[1], pC[0], pC[1])
            shapes.line(pC[0], pC[1], pD[0], pD[1])
            shapes.line(pD[0], pD[1], pA[0], pA[1])
        }

        // Goal areas
        val gaW = 70f
        val gaH = 220f
        val gaY0 = centerY - gaH / 2f
        val gaY1 = centerY + gaH / 2f
        for (boxLeft in listOf(fieldLeft, fieldRight - gaW)) {
            project(boxLeft, gaY0, pA)
            project(boxLeft + gaW, gaY0, pB)
            project(boxLeft + gaW, gaY1, pC)
            project(boxLeft, gaY1, pD)
            shapes.line(pA[0], pA[1], pB[0], pB[1])
            shapes.line(pB[0], pB[1], pC[0], pC[1])
            shapes.line(pC[0], pC[1], pD[0], pD[1])
            shapes.line(pD[0], pD[1], pA[0], pA[1])
        }

        shapes.end()
    }

    private fun drawGoals(shapes: ShapeRenderer) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Left goal
        project(fieldLeft, goalBottom, pA)
        project(fieldLeft - 36f, goalBottom, pB)
        project(fieldLeft - 36f, goalTop, pC)
        project(fieldLeft, goalTop, pD)

        // Net fill
        shapes.setColor(1f, 1f, 1f, 0.22f)
        fillQuad(shapes, pA[0], pA[1], pB[0], pB[1], pC[0], pC[1], pD[0], pD[1])

        // Posts
        shapes.setColor(1f, 1f, 1f, 0.95f)
        val postW = 5f * pA[2]
        shapes.rectLine(pA[0], pA[1], pD[0], pD[1], postW)
        shapes.rectLine(pB[0], pB[1], pC[0], pC[1], postW * 0.85f)

        // Right goal
        project(fieldRight, goalBottom, pA)
        project(fieldRight + 36f, goalBottom, pB)
        project(fieldRight + 36f, goalTop, pC)
        project(fieldRight, goalTop, pD)
        shapes.setColor(1f, 1f, 1f, 0.22f)
        fillQuad(shapes, pA[0], pA[1], pB[0], pB[1], pC[0], pC[1], pD[0], pD[1])
        shapes.setColor(1f, 1f, 1f, 0.95f)
        shapes.rectLine(pA[0], pA[1], pD[0], pD[1], postW)
        shapes.rectLine(pB[0], pB[1], pC[0], pC[1], postW * 0.85f)

        shapes.end()
    }

    // ==================== DLS HUMANOID PLAYER SPRITE ====================

    private fun drawFootballer(shapes: ShapeRenderer, e: Entity, jersey: Color, shorts: Color, skin: Color, controlled: Boolean) {
        project(e.x, e.y, pTmp)
        val sx = pTmp[0]
        val sy = pTmp[1]
        val s = pTmp[2]

        val h = 48f * s          // total figure height
        val bodyW = 15f * s
        val run = sin(e.animPhase)
        val legSwing = run * 4.5f * s

        shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Ground shadow
        shapes.setColor(0f, 0f, 0f, 0.38f)
        shapes.ellipse(sx - bodyW * 1.15f, sy - 5f * s, bodyW * 2.3f, 8.5f * s, 16)

        // Legs (socks/legs)
        val legY = sy + 6f * s
        shapes.setColor(skin)
        shapes.rectLine(sx - 4.5f * s, legY, sx - 4.5f * s - legSwing * 0.4f, legY + 15f * s, 4.4f * s)
        shapes.rectLine(sx + 4.5f * s, legY, sx + 4.5f * s + legSwing * 0.4f, legY + 15f * s, 4.4f * s)

        // Boots
        shapes.setColor(0.08f, 0.08f, 0.1f, 1f)
        shapes.circle(sx - 5f * s - legSwing * 0.4f, legY - 1f * s, 3.2f * s, 10)
        shapes.circle(sx + 5f * s + legSwing * 0.4f, legY - 1f * s, 3.2f * s, 10)

        // Shorts
        shapes.setColor(shorts)
        shapes.rect(sx - 7.5f * s, legY + 12f * s, 15f * s, 10f * s)

        // Torso / jersey
        shapes.setColor(jersey)
        shapes.rect(sx - 8.5f * s, legY + 21f * s, 17f * s, 17f * s)
        // Sleeves
        shapes.circle(sx - 9f * s, legY + 35f * s, 4f * s, 10)
        shapes.circle(sx + 9f * s, legY + 35f * s, 4f * s, 10)

        // Arms
        shapes.setColor(skin)
        shapes.rectLine(sx - 10f * s, legY + 33f * s, sx - 12f * s - legSwing * 0.3f, legY + 22f * s, 3.1f * s)
        shapes.rectLine(sx + 10f * s, legY + 33f * s, sx + 12f * s + legSwing * 0.3f, legY + 22f * s, 3.1f * s)

        // Head
        val headY = legY + 43f * s
        shapes.setColor(skin)
        shapes.circle(sx, headY, 6.4f * s, 14)
        // Hair cap
        shapes.setColor(hair)
        shapes.arc(sx, headY, 6.5f * s, 20f, 140f, 12)

        // Facing indicator small chevron near feet
        val ang = atan2(e.faceY, e.faceX)
        val fx = cos(ang)
        val fy = sin(ang)
        shapes.setColor(1f, 1f, 1f, 0.85f)
        val tipX = sx + fx * 15f * s
        val tipY = sy + fy * 8f * s
        shapes.circle(tipX, tipY, 2.2f * s, 8)

        shapes.end()

        // Controlled player green DLS marker above head
        if (controlled) {
            shapes.begin(ShapeRenderer.ShapeType.Filled)
            val mx = sx
            val my = headY + 14f * s
            shapes.setColor(0.15f, 0.9f, 0.35f, 1f)
            shapes.triangle(
                mx - 8f * s, my + 8f * s,
                mx + 8f * s, my + 8f * s,
                mx, my - 4f * s
            )
            shapes.end()
        }
    }

    private fun drawBall(shapes: ShapeRenderer) {
        project(ballX, ballY, pTmp)
        val sx = pTmp[0]
        val sy = pTmp[1]
        val s = pTmp[2]
        val r = ballR * 0.62f * s
        val lift = ballZ * 0.28f * s

        val bc = game.settings.ballColor

        shapes.begin(ShapeRenderer.ShapeType.Filled)
        // Shadow on pitch
        shapes.setColor(0f, 0f, 0f, 0.35f)
        shapes.ellipse(sx - r * 1.1f, sy - r * 0.35f, r * 2.2f, r * 0.7f, 12)

        // Ball
        val by = sy + r * 0.7f + lift
        shapes.setColor(bc)
        shapes.circle(sx, by, r, 16)
        shapes.setColor(0.08f, 0.08f, 0.1f, 1f)
        shapes.circle(sx, by, r * 0.28f, 8)
        shapes.end()
    }

    // ==================== DLS HUD ====================

    private fun drawHudShapes(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)

        // ---- Top scoreboard bar ----
        val barH = 44f
        val barY = h - barH - 14f
        val barW = 420f
        val barX = w / 2f - barW / 2f

        // Pause button
        roundedRect(shapes, pauseRect.x, pauseRect.y, pauseRect.width, pauseRect.height, 8f, Color(0.12f, 0.18f, 0.28f, 0.92f))
        shapes.setColor(0.9f, 0.95f, 1f, 1f)
        shapes.rect(pauseRect.x + 14f, pauseRect.y + 11f, 6f, 22f)
        shapes.rect(pauseRect.x + 26f, pauseRect.y + 11f, 6f, 22f)

        // Boost button R+
        val boostCol = if (speedBoost) Color(0.2f, 0.75f, 0.35f, 0.95f) else Color(0.12f, 0.18f, 0.28f, 0.92f)
        roundedRect(shapes, boostRect.x, boostRect.y, boostRect.width, boostRect.height, 8f, boostCol)

        // Scoreboard background
        roundedRect(shapes, barX, barY, barW, barH, 10f, Color(0.08f, 0.12f, 0.2f, 0.95f))
        // Home badge box
        roundedRect(shapes, barX + 8f, barY + 6f, 32f, 32f, 6f, homeColor)
        // Away badge box
        roundedRect(shapes, barX + barW - 40f, barY + 6f, 32f, 32f, 6f, awayColor)
        // Score pill
        roundedRect(shapes, barX + 150f, barY + 6f, 120f, 32f, 8f, Color(0.95f, 0.97f, 1f, 0.96f))
        // Timer pill
        roundedRect(shapes, barX + barW + 10f, barY, 96f, barH, 10f, Color(0.08f, 0.12f, 0.2f, 0.95f))

        // ---- Virtual Joystick (bottom-left) ----
        shapes.setColor(1f, 1f, 1f, 0.14f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR, 40)
        shapes.setColor(1f, 1f, 1f, 0.22f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR - 4f, 40)
        shapes.setColor(0.15f, 0.2f, 0.28f, 0.35f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR - 8f, 40)

        // Direction arrows on ring
        shapes.setColor(1f, 1f, 1f, 0.55f)
        shapes.triangle(joyCenterX - 7f, joyCenterY + joyOuterR * 0.68f, joyCenterX + 7f, joyCenterY + joyOuterR * 0.68f, joyCenterX, joyCenterY + joyOuterR * 0.82f)
        shapes.triangle(joyCenterX - 7f, joyCenterY - joyOuterR * 0.68f, joyCenterX + 7f, joyCenterY - joyOuterR * 0.68f, joyCenterX, joyCenterY - joyOuterR * 0.82f)
        shapes.triangle(joyCenterX - joyOuterR * 0.68f, joyCenterY + 7f, joyCenterX - joyOuterR * 0.68f, joyCenterY - 7f, joyCenterX - joyOuterR * 0.82f, joyCenterY)
        shapes.triangle(joyCenterX + joyOuterR * 0.68f, joyCenterY + 7f, joyCenterX + joyOuterR * 0.68f, joyCenterY - 7f, joyCenterX + joyOuterR * 0.82f, joyCenterY)

        // Joystick knob
        val kx = joyCenterX + joyVectorX * (joyOuterR - joyKnobR * 0.6f)
        val ky = joyCenterY + joyVectorY * (joyOuterR - joyKnobR * 0.6f)
        shapes.setColor(1f, 1f, 1f, 0.28f)
        shapes.circle(kx, ky, joyKnobR, 32)
        shapes.setColor(0.82f, 0.86f, 0.9f, 0.55f)
        shapes.circle(kx, ky, joyKnobR - 5f, 32)

        // ---- Action buttons (DLS style) ----
        // A Hard Kick
        shapes.setColor(1f, 1f, 1f, 0.18f)
        shapes.circle(btnAX, btnAY, btnAR, 36)
        shapes.setColor(0.9f, 0.92f, 0.95f, 0.32f)
        shapes.circle(btnAX, btnAY, btnAR - 5f, 36)

        // B Low Kick / Pass
        shapes.setColor(1f, 1f, 1f, 0.18f)
        shapes.circle(btnBX, btnBY, btnBR, 32)
        shapes.setColor(0.9f, 0.92f, 0.95f, 0.32f)
        shapes.circle(btnBX, btnBY, btnBR - 5f, 32)

        // C Lofted
        shapes.setColor(1f, 1f, 1f, 0.18f)
        shapes.circle(btnCX, btnCY, btnCR, 32)
        shapes.setColor(0.9f, 0.92f, 0.95f, 0.32f)
        shapes.circle(btnCX, btnCY, btnCR - 5f, 32)

        // Charge bar when holding A
        if (shootCharging) {
            val barW = 140f
            val barH = 12f
            val bx = btnAX - barW / 2f
            val by = btnAY + btnAR + 12f
            roundedRect(shapes, bx, by, barW, barH, 6f, Color(0.1f, 0.12f, 0.16f, 0.9f))
            val r = 0.25f + 0.75f * shootCharge
            val g = 0.9f - 0.7f * shootCharge
            roundedRect(shapes, bx, by, barW * shootCharge, barH, 6f, Color(r, g, 0.2f, 1f))
        }

        // ---- Mini radar (bottom-center) ----
        val radarW = 170f
        val radarH = 92f
        val radarX = w / 2f - radarW / 2f
        val radarY = 58f
        roundedRect(shapes, radarX, radarY, radarW, radarH, 6f, Color(0.06f, 0.12f, 0.08f, 0.82f))
        // Radar pitch outline
        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.rect(radarX + 8f, radarY + 8f, radarW - 16f, radarH - 16f)
        shapes.rect(radarX + radarW / 2f - 1f, radarY + 8f, 2f, radarH - 16f)

        // Radar player dots + ball
        for (e in entities) {
            val nx = ((e.x - fieldLeft) / fieldW).coerceIn(0f, 1f)
            val ny = ((e.y - fieldBottom) / fieldH).coerceIn(0f, 1f)
            val dx = radarX + 12f + nx * (radarW - 24f)
            val dy = radarY + 12f + ny * (radarH - 24f)
            shapes.setColor(if (e.team == 0) Color(0.95f, 0.3f, 0.3f, 1f) else Color(0.35f, 0.75f, 1f, 1f))
            shapes.circle(dx, dy, 2.6f, 8)
        }
        val bnx = ((ballX - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val bny = ((ballY - fieldBottom) / fieldH).coerceIn(0f, 1f)
        shapes.setColor(1f, 1f, 0.3f, 1f)
        shapes.circle(radarX + 12f + bnx * (radarW - 24f), radarY + 12f + bny * (radarH - 24f), 3.2f, 10)

        // Attacking / Defending banner
        val attacking = controlledEntity()?.let { it.x > centerX - 80f } ?: true
        val bannerW = 170f
        val bannerH = 26f
        val bannerX = w / 2f - bannerW / 2f
        val bannerY = radarY - 32f
        roundedRect(shapes, bannerX, bannerY, bannerW, bannerH, 6f,
            if (attacking) Color(0.12f, 0.18f, 0.3f, 0.9f) else Color(0.25f, 0.12f, 0.14f, 0.9f))
        // Red chevrons
        shapes.setColor(0.92f, 0.22f, 0.22f, 1f)
        shapes.triangle(bannerX + 12f, bannerY + 7f, bannerX + 22f, bannerY + 13f, bannerX + 22f, bannerY + 3f)
        shapes.triangle(bannerX + 22f, bannerY + 19f, bannerX + 32f, bannerY + 13f, bannerX + 32f, bannerY + 3f)
        shapes.triangle(bannerX + bannerW - 12f, bannerY + 7f, bannerX + bannerW - 22f, bannerY + 13f, bannerX + bannerW - 22f, bannerY + 3f)
        shapes.triangle(bannerX + bannerW - 22f, bannerY + 19f, bannerX + bannerW - 32f, bannerY + 13f, bannerX + bannerW - 32f, bannerY + 3f)

        shapes.end()
    }

    private fun drawHudText(w: Float, h: Float) {
        // Top scoreboard
        val barH = 44f
        val barY = h - barH - 14f
        val barW = 420f
        val barX = w / 2f - barW / 2f

        drawCentered("R+", boostRect.x + boostRect.width / 2f, boostRect.y + boostRect.height / 2f, 0.95f, Color.WHITE)

        drawCentered(homeTeam.short, barX + 24f, barY + barH / 2f, 0.72f, Color.WHITE)
        drawCentered(awayTeam.short, barX + barW - 24f, barY + barH / 2f, 0.72f, Color.WHITE)
        drawCentered("$playerScore - $opponentScore", barX + 210f, barY + barH / 2f, 1.45f, Color(0.08f, 0.1f, 0.15f, 1f))

        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)
        drawCentered(timeText, barX + barW + 58f, barY + barH / 2f, 1.15f, Color.WHITE)

        // Action labels
        drawCentered("HARD KICK", btnAX, btnAY + 22f, 0.62f, Color(0.95f, 0.98f, 1f, 0.95f))
        drawCentered("A", btnAX, btnAY - 10f, 1.7f, Color(0.9f, 0.94f, 1f, 0.95f))

        drawCentered("LOW KICK", btnBX, btnBY + 18f, 0.58f, Color(0.95f, 0.98f, 1f, 0.95f))
        drawCentered("B", btnBX, btnBY - 9f, 1.45f, Color(0.9f, 0.94f, 1f, 0.95f))

        drawCentered("LOFTED KICK", btnCX, btnCY + 18f, 0.52f, Color(0.95f, 0.98f, 1f, 0.95f))
        drawCentered("C", btnCX, btnCY - 9f, 1.45f, Color(0.9f, 0.94f, 1f, 0.95f))

        // Attacking / Defending text
        val attacking = controlledEntity()?.let { it.x > centerX - 80f } ?: true
        val bannerY = 58f - 32f
        drawCentered(if (attacking) "ATTACKING" else "DEFENDING", w / 2f, bannerY + 13f, 0.85f, Color.WHITE)
    }

    // ==================== MAIN RENDER ====================

    override fun render(delta: Float) {
        recomputeField()
        if (!initialized) {
            setupEntities()
            resetPositions()
            initialized = true
        }
        update(delta)

        Gdx.gl.glClearColor(0.05f, 0.28f, 0.07f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // 1) Pitch + stadium shapes
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        drawPitch(game.shapes, w, h)
        game.shapes.end()

        // 2) Pitch lines
        game.shapes.projectionMatrix = proj
        drawPitchLines(game.shapes)

        // 3) Goals
        game.shapes.projectionMatrix = proj
        drawGoals(game.shapes)

        // 4) Players sorted by world Y (far/top first, near/bottom last for painter's depth)
        val controlled = controlledEntity()
        val sorted = entities.sortedBy { it.y }
        for (e in sorted) {
            val jersey = if (e.team == 0) homeColor else awayColor
            val shorts = if (e.team == 0) homeShorts else awayShorts
            val skin = if (e.team == 0) homeSkin else awaySkin
            game.shapes.projectionMatrix = proj
            drawFootballer(game.shapes, e, jersey, shorts, skin, e === controlled && !gameOver)
        }

        // 5) Ball
        game.shapes.projectionMatrix = proj
        drawBall(game.shapes)

        // 6) HUD shapes
        drawHudShapes(game.shapes, proj, w, h)

        // 7) Batch text: shirt numbers, player name tag, HUD text, goal banner
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Shirt numbers above players (small, scaled by depth)
        for (e in entities) {
            project(e.x, e.y, pTmp)
            val s = pTmp[2]
            val numY = pTmp[1] + 26f * s
            drawCentered("${e.number}", pTmp[0], numY, 0.55f * s, Color(1f, 1f, 1f, 0.9f))
        }

        // Controlled player surname tag
        if (controlled != null && !gameOver) {
            project(controlled.x, controlled.y, pTmp)
            val s = pTmp[2]
            val surname = controlled.name.trim().split(" ").lastOrNull()?.uppercase() ?: controlled.name
            drawCentered(surname, pTmp[0], pTmp[1] + 66f * s, 0.62f, Color(1f, 1f, 0.85f, 0.95f))
        }

        // HUD text
        drawHudText(w, h)

        // GOAL banner
        if (resetTimer > 0f) {
            drawCentered("GOAL!", w / 2f, h / 2f + 40f, 3.2f, Color(1f, 0.9f, 0.2f, 1f))
        }

        // PAUSED overlay
        if (paused) {
            pauseResumeRect.set(w / 2f - 160f, h / 2f + 10f, 320f, 56f)
            pauseExitRect.set(w / 2f - 160f, h / 2f - 70f, 320f, 56f)
        }

        game.batch.end()

        // Paused / GameOver overlay shapes + text (separate passes)
        if (paused) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.72f)
            game.shapes.rect(0f, 0f, w, h)
            roundedRect(game.shapes, pauseResumeRect.x, pauseResumeRect.y, pauseResumeRect.width, pauseResumeRect.height, 12f, Color(0.2f, 0.7f, 0.3f, 1f))
            roundedRect(game.shapes, pauseExitRect.x, pauseExitRect.y, pauseExitRect.width, pauseExitRect.height, 12f, Color(0.55f, 0.2f, 0.2f, 1f))
            game.shapes.end()

            game.batch.begin()
            drawCentered("PAUSED", w / 2f, h / 2f + 130f, 2.6f, Color.WHITE)
            drawCentered("RESUME", pauseResumeRect.x + pauseResumeRect.width / 2f, pauseResumeRect.y + pauseResumeRect.height / 2f, 1.3f, Color.WHITE)
            drawCentered("EXIT TO MENU", pauseExitRect.x + pauseExitRect.width / 2f, pauseExitRect.y + pauseExitRect.height / 2f, 1.2f, Color.WHITE)
            game.batch.end()
        }

        if (gameOver) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.78f)
            game.shapes.rect(0f, 0f, w, h)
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
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 110f)
            game.font.data.setScale(2.2f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 30f)
            game.font.data.setScale(1.6f)
            layout.setText(game.font, "TAP TO CONTINUE")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f - 90f)
            game.batch.end()
        }
    }

    // ==================== HELPERS ====================

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h)
        shapes.rect(x, y + rr, rr, h - rr * 2f)
        shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16)
        shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16)
        shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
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
