package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import com.badlogic.gdx.utils.viewport.FitViewport
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class MatchPlayer(
    val info: PlayerInfo,
    val isHome: Boolean,
    val role: Role,
    var homeX: Float,
    var homeY: Float
) {
    var x: Float = homeX
    var y: Float = homeY
    var faceX: Float = if (isHome) 1f else -1f
    var faceY: Float = 0f
    var stamina: Float = 1f
    var yellowCards: Int = 0
    var sentOff: Boolean = false
    var slideTimer: Float = 0f
    var touchCooldown: Float = 0f
    var activeUser: Boolean = false
    val isGK: Boolean get() = role == Role.GK
    val radius: Float get() = if (isGK) 14.5f else 13.5f
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val worldCamera = OrthographicCamera()
    private val worldViewport = ExtendViewport(1280f, 720f, worldCamera)
    private val hudViewport = FitViewport(1280f, 720f, game.hudCamera)
    private val tmp = Vector3()
    private val hudTmp = Vector3()

    // Pitch dimensions in world coordinates
    private val PL = 55f
    private val PR = 1225f
    private val PB = 62f
    private val PT = 642f
    private val MID_X = 640f
    private val MID_Y = 352f
    private val GOAL_HALF = 86f
    private val GOAL_TOP = MID_Y + GOAL_HALF
    private val GOAL_BOT = MID_Y - GOAL_HALF
    private val GOAL_DEPTH = 34f

    // Teams
    private val homeTeam: TeamInfo = game.save.currentTeam()
    private val awayTeam: TeamInfo = game.matchOpponent

    private val homePlayers = mutableListOf<MatchPlayer>()
    private val awayPlayers = mutableListOf<MatchPlayer>()
    private val allPlayers = mutableListOf<MatchPlayer>()

    // Ball
    private var ballX = MID_X
    private var ballY = MID_Y
    private var ballVX = 0f
    private var ballVY = 0f
    private val ballR = 8f
    private var ballOwner: MatchPlayer? = null
    private var lastTouch: MatchPlayer? = null

    // Officials
    private var refX = 500f
    private var refY = 450f
    private var lineTopX = 640f
    private var lineBotX = 640f
    private var flagTop = false
    private var flagBot = false

    // Match state
    private var state = MatchState.KICKOFF
    private var stateTimer = 1.2f
    private var message = "KICK OFF!"
    private var messageTimer = 1.5f
    private var half = 1
    private var halfTimeLeft = game.save.halfLengthSeconds
    private val halfLength = game.save.halfLengthSeconds
    private var scoreHome = 0
    private var scoreAway = 0
    private var posHomeTime = 0f
    private var posAwayTime = 0f
    private var shotsHome = 0
    private var shotsAway = 0
    private var cardsHome = 0
    private var cardsAway = 0
    private var kickoffHome = true
    private var setPieceX = MID_X
    private var setPieceY = MID_Y
    private var setPieceHomeTeam = true
    private var activePlayer: MatchPlayer? = null
    private var userSwitchCooldown = 0f

    // Offside
    private var offsidePending = false
    private var offsideLineX = MID_X
    private var offsideTeamHome = true
    private var offsideReceiver: MatchPlayer? = null

    // Controls (HUD coords)
    private var joyTouchId = -1
    private var joyDX = 0f
    private var joyDY = 0f
    private var sprintHeld = false
    private var passPressed = false
    private var shootPressed = false
    private var slidePressed = false

    private val stadium = GameDatabase.stadiums[game.save.stadiumIndex % GameDatabase.stadiums.size]
    private val ballStyle = GameDatabase.balls[game.save.ballIndex % GameDatabase.balls.size]
    private var liveCameraMode = game.save.cameraMode
    private var dynamicZoom = 1.15f

    private fun inHud(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float): Boolean =
        px >= x && px <= x + w && py >= y && py <= y + h

    override fun show() {
        setupTeams()
        resetForKickoff(true)
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                hudTmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                hudViewport.unproject(hudTmp)
                val hx = hudTmp.x
                val hy = hudTmp.y

                if (state == MatchState.HALFTIME) {
                    half = 2
                    state = MatchState.KICKOFF
                    stateTimer = 1.2f
                    resetForKickoff(false)
                    return true
                }
                if (state == MatchState.FULLTIME) {
                    game.setScreen(MainMenuScreen(game))
                    return true
                }

                // Right-side action buttons
                if (inHud(hx, hy, 1110f, 95f, 135f, 85f)) { shootPressed = true; return true }
                if (inHud(hx, hy, 940f, 95f, 135f, 85f)) { passPressed = true; return true }
                if (inHud(hx, hy, 1110f, 15f, 135f, 70f)) { sprintHeld = true; return true }
                if (inHud(hx, hy, 940f, 15f, 135f, 70f)) { slidePressed = true; return true }
                if (inHud(hx, hy, 25f, 655f, 150f, 46f)) {
                    val modes = CameraMode.entries
                    liveCameraMode = modes[(liveCameraMode.ordinal + 1) % modes.size]
                    return true
                }
                if (inHud(hx, hy, 1180f, 665f, 80f, 40f)) {
                    game.setScreen(MainMenuScreen(game))
                    return true
                }

                // Left virtual joystick
                if (hx < 620f) {
                    joyTouchId = pointer
                    joyDX = (hx - 170f) / 70f
                    joyDY = (hy - 130f) / 70f
                    normalizeJoy()
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                if (pointer == joyTouchId) {
                    hudTmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                    hudViewport.unproject(hudTmp)
                    joyDX = (hudTmp.x - 170f) / 70f
                    joyDY = (hudTmp.y - 130f) / 70f
                    normalizeJoy()
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer == joyTouchId) {
                    joyTouchId = -1
                    joyDX = 0f; joyDY = 0f
                }
                sprintHeld = false
                return true
            }
        }
    }

    private fun normalizeJoy() {
        val len = sqrt(joyDX * joyDX + joyDY * joyDY)
        if (len > 1f) {
            joyDX /= len
            joyDY /= len
        }
    }

    private fun setupTeams() {
        homePlayers.clear()
        awayPlayers.clear()
        allPlayers.clear()

        val homeXI = GameDatabase.buildStartingXI(game.save.currentSquad(), game.save.formation)
        val awayXI = GameDatabase.buildStartingXI(awayTeam.players, awayTeam.formation)
        val homePos = GameDatabase.formationHomePositions(game.save.formation, true)
        val awayPos = GameDatabase.formationHomePositions(awayTeam.formation, false)

        homeXI.forEachIndexed { i, (pl, role) ->
            val pos = homePos.getOrElse(i) { Pair(0.5f, 0.5f) }
            val hx = PL + pos.first * (PR - PL)
            val hy = PB + pos.second * (PT - PB)
            val mp = MatchPlayer(pl, true, role, hx, hy)
            homePlayers.add(mp)
            allPlayers.add(mp)
        }
        awayXI.forEachIndexed { i, (pl, role) ->
            val pos = awayPos.getOrElse(i) { Pair(0.5f, 0.5f) }
            val hx = PL + pos.first * (PR - PL)
            val hy = PB + pos.second * (PT - PB)
            val mp = MatchPlayer(pl, false, role, hx, hy)
            awayPlayers.add(mp)
            allPlayers.add(mp)
        }
    }

    private fun resetForKickoff(homeStarts: Boolean) {
        kickoffHome = homeStarts
        ballOwner = null
        ballVX = 0f; ballVY = 0f
        ballX = MID_X; ballY = MID_Y
        lastTouch = null
        offsidePending = false
        flagTop = false; flagBot = false

        for (p in allPlayers) {
            if (p.sentOff) continue
            p.x = p.homeX
            p.y = p.homeY
            p.slideTimer = 0f
            p.faceX = if (p.isHome) 1f else -1f
            p.faceY = 0f
        }
        // Put one forward at center for kickoff
        val kicker = (if (homeStarts) homePlayers else awayPlayers).firstOrNull { it.role == Role.FWD && !it.sentOff }
        if (kicker != null) {
            kicker.x = MID_X + (if (homeStarts) -18f else 18f)
            kicker.y = MID_Y
            ballOwner = kicker
            ballX = kicker.x + (if (homeStarts) 14f else -14f)
            ballY = MID_Y
        }
        activePlayer = homePlayers.firstOrNull { !it.sentOff && it.role != Role.GK }
        state = MatchState.KICKOFF
        stateTimer = 1.1f
        message = "KICK OFF!"
        messageTimer = 1.4f
    }

    private fun pickActiveUserPlayer() {
        if (ballOwner != null && ballOwner!!.isHome) {
            activePlayer = ballOwner
            return
        }
        val candidate = homePlayers
            .filter { !it.sentOff && !it.isGK }
            .minByOrNull { dist2(it.x, it.y, ballX, ballY) }
        if (candidate != null) activePlayer = candidate
    }

    private fun giveBallTo(owner: MatchPlayer?) {
        ballOwner = owner
        if (owner != null) {
            lastTouch = owner
            ballVX = 0f; ballVY = 0f
        }
    }

    private fun nearestOpponentTo(p: MatchPlayer): MatchPlayer? {
        val list = if (p.isHome) awayPlayers else homePlayers
        return list.filter { !it.sentOff }.minByOrNull { dist2(it.x, it.y, p.x, p.y) }
    }

    private fun update(delta: Float) {
        if (messageTimer > 0f) messageTimer -= delta
        if (userSwitchCooldown > 0f) userSwitchCooldown -= delta
        if (state == MatchState.FULLTIME || state == MatchState.HALFTIME) {
            sprintHeld = false
            passPressed = false; shootPressed = false; slidePressed = false
            return
        }

        // Clock
        if (state == MatchState.PLAY || state == MatchState.THROW_IN || state == MatchState.CORNER ||
            state == MatchState.GOAL_KICK || state == MatchState.FREE_KICK || state == MatchState.PENALTY) {
            halfTimeLeft -= delta
            if (halfTimeLeft <= 0f) {
                halfTimeLeft = 0f
                if (half == 1) {
                    state = MatchState.HALFTIME
                    message = "HALF TIME"
                    return
                } else {
                    state = MatchState.FULLTIME
                    finishMatch()
                    return
                }
            }
        }

        if (state == MatchState.KICKOFF) {
            stateTimer -= delta
            if (stateTimer <= 0f) {
                state = MatchState.PLAY
                message = ""
                // First touch by kicker
                val k = ballOwner
                if (k != null) {
                    val tx = if (k.isHome) k.x + 140f else k.x - 140f
                    val passTarget = nearestTeammateAhead(k, tx)
                    if (passTarget != null) performPass(k, passTarget)
                }
            }
            return
        }

        if (state != MatchState.PLAY) {
            updateSetPiece(delta)
            return
        }

        // Possession stat
        if (ballOwner?.isHome == true) posHomeTime += delta else posAwayTime += delta

        // Active user selection
        if (ballOwner?.isHome == true) activePlayer = ballOwner
        else if (userSwitchCooldown <= 0f) pickActiveUserPlayer()

        for (p in allPlayers) {
            if (p.sentOff) continue
            if (p.touchCooldown > 0f) p.touchCooldown -= delta
            if (p.slideTimer > 0f) p.slideTimer -= delta
            if (p.stamina < 1f) p.stamina = min(1f, p.stamina + delta * 0.05f)
        }

        // User active player movement
        val ap = activePlayer
        if (ap != null && !ap.sentOff) {
            val speedMul = if (sprintHeld && ap.stamina > 0.15f) {
                ap.stamina -= delta * 0.25f
                1.28f
            } else 1.0f
            val spd = (ap.info.pace * 2.8f) * speedMul
            if (joyDX != 0f || joyDY != 0f) {
                ap.x += joyDX * spd * delta
                ap.y += joyDY * spd * delta
                ap.faceX = joyDX
                ap.faceY = joyDY
            }
            // Action buttons
            if (passPressed) {
                passPressed = false
                if (ballOwner === ap) {
                    val target = bestPassTarget(ap)
                    if (target != null) performPass(ap, target)
                } else {
                    // switch to nearest teammate toward joystick
                    userSwitchCooldown = 0.8f
                    pickActiveUserPlayer()
                }
            }
            if (shootPressed) {
                shootPressed = false
                if (ballOwner === ap) {
                    performShot(ap)
                }
            }
            if (slidePressed) {
                slidePressed = false
                if (ap.slideTimer <= 0f) {
                    ap.slideTimer = 0.34f
                    ap.x += ap.faceX * 45f
                    ap.y += ap.faceY * 45f
                }
            }
        } else {
            passPressed = false; shootPressed = false; slidePressed = false
        }

        // AI movement & decisions for all other players
        for (p in allPlayers) {
            if (p.sentOff) continue
            if (p === activePlayer) continue
            updateAIPlayer(p, delta)
        }

        // Sliding lunge movement
        for (p in allPlayers) {
            if (p.sentOff || p.slideTimer <= 0f) continue
            p.x += p.faceX * 340f * delta
            p.y += p.faceY * 340f * delta
        }

        // Clamp players to pitch
        for (p in allPlayers) {
            if (p.sentOff) continue
            p.x = clamp(p.x, PL + p.radius, PR - p.radius)
            p.y = clamp(p.y, PB + p.radius, PT - p.radius)
        }

        // Player-player separation
        for (i in allPlayers.indices) {
            val a = allPlayers[i]
            if (a.sentOff) continue
            for (j in i + 1 until allPlayers.size) {
                val b = allPlayers[j]
                if (b.sentOff) continue
                val d = dist2(a.x, a.y, b.x, b.y)
                val minD = a.radius + b.radius
                if (d > 0.1f && d < minD) {
                    val push = (minD - d) * 0.5f
                    val nx = (a.x - b.x) / d
                    val ny = (a.y - b.y) / d
                    a.x += nx * push; a.y += ny * push
                    b.x -= nx * push; b.y -= ny * push
                }
            }
        }

        // Ball physics & possession
        updateBall(delta)

        // Offside check when receiver touches ball
        if (offsidePending && lastTouch != null && offsideReceiver != null) {
            val rec = offsideReceiver!!
            if (!rec.sentOff && dist2(rec.x, rec.y, ballX, ballY) < rec.radius + ballR + 4f) {
                if (rec.isHome == offsideTeamHome) {
                    callOffside(rec)
                    return
                }
            }
        }

        // Referee & linesmen
        refX += (clamp(ballX + 45f, PL + 30f, PR - 30f) - refX) * min(1f, delta * 3.5f)
        refY += (clamp(ballY - 35f, PB + 30f, PT - 30f) - refY) * min(1f, delta * 3.5f)
        lineTopX += (clamp(ballX, PL + 20f, PR - 20f) - lineTopX) * min(1f, delta * 4f)
        lineBotX = lineTopX
    }

    private fun updateAIPlayer(p: MatchPlayer, delta: Float) {
        if (p.isGK) {
            updateGoalkeeper(p, delta)
            return
        }

        val teamHasBall = ballOwner?.isHome == p.isHome
        var targetX = p.homeX
        var targetY = p.homeY

        if (teamHasBall && ballOwner === p) {
            // Dribble toward opponent goal, avoid nearest opponent
            val goalX = if (p.isHome) PR - 20f else PL + 20f
            val goalY = MID_Y
            var tx = goalX
            var ty = goalY
            val opp = nearestOpponentTo(p)
            if (opp != null && dist2(p.x, p.y, opp.x, opp.y) < 85f) {
                ty += if (p.y >= opp.y) 90f else -90f
            }
            val dx = tx - p.x
            val dy = ty - p.y
            val d = max(sqrt(dx * dx + dy * dy), 1f)
            val spd = p.info.pace * 2.5f
            p.x += dx / d * spd * delta
            p.y += dy / d * spd * delta
            p.faceX = dx / d; p.faceY = dy / d
            ballX = p.x + p.faceX * (p.radius + ballR + 2f)
            ballY = p.y + p.faceY * (p.radius + ballR + 2f)

            // AI shoot or pass
            val distGoal = dist2(p.x, p.y, goalX, goalY)
            val oppDist = opp?.let { dist2(p.x, p.y, it.x, it.y) } ?: 999f
            if (distGoal < 330f && (oppDist > 40f || distGoal < 190f)) {
                performShot(p)
            } else if (oppDist < 42f) {
                val mate = bestPassTarget(p)
                if (mate != null) performPass(p, mate)
            }
        } else if (teamHasBall) {
            // Off-ball attacking movement: push forward & support
            val push = if (p.isHome) 170f else -170f
            val yShift = ((ballY - MID_Y) * 0.35f)
            targetX = p.homeX + push * (if (p.role == Role.FWD) 0.65f else 0.42f)
            targetY = p.homeY + yShift
            moveToward(p, targetX, targetY, delta, 0.92f)
        } else {
            // Defending or chasing loose ball
            val isClosest = (if (p.isHome) homePlayers else awayPlayers)
                .filter { !it.sentOff && !it.isGK }
                .minByOrNull { dist2(it.x, it.y, ballX, ballY) } === p

            if (ballOwner == null && isClosest) {
                moveToward(p, ballX, ballY, delta, 1.08f)
            } else if (isClosest) {
                moveToward(p, ballX, ballY, delta, 1.02f)
            } else {
                // Defensive formation shift + mark
                val goalX = if (p.isHome) PL else PR
                val shift = if (p.isHome) -60f else 60f
                targetX = p.homeX + shift
                targetY = p.homeY + ((ballY - MID_Y) * 0.28f)
                // Keep between ball and goal
                targetX = if (p.isHome) min(targetX, ballX - 20f) else max(targetX, ballX + 20f)
                moveToward(p, targetX, targetY, delta, 0.95f)
            }
        }
    }

    private fun updateGoalkeeper(gk: MatchPlayer, delta: Float) {
        val goalX = if (gk.isHome) PL + 20f else PR - 20f
        val ty = clamp(ballY, GOAL_BOT + 14f, GOAL_TOP - 14f)
        var tx = goalX

        // Rush out slightly if ball in penalty area
        val inBox = if (gk.isHome) ballX < PL + 150f else ballX > PR - 150f
        if (inBox) {
            tx = if (gk.isHome) clamp(ballX - 15f, PL + 16f, PL + 70f)
            else clamp(ballX + 15f, PR - 70f, PR - 16f)
        }
        moveToward(gk, tx, ty, delta, 0.95f)

        if (dist2(gk.x, gk.y, ballX, ballY) < gk.radius + ballR + 6f) {
            if (ballOwner == null || ballOwner?.isHome != gk.isHome) {
                giveBallTo(gk)
                message = "GOALKEEPER SAVE!"
                messageTimer = 1.1f
                // GK quickly distributes
                val mate = nearestTeammateAhead(gk, if (gk.isHome) MID_X else MID_X)
                if (mate != null) performPass(gk, mate)
            }
        }
    }

    private fun moveToward(p: MatchPlayer, tx: Float, ty: Float, delta: Float, mul: Float) {
        val dx = tx - p.x
        val dy = ty - p.y
        val d = sqrt(dx * dx + dy * dy)
        if (d > 4f) {
            val spd = p.info.pace * 2.65f * mul * (0.78f + 0.22f * p.stamina)
            val step = min(spd * delta, d)
            p.x += dx / d * step
            p.y += dy / d * step
            p.faceX = dx / d; p.faceY = dy / d
        }
    }

    private fun updateBall(delta: Float) {
        // Ball possession pickup by nearby players
        if (ballOwner == null) {
            var best: MatchPlayer? = null
            var bestD = 9999f
            for (p in allPlayers) {
                if (p.sentOff || p.touchCooldown > 0f) continue
                if (p.isGK) continue // GK handled separately
                val d = dist2(p.x, p.y, ballX, ballY)
                if (d < p.radius + ballR + 5f && d < bestD) {
                    best = p
                    bestD = d
                }
            }
            if (best != null) {
                giveBallTo(best)
                if (best.isHome && best !== activePlayer) {
                    activePlayer = best
                }
            }
        } else {
            val owner = ballOwner!!
            if (owner.sentOff) {
                ballOwner = null
            } else if (owner !== activePlayer && !owner.isGK) {
                // AI owner keeps ball ahead
                ballX = owner.x + owner.faceX * (owner.radius + ballR + 1f)
                ballY = owner.y + owner.faceY * (owner.radius + ballR + 1f)
            } else {
                // User dribble
                val pushX = if (joyDX != 0f || joyDY != 0f) joyDX else owner.faceX
                val pushY = if (joyDX != 0f || joyDY != 0f) joyDY else owner.faceY
                val len = max(1f, sqrt(pushX * pushX + pushY * pushY))
                ballX = owner.x + (pushX / len) * (owner.radius + ballR + 1f)
                ballY = owner.y + (pushY / len) * (owner.radius + ballR + 1f)
            }
        }

        // Loose ball movement
        if (ballOwner == null) {
            ballX += ballVX * delta
            ballY += ballVY * delta
            ballVX *= 0.982f
            ballVY *= 0.982f
            if (ballVX * ballVX + ballVY * ballVY < 60f) {
                ballVX = 0f; ballVY = 0f
            }

            // Slide tackle contact
            checkSlideTackles()

            // Out of bounds top/bottom -> throw-in
            if (ballY + ballR > PT) {
                val teamHomeThrow = lastTouch?.isHome != true
                startSetPiece(MatchState.THROW_IN, clamp(ballX, PL + 30f, PR - 30f), PT - 12f, teamHomeThrow, "THROW IN")
                flagTop = true
                return
            }
            if (ballY - ballR < PB) {
                val teamHomeThrow = lastTouch?.isHome != true
                startSetPiece(MatchState.THROW_IN, clamp(ballX, PL + 30f, PR - 30f), PB + 12f, teamHomeThrow, "THROW IN")
                flagBot = true
                return
            }

            val inGoalMouth = ballY in GOAL_BOT..GOAL_TOP
            // Goals
            if (ballX + ballR >= PR && inGoalMouth) {
                scoreHome++
                shotsHome++
                message = "GOAL ${homeTeam.shortName}!"
                messageTimer = 2f
                state = MatchState.KICKOFF
                stateTimer = 1.6f
                game.save.goalsFor++
                resetForKickoff(false)
                return
            }
            if (ballX - ballR <= PL && inGoalMouth) {
                scoreAway++
                shotsAway++
                message = "GOAL ${awayTeam.shortName}!"
                messageTimer = 2f
                state = MatchState.KICKOFF
                stateTimer = 1.6f
                game.save.goalsAgainst++
                resetForKickoff(true)
                return
            }

            // Left/right goal line out
            if (ballX + ballR > PR) {
                if (lastTouch?.isHome == true) {
                    startSetPiece(MatchState.GOAL_KICK, PR - 95f, MID_Y, false, "GOAL KICK")
                } else {
                    startSetPiece(MatchState.CORNER, PR - 25f, if (ballY > MID_Y) PT - 25f else PB + 25f, true, "CORNER")
                }
                return
            }
            if (ballX - ballR < PL) {
                if (lastTouch?.isHome == false) {
                    startSetPiece(MatchState.GOAL_KICK, PL + 95f, MID_Y, true, "GOAL KICK")
                } else {
                    startSetPiece(MatchState.CORNER, PL + 25f, if (ballY > MID_Y) PT - 25f else PB + 25f, false, "CORNER")
                }
                return
            }

            // Post bounce
            if (ballY in GOAL_BOT..GOAL_TOP) {
                if (ballX + ballR > PR && ballY !in GOAL_BOT..GOAL_TOP) ballVX = -ballVX * 0.75f
            }
            // Top/bottom bounce only if not crossing? Actually throw-in handles out of bounds.
        }
    }

    private fun checkSlideTackles() {
        for (p in allPlayers) {
            if (p.sentOff || p.slideTimer <= 0f) continue
            // Did slider win ball?
            if (dist2(p.x, p.y, ballX, ballY) < p.radius + ballR + 6f) {
                if (ballOwner == null) {
                    giveBallTo(p)
                    return
                } else if (ballOwner?.isHome != p.isHome) {
                    ballOwner?.touchCooldown = 0.8f
                    giveBallTo(p)
                    return
                }
            }
            // Did slider hit an opponent without ball? -> Foul!
            val oppList = if (p.isHome) awayPlayers else homePlayers
            for (opp in oppList) {
                if (opp.sentOff || opp === ballOwner) continue
                if (dist2(p.x, p.y, opp.x, opp.y) < p.radius + opp.radius + 2f) {
                    callFoul(p, opp)
                    return
                }
            }
        }
    }

    private fun callFoul(fouler: MatchPlayer, victim: MatchPlayer) {
        val inFoulerBox = if (fouler.isHome) victim.x < PL + 155f else victim.x > PR - 155f
        val cardMsg: String
        val cardNum: Int
        if (inFoulerBox) {
            fouler.yellowCards += 1
            cardNum = fouler.yellowCards
            cardMsg = if (cardNum >= 2) "SECOND YELLOW -> RED CARD!" else "YELLOW CARD & PENALTY!"
            if (cardNum >= 2) {
                fouler.sentOff = true
                if (fouler.isHome) cardsHome++ else cardsAway++
            } else {
                if (fouler.isHome) cardsHome++ else cardsAway++
            }
            startSetPiece(MatchState.PENALTY, if (fouler.isHome) PL + 115f else PR - 115f, MID_Y, victim.isHome, cardMsg)
        } else {
            if (fouler.yellowCards == 0) {
                fouler.yellowCards = 1
                if (fouler.isHome) cardsHome++ else cardsAway++
                cardMsg = "FOUL! YELLOW CARD • FREE KICK"
            } else {
                fouler.sentOff = true
                if (fouler.isHome) cardsHome++ else cardsAway++
                cardMsg = "FOUL! RED CARD • FREE KICK"
            }
            startSetPiece(MatchState.FREE_KICK, clamp(victim.x, PL + 35f, PR - 35f), clamp(victim.y, PB + 35f, PT - 35f), victim.isHome, cardMsg)
        }
    }

    private fun startSetPiece(newState: MatchState, x: Float, y: Float, homeTeam: Boolean, msg: String) {
        state = newState
        setPieceX = x; setPieceY = y
        setPieceHomeTeam = homeTeam
        ballOwner = null
        ballVX = 0f; ballVY = 0f
        ballX = x; ballY = y
        stateTimer = 1.25f
        message = msg
        messageTimer = 1.8f
        val taker = (if (homeTeam) homePlayers else awayPlayers)
            .filter { !it.sentOff && !it.isGK }
            .minByOrNull { dist2(it.x, it.y, x, y) }
        if (taker != null) {
            taker.x = x - (if (homeTeam) 28f else -28f)
            taker.y = y
            taker.faceX = if (homeTeam) 1f else -1f
            taker.faceY = 0f
        }
    }

    private fun updateSetPiece(delta: Float) {
        stateTimer -= delta
        // Keep ball fixed at spot
        ballX = setPieceX; ballY = setPieceY
        if (stateTimer <= 0f) {
            val list = if (setPieceHomeTeam) homePlayers else awayPlayers
            val taker = list.filter { !it.sentOff && !it.isGK }.minByOrNull { dist2(it.x, it.y, setPieceX, setPieceY) }
            state = MatchState.PLAY
            message = ""
            flagTop = false; flagBot = false
            if (taker != null) {
                giveBallTo(taker)
                if (state == MatchState.PENALTY) {
                    // Penalty shot
                    val goalX = if (setPieceHomeTeam) PR else PL
                    val gx = goalX - taker.x
                    val gy = MID_Y - taker.y
                    val d = max(sqrt(gx * gx + gy * gy), 1f)
                    ballOwner = null
                    lastTouch = taker
                    ballVX = gx / d * 820f
                    ballVY = gy / d * 820f
                    if (setPieceHomeTeam) shotsHome++ else shotsAway++
                } else if (state == MatchState.THROW_IN) {
                    val mate = bestPassTarget(taker)
                    if (mate != null) performPass(taker, mate)
                } else {
                    val mate = bestPassTarget(taker)
                    if (mate != null) performPass(taker, mate)
                }
            }
        }
    }

    private fun performPass(passer: MatchPlayer, target: MatchPlayer) {
        if (passer.sentOff || target.sentOff) return
        ballOwner = null
        lastTouch = passer
        passer.touchCooldown = 0.35f
        val leadX = target.x + target.faceX * 28f
        val leadY = target.y + target.faceY * 28f
        val dx = leadX - ballX
        val dy = leadY - ballY
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val power = (480f + passer.info.passing * 3.5f)
        ballVX = dx / d * power
        ballVY = dy / d * power

        // Offside setup
        if (target.isHome == passer.isHome) {
            val oppDef = (if (target.isHome) awayPlayers else homePlayers)
                .filter { !it.sentOff }
                .sortedBy { if (target.isHome) -it.x else it.x }
            val secondLastX = oppDef.getOrNull(1)?.x ?: (if (target.isHome) PR - 150f else PL + 150f)
            val inOppHalf = if (target.isHome) target.x > MID_X else target.x < MID_X
            val beyond = if (target.isHome) target.x > secondLastX + 12f else target.x < secondLastX - 12f
            if (inOppHalf && beyond) {
                offsidePending = true
                offsideLineX = secondLastX
                offsideTeamHome = target.isHome
                offsideReceiver = target
                if (target.isHome) flagTop = true else flagBot = true
            } else {
                offsidePending = false
            }
        }
    }

    private fun performShot(shooter: MatchPlayer) {
        ballOwner = null
        lastTouch = shooter
        shooter.touchCooldown = 0.4f
        val goalX = if (shooter.isHome) PR else PL
        val goalY = MID_Y + (if (joyDY != 0f) joyDY * 48f else (shooter.y - MID_Y) * 0.25f)
        val dx = goalX - ballX
        val dy = clamp(goalY, GOAL_BOT + 20f, GOAL_TOP - 20f) - ballY
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val power = 700f + shooter.info.shooting * 4.2f
        ballVX = dx / d * power
        ballVY = dy / d * power
        if (shooter.isHome) shotsHome++ else shotsAway++
        offsidePending = false
    }

    private fun callOffside(receiver: MatchPlayer) {
        offsidePending = false
        startSetPiece(
            MatchState.FREE_KICK,
            clamp(receiver.x, PL + 40f, PR - 40f),
            clamp(receiver.y, PB + 40f, PT - 40f),
            !receiver.isHome,
            "OFFSIDE! LINESMAN FLAG"
        )
        flagTop = receiver.isHome
        flagBot = !receiver.isHome
    }

    private fun nearestTeammateAhead(p: MatchPlayer, targetX: Float): MatchPlayer? {
        val list = if (p.isHome) homePlayers else awayPlayers
        return list.filter { !it.sentOff && it !== p }
            .minByOrNull { dist2(it.x, it.y, targetX, p.y) }
    }

    private fun bestPassTarget(p: MatchPlayer): MatchPlayer? {
        val list = if (p.isHome) homePlayers else awayPlayers
        val dir = if (p.isHome) 1f else -1f
        return list.filter { !it.sentOff && it !== p && !it.isGK }
            .filter { (it.x - p.x) * dir > -40f }
            .minByOrNull { dist2(it.x, it.y, p.x + dir * 190f, p.y) }
            ?: list.filter { !it.sentOff && it !== p }.minByOrNull { dist2(it.x, it.y, p.x, p.y) }
    }

    private fun finishMatch() {
        val s = game.save
        s.goalsFor += 0
        if (scoreHome > scoreAway) { s.wins++; s.coins += 800 }
        else if (scoreHome < scoreAway) { s.losses++; s.coins += 200 }
        else { s.draws++; s.coins += 400 }
        s.save()
    }

    private fun updateCamera(delta: Float) {
        val mode = liveCameraMode
        val cx = clamp(ballX, PL + 120f, PR - 120f)
        val cy = clamp(ballY, PB + 90f, PT - 90f)
        when (mode) {
            CameraMode.TOP_DOWN -> {
                worldCamera.up.set(0f, 1f, 0f)
                worldCamera.position.set(640f, 360f, 0f)
                worldCamera.zoom = 1f
            }
            CameraMode.BROADCAST -> {
                worldCamera.up.set(0f, 1f, 0f)
                worldCamera.position.set(cx, cy, 0f)
                worldCamera.zoom = 1.42f
            }
            CameraMode.GOAL_TO_GOAL -> {
                // Vertical pitch perspective from behind goal
                worldCamera.up.set(1f, 0f, 0f)
                worldCamera.position.set(cx, cy, 0f)
                worldCamera.zoom = 1.36f
            }
            CameraMode.DYNAMIC -> {
                val nearGoal = min(ballX - PL, PR - ballX)
                val targetZoom = if (nearGoal < 280f) 1.52f else 1.22f
                dynamicZoom += (targetZoom - dynamicZoom) * min(1f, delta * 2.5f)
                worldCamera.up.set(0f, 1f, 0f)
                worldCamera.position.set(cx, cy, 0f)
                worldCamera.zoom = dynamicZoom
            }
        }
        worldCamera.update()
    }

    private fun drawPersonWorld(p: MatchPlayer, jersey: Color) {
        val cx = p.x; val cy = p.y; val r = p.radius
        val n = max(1f, sqrt(p.faceX * p.faceX + p.faceY * p.faceY))
        val ux = p.faceX / n; val uy = p.faceY / n
        val px = -uy; val py = ux

        // Active user ring
        if (p === activePlayer) {
            game.shapes.setColor(1f, 0.95f, 0.2f, 1f)
            game.shapes.circle(cx, cy - 2f, r + 4.5f, 18)
        }
        // Shadow
        game.shapes.setColor(0f, 0f, 0f, 0.35f)
        game.shapes.circle(cx + 1.5f, cy - r * 0.22f, r * 1.05f, 16)
        // Body / shirt
        game.shapes.setColor(jersey)
        game.shapes.circle(cx, cy, r, 16)
        // Arms
        game.shapes.setColor(jersey.r * 0.85f, jersey.g * 0.85f, jersey.b * 0.85f, 1f)
        game.shapes.circle(cx + px * r * 0.85f, cy + py * r * 0.85f, r * 0.3f, 10)
        game.shapes.circle(cx - px * r * 0.85f, cy - py * r * 0.85f, r * 0.3f, 10)
        // Head
        game.shapes.setColor(p.info.skin)
        game.shapes.circle(cx + ux * r * 0.16f, cy + uy * r * 0.16f, r * 0.54f, 14)
        // Hair
        game.shapes.setColor(0.1f, 0.07f, 0.05f, 1f)
        game.shapes.circle(cx + ux * r * 0.16f - ux * r * 0.2f, cy + uy * r * 0.16f - uy * r * 0.2f, r * 0.38f, 12)
        // Facing arrow
        game.shapes.setColor(1f, 1f, 1f, 0.9f)
        game.shapes.triangle(
            cx + ux * r * 0.75f + px * r * 0.22f, cy + uy * r * 0.75f + py * r * 0.22f,
            cx + ux * r * 0.75f - px * r * 0.22f, cy + uy * r * 0.75f - py * r * 0.22f,
            cx + ux * r * 1.2f, cy + uy * r * 1.2f
        )
    }

    override fun render(delta: Float) {
        update(delta)
        updateCamera(delta)

        Gdx.gl.glClearColor(stadium.crowd.r * 0.5f, stadium.crowd.g * 0.5f, stadium.crowd.b * 0.5f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        val proj = worldCamera.combined
        game.shapes.projectionMatrix = proj

        // Surrounding stadium crowd
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(stadium.crowd)
        game.shapes.rect(0f, 0f, 1280f, 720f)
        game.shapes.end()

        // Pitch grass + stripes
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(stadium.grassA)
        game.shapes.rect(PL, PB, PR - PL, PT - PB)
        game.shapes.setColor(stadium.grassB)
        val stripeCount = 14
        val sw = (PR - PL) / stripeCount
        for (i in 0 until stripeCount step 2) {
            game.shapes.rect(PL + i * sw, PB, sw, PT - PB)
        }
        // Goal nets
        game.shapes.setColor(1f, 1f, 1f, 0.35f)
        game.shapes.rect(PL - GOAL_DEPTH, GOAL_BOT, GOAL_DEPTH, GOAL_TOP - GOAL_BOT)
        game.shapes.rect(PR, GOAL_BOT, GOAL_DEPTH, GOAL_TOP - GOAL_BOT)
        game.shapes.end()

        // Pitch lines
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(stadium.line)
        game.shapes.rect(PL, PB, PR - PL, PT - PB)
        game.shapes.line(MID_X, PB, MID_X, PT)
        game.shapes.circle(MID_X, MID_Y, 68f)
        game.shapes.circle(MID_X, MID_Y, 5f)
        game.shapes.rect(PL, MID_Y - 185f, 145f, 370f)
        game.shapes.rect(PR - 145f, MID_Y - 185f, 145f, 370f)
        game.shapes.rect(PL, MID_Y - 95f, 60f, 190f)
        game.shapes.rect(PR - 60f, MID_Y - 95f, 60f, 190f)
        game.shapes.end()

        // Offside line indicator
        if (offsidePending) {
            game.shapes.begin(ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(1f, 0.2f, 0.2f, 0.65f)
            game.shapes.line(offsideLineX, PB, offsideLineX, PT)
            game.shapes.end()
        }

        // Goal posts + Referee + Linesmen + Ball + 22 Players
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        // Posts
        game.shapes.setColor(Color.WHITE)
        game.shapes.rect(PL - 6f, GOAL_BOT - 4f, 8f, 8f)
        game.shapes.rect(PL - 6f, GOAL_TOP - 4f, 8f, 8f)
        game.shapes.rect(PR - 2f, GOAL_BOT - 4f, 8f, 8f)
        game.shapes.rect(PR - 2f, GOAL_TOP - 4f, 8f, 8f)

        // Referee (black/yellow)
        game.shapes.setColor(0.12f, 0.12f, 0.12f, 1f)
        game.shapes.circle(refX, refY, 12f, 14)
        game.shapes.setColor(1f, 0.85f, 0.1f, 1f)
        game.shapes.circle(refX, refY, 6f, 10)

        // Top linesman
        game.shapes.setColor(1f, 0.45f, 0.05f, 1f)
        game.shapes.circle(lineTopX, PT + 14f, 9f, 12)
        if (flagTop) {
            game.shapes.setColor(1f, 0.9f, 0.1f, 1f)
            game.shapes.rect(lineTopX + 6f, PT + 14f, 16f, 12f)
        }
        // Bottom linesman
        game.shapes.setColor(1f, 0.45f, 0.05f, 1f)
        game.shapes.circle(lineBotX, PB - 14f, 9f, 12)
        if (flagBot) {
            game.shapes.setColor(1f, 0.9f, 0.1f, 1f)
            game.shapes.rect(lineBotX + 6f, PB - 26f, 16f, 12f)
        }

        // Ball shadow + ball
        game.shapes.setColor(0f, 0f, 0f, 0.4f)
        game.shapes.circle(ballX + 1.5f, ballY - 2f, ballR * 1.1f, 14)
        game.shapes.setColor(ballStyle.base)
        game.shapes.circle(ballX, ballY, ballR, 16)
        game.shapes.setColor(ballStyle.accent)
        game.shapes.circle(ballX, ballY, ballR * 0.32f, 10)
        for (i in 0 until 5) {
            val ang = (i * 72 + 36) * Math.PI / 180.0
            game.shapes.circle(
                ballX + (cos(ang) * ballR * 0.62f).toFloat(),
                ballY + (sin(ang) * ballR * 0.62f).toFloat(),
                ballR * 0.18f, 8
            )
        }
        game.shapes.end()

        // Draw players in ShapeRenderer Filled
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        for (p in allPlayers) {
            if (p.sentOff) continue
            val kit = when {
                p.isGK -> Color(0.95f, 0.85f, 0.1f, 1f)
                p.isHome -> homeTeam.primary
                else -> awayTeam.primary
            }
            drawPersonWorld(p, kit)
        }
        game.shapes.end()

        // HUD
        game.hudCamera.update()
        game.shapes.projectionMatrix = game.hudCamera.combined
        game.batch.projectionMatrix = game.hudCamera.combined

        // Top scoreboard bar
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.04f, 0.07f, 0.12f, 0.88f)
        game.shapes.rect(0f, 662f, 1280f, 58f)
        game.shapes.end()

        val mins = (halfTimeLeft / 60).toInt()
        val secs = (halfTimeLeft % 60).toInt()
        val clock = String.format(Locale.US, "%02d:%02d", mins, secs)

        Ui.label(game, "${homeTeam.shortName} $scoreHome  -  $scoreAway ${awayTeam.shortName}", 640f, 682f, 1.65f, Color.WHITE, centerX = true)
        Ui.label(game, "H$half  $clock", 640f, 640f, 1.0f, Color(1f, 0.9f, 0.3f, 1f), centerX = true)
        Ui.button(game, 25f, 655f, 150f, 46f, "CAM: ${liveCameraMode.ordinal + 1}", Color(0.2f, 0.35f, 0.55f, 1f), scale = 0.9f)
        Ui.button(game, 1180f, 665f, 80f, 40f, "EXIT", Color(0.55f, 0.15f, 0.15f, 1f), scale = 0.9f)

        // Joystick
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(1f, 1f, 1f, 0.5f)
        game.shapes.circle(170f, 130f, 70f)
        game.shapes.end()
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(1f, 1f, 1f, 0.45f)
        game.shapes.circle(170f + joyDX * 55f, 130f + joyDY * 55f, 26f)
        game.shapes.end()

        // Action buttons
        Ui.button(game, 1110f, 95f, 135f, 85f, "SHOOT", Color(0.85f, 0.2f, 0.15f, 0.9f), scale = 1.15f)
        Ui.button(game, 940f, 95f, 135f, 85f, "PASS", Color(0.15f, 0.55f, 0.9f, 0.9f), scale = 1.15f)
        Ui.button(game, 1110f, 15f, 135f, 70f, "SPRINT", Color(0.2f, 0.6f, 0.25f, 0.9f), scale = 0.95f)
        Ui.button(game, 940f, 15f, 135f, 70f, "SLIDE", Color(0.75f, 0.45f, 0.1f, 0.9f), scale = 1.0f)

        // Message banner
        if (messageTimer > 0f && message.isNotEmpty()) {
            Ui.label(game, message, 640f, 580f, 1.8f, Color(1f, 0.95f, 0.25f, 1f), centerX = true)
        }

        // Halftime overlay
        if (state == MatchState.HALFTIME) {
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.78f)
            game.shapes.rect(0f, 0f, 1280f, 720f)
            game.shapes.end()
            Ui.label(game, "HALF TIME", 640f, 480f, 2.8f, Color.WHITE, centerX = true)
            Ui.label(game, "${homeTeam.shortName} $scoreHome - $scoreAway ${awayTeam.shortName}", 640f, 380f, 2.0f, Color(1f, 0.9f, 0.3f, 1f), centerX = true)
            Ui.button(game, 480f, 240f, 320f, 75f, "START 2ND HALF", Color(0.15f, 0.55f, 0.25f, 1f), scale = 1.3f)
        }

        // Fulltime overlay
        if (state == MatchState.FULLTIME) {
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.82f)
            game.shapes.rect(0f, 0f, 1280f, 720f)
            game.shapes.end()
            val result = when {
                scoreHome > scoreAway -> "FULL TIME — YOU WIN!"
                scoreHome < scoreAway -> "FULL TIME — YOU LOSE"
                else -> "FULL TIME — DRAW"
            }
            Ui.label(game, result, 640f, 540f, 2.4f, Color(1f, 0.9f, 0.25f, 1f), centerX = true)
            Ui.label(game, "${homeTeam.shortName} $scoreHome - $scoreAway ${awayTeam.shortName}", 640f, 460f, 2.0f, Color.WHITE, centerX = true)
            val possH = if (posHomeTime + posAwayTime > 0f) (posHomeTime / (posHomeTime + posAwayTime) * 100).toInt() else 50
            Ui.label(game, "Possession: $possH% - ${100 - possH}%    Shots: $shotsHome - $shotsAway", 640f, 390f, 1.3f, Color(0.85f, 0.92f, 1f, 1f), centerX = true)
            Ui.label(game, "Cards: $cardsHome - $cardsAway", 640f, 345f, 1.2f, Color(1f, 0.8f, 0.4f, 1f), centerX = true)
            Ui.button(game, 490f, 200f, 300f, 70f, "BACK TO MENU", Color(0.15f, 0.45f, 0.85f, 1f), scale = 1.25f)
        }
    }

    override fun resize(width: Int, height: Int) {
        worldViewport.update(width, height, false)
        hudViewport.update(width, height, true)
    }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
