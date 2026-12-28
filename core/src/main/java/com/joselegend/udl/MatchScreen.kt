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

    private var shootBtnX = 0f; private var shootBtnY = 0f
    private var shootBtnR = 85f
    private var passBtnX = 0f; private var passBtnY = 0f
    private var passBtnR = 65f
    private var switchBtnX = 0f; private var switchBtnY = 0f
    private var switchBtnR = 55f

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var totalSeconds = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false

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
            entities.add(Entity(0, 0f, 0f, 1f, 0f, pos.role, pos.x, pos.y, p.number, p.name))
        }
        awayFormation.positions.forEachIndexed { i, pos ->
            val p = awayOrdered.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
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
        movePointer = -1
        manualIndex = -1
        manualTimer = 0f
    }

    override fun show() {
        totalSeconds = game.settings.matchSeconds.toFloat()
        timeLeft = totalSeconds
        playerScore = 0; opponentScore = 0
        gameOver = false; resetTimer = 0f
        shootCharging = false; shootCharge = 0f; shootPointer = -1
        manualIndex = -1; manualTimer = 0f
        touchActive = false; movePointer = -1
        goals.clear()
        homeShots = 0; awayShots = 0
        homePossessionTime = 0f; awayPossessionTime = 0f
        lastKickerName = ""; lastKickerTeam = 0
        initialized = false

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
                    doShoot(shootCharge); shootCharging = false; shootPointer = -1; shootCharge = 0f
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
            moveToward(e, gkX, gkY, speed * 1.1f, delta); return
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

    private fun doShoot(charge: Float) {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val goalX = fieldRight; val goalY = centerY
        val dx = goalX - controlled.x; val dy = goalY - controlled.y
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val effectiveCharge = if (charge < 0.15f) 0.4f else charge
        val power = kickPower * (0.6f + effectiveCharge * 0.8f)
        ballVX = dx / d * power; ballVY = dy / d * power
        homeShots++
        lastKickerName = controlled.name
        lastKickerTeam = 0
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
        val aiSpeedMul = game.settings.difficulty.aiSpeedMul

        for (e in entities) {
            when {
                e === controlled && touchActive -> moveToward(e, touchX, touchY, playerSpeed, delta)
                e === controlled -> moveToward(e, ballX, ballY, playerSpeed * 0.75f, delta)
                e === homeNear -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul, delta)
                e === awayNear -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul * 1.05f, delta)
                else -> updateFormationAI(e, delta)
            }
            clampEntity(e)
        }

        ballX += ballVX * delta; ballY += ballVY * delta
        ballVX *= friction; ballVY *= friction
        if (ballVX * ballVX + ballVY * ballVY < 100f) { ballVX = 0f; ballVY = 0f }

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
            ballX = fieldRight + ballR; ballVX = 0f; ballVY = 0f; resetTimer = 1f; return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Opponent" }, 1, minute))
            ballX = fieldLeft - ballR; ballVX = 0f; ballVY = 0f; resetTimer = 1f; return
        }

        for (e in entities) {
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f) {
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
        if (ballSpeed < kickThreshold) {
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

    private fun drawPerson(e: Entity, jersey: Color, skin: Color) {
        val cx = e.x
        val cy = e.y
        val r = e.radius
        val n = max(1f, sqrt(e.faceX * e.faceX + e.faceY * e.faceY))
        val ux = e.faceX / n
        val uy = e.faceY / n
        val px = -uy
        val py = ux

        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // shadow
        game.shapes.setColor(0f, 0f, 0f, 0.30f)
        game.shapes.circle(cx + 2f, cy - r * 0.30f, r * 1.15f, 16)

        // legs
        game.shapes.setColor(0.15f, 0.17f, 0.22f, 1f)
        game.shapes.rectLine(
            cx - ux * r * 0.9f + px * r * 0.35f, cy - uy * r * 0.9f + py * r * 0.35f,
            cx - ux * r * 1.35f + px * r * 0.35f, cy - uy * r * 1.35f + py * r * 0.35f,
            r * 0.28f
        )
        game.shapes.rectLine(
            cx - ux * r * 0.9f - px * r * 0.35f, cy - uy * r * 0.9f - py * r * 0.35f,
            cx - ux * r * 1.35f - px * r * 0.35f, cy - uy * r * 1.35f - py * r * 0.35f,
            r * 0.28f
        )

        // shoulders / jersey
        game.shapes.setColor(jersey)
        game.shapes.circle(cx, cy, r * 0.95f, 20)
        game.shapes.circle(cx + px * r * 0.55f, cy + py * r * 0.55f, r * 0.65f, 16)
        game.shapes.circle(cx - px * r * 0.55f, cy - py * r * 0.55f, r * 0.65f, 16)

        // darker back of shirt
        game.shapes.setColor(jersey.r * 0.7f, jersey.g * 0.7f, jersey.b * 0.7f, 1f)
        game.shapes.circle(cx - ux * r * 0.35f, cy - uy * r * 0.35f, r * 0.45f, 14)

        // sleeves
        game.shapes.setColor(jersey.r * 0.85f, jersey.g * 0.85f, jersey.b * 0.85f, 1f)
        game.shapes.circle(cx + px * r * 0.95f + ux * r * 0.15f, cy + py * r * 0.95f + uy * r * 0.15f, r * 0.30f, 12)
        game.shapes.circle(cx - px * r * 0.95f + ux * r * 0.15f, cy - py * r * 0.95f + uy * r * 0.15f, r * 0.30f, 12)

        // head
        game.shapes.setColor(skin)
        game.shapes.circle(cx + ux * r * 0.25f, cy + uy * r * 0.25f, r * 0.50f, 16)

        // hair
        game.shapes.setColor(hair)
        game.shapes.circle(cx, cy, r * 0.42f, 14)

        // facing arrow
        game.shapes.setColor(1f, 1f, 1f, 0.9f)
        val baseX = cx + ux * r * 0.8f
        val baseY = cy + uy * r * 0.8f
        val tipX = cx + ux * r * 1.25f
        val tipY = cy + uy * r * 1.25f
        game.shapes.triangle(
            baseX + px * r * 0.22f, baseY + py * r * 0.22f,
            baseX - px * r * 0.22f, baseY - py * r * 0.22f,
            tipX, tipY
        )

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

    private fun drawControls(proj: Matrix4) {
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
            val r = 0.2f + 0.8f * shootCharge
            val g = 0.9f - 0.7f * shootCharge
            game.shapes.setColor(r, g, 0.2f, 1f)
            game.shapes.rect(barX, barY, barW * shootCharge, barH)
            game.shapes.end()
        }
    }

    override fun render(delta: Float) {
        recomputeField()
        if (!initialized) { setupEntities(); resetPositions(); initialized = true }
        update(delta)

        Gdx.gl.glClearColor(0.05f, 0.35f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined

        // Pitch
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.1f, 0.5f, 0.1f, 1f)
        game.shapes.rect(0f, 0f, viewport.worldWidth, viewport.worldHeight)
        game.shapes.setColor(0.08f, 0.45f, 0.08f, 1f)
        val stripes = 14
        val sw = viewport.worldWidth / stripes
        for (i in 0 until stripes step 2) game.shapes.rect(sw * i, 0f, sw, viewport.worldHeight)
        game.shapes.end()

        // Pitch lines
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

        // Goal nets
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(1f, 1f, 1f, 0.3f)
        game.shapes.rect(fieldLeft - 30f, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.rect(fieldRight, goalBottom, 30f, goalTop - goalBottom)
        game.shapes.end()

        // Posts
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(Color.WHITE)
        val postS = 10f
        game.shapes.rect(fieldLeft - postS, goalBottom - postS / 2f, postS, postS)
        game.shapes.rect(fieldLeft - postS, goalTop - postS / 2f, postS, postS)
        game.shapes.rect(fieldRight, goalBottom - postS / 2f, postS, postS)
        game.shapes.rect(fieldRight, goalTop - postS / 2f, postS, postS)
        game.shapes.end()

        // Players
        for (e in entities) {
            if (e.team == 0) drawPerson(e, homeColor, homeSkin)
            else drawPerson(e, awayColor, awaySkin)
        }

        // Controlled highlight ring
        val controlled = controlledEntity()
        if (controlled != null && !gameOver) {
            game.shapes.begin(ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(1f, 1f, 0f, 1f)
            game.shapes.circle(controlled.x, controlled.y, controlled.radius + 10f, 32)
            game.shapes.end()
        }

        drawBall(ballX, ballY, ballR)

        // Floating name tag above controlled player
        if (controlled != null && !gameOver) {
            val tagW = 92f
            val tagH = 22f
            val tx = controlled.x - tagW / 2f
            val ty = controlled.y + controlled.radius + 16f

            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.65f)
            game.shapes.rect(tx, ty, tagW, tagH)
            game.shapes.setColor(homeColor.r, homeColor.g, homeColor.b, 1f)
            game.shapes.rect(tx, ty, 4f, tagH)
            game.shapes.end()

            game.batch.projectionMatrix = proj
            game.batch.begin()
            game.font.data.setScale(0.75f)
            game.font.color = Color.WHITE
            val surname = controlled.name.trim().split(" ").lastOrNull()?.uppercase() ?: controlled.name
            layout.setText(game.font, surname)
            game.font.draw(game.batch, layout, controlled.x - layout.width / 2f + 2f, ty + 15f)
            game.batch.end()
        }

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

        drawControls(proj)

        if (gameOver) {
            game.shapes.projectionMatrix = proj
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

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true); recomputeField() }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
