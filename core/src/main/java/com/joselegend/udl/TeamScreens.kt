package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.FitViewport

class LeagueSelectScreen(private val game: UdlGame) : Screen {
    private val hudViewport = FitViewport(1280f, 720f, game.hudCamera)
    private val tmp = Vector3()
    private var leagueIndex = 0

    private fun inRect(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float): Boolean =
        px >= x && px <= x + w && py >= y && py <= y + h

    override fun show() {
        leagueIndex = GameDatabase.leagues.indexOf(game.save.currentTeam().league).coerceAtLeast(0)
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                hudViewport.unproject(tmp)
                val x = tmp.x; val y = tmp.y
                if (inRect(x, y, 20f, 650f, 140f, 52f)) {
                    game.setScreen(MainMenuScreen(game)); return true
                }
                for (i in GameDatabase.leagues.indices) {
                    val tx = 180f + i * 240f
                    if (inRect(x, y, tx, 650f, 225f, 52f)) {
                        leagueIndex = i
                        return true
                    }
                }
                val list = GameDatabase.teamsInLeague(GameDatabase.leagues[leagueIndex])
                list.forEachIndexed { idx, team ->
                    val col = idx % 5
                    val row = idx / 5
                    val cx = 25f + col * 250f
                    val cy = 430f - row * 165f
                    if (inRect(x, y, cx, cy, 235f, 145f)) {
                        game.save.selectedTeamId = team.id
                        game.save.formation = team.formation
                        game.save.save()
                        game.setScreen(TeamHubScreen(game))
                        return true
                    }
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.1f, 0.18f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.hudCamera.update()

        Ui.button(game, 20f, 650f, 140f, 52f, "< BACK", Color(0.25f, 0.28f, 0.35f, 1f), scale = 1.1f)
        GameDatabase.leagues.forEachIndexed { i, lg ->
            val c = if (i == leagueIndex) Color(0.15f, 0.55f, 0.9f, 1f) else Color(0.2f, 0.25f, 0.35f, 1f)
            Ui.button(game, 180f + i * 240f, 650f, 225f, 52f, lg, c, scale = 1.0f)
        }
        Ui.label(game, "Select Team (${GameDatabase.leagues[leagueIndex]})", 640f, 625f, 1.2f, Color(1f, 0.9f, 0.3f, 1f), centerX = true)

        val list = GameDatabase.teamsInLeague(GameDatabase.leagues[leagueIndex])
        list.forEachIndexed { idx, team ->
            val col = idx % 5
            val row = idx / 5
            val cx = 25f + col * 250f
            val cy = 430f - row * 165f
            val selected = team.id == game.save.selectedTeamId

            game.shapes.projectionMatrix = game.hudCamera.combined
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (selected) Color(0.12f, 0.35f, 0.55f, 1f) else Color(0.11f, 0.18f, 0.28f, 1f))
            game.shapes.rect(cx, cy, 235f, 145f)
            game.shapes.end()

            game.shapes.begin(ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(if (selected) Color(1f, 0.85f, 0.2f, 1f) else Color(0.3f, 0.45f, 0.6f, 1f))
            game.shapes.rect(cx, cy, 235f, 145f)
            game.shapes.end()

            Ui.crest(game, cx + 45f, cy + 95f, 28f, team)
            Ui.label(game, team.name.take(16), cx + 85f, cy + 112f, 0.95f)
            Ui.label(game, "OVR ${team.rating}  ${team.formation}", cx + 85f, cy + 88f, 0.85f, Color(0.8f, 0.9f, 1f, 1f))
            Ui.stars(game, cx + 85f, cy + 62f, team.stars)
            Ui.label(game, if (selected) "SELECTED" else "TAP TO MANAGE", cx + 115f, cy + 22f, 0.9f,
                if (selected) Color(1f, 0.85f, 0.2f, 1f) else Color(0.7f, 0.85f, 1f, 1f), centerX = true)
        }
    }

    override fun resize(width: Int, height: Int) { hudViewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class TeamHubScreen(private val game: UdlGame) : Screen {
    private val hudViewport = FitViewport(1280f, 720f, game.hudCamera)
    private val tmp = Vector3()

    private fun inRect(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float): Boolean =
        px >= x && px <= x + w && py >= y && py <= y + h

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                hudViewport.unproject(tmp)
                val x = tmp.x; val y = tmp.y
                val s = game.save

                if (inRect(x, y, 20f, 650f, 140f, 52f)) {
                    game.setScreen(MainMenuScreen(game)); return true
                }
                if (inRect(x, y, 1040f, 650f, 220f, 52f)) {
                    game.matchOpponent = GameDatabase.teams.first { it.id != s.selectedTeamId }
                    game.setScreen(MatchScreen(game)); return true
                }
                // Formation cycle buttons
                GameDatabase.formations.forEachIndexed { i, f ->
                    val bx = 30f + i * 145f
                    if (inRect(x, y, bx, 555f, 135f, 44f)) {
                        s.formation = f
                        s.save()
                        return true
                    }
                }
                // Stadium prev/next
                if (inRect(x, y, 800f, 470f, 55f, 44f)) {
                    s.stadiumIndex = (s.stadiumIndex - 1 + GameDatabase.stadiums.size) % GameDatabase.stadiums.size
                    s.save(); return true
                }
                if (inRect(x, y, 1170f, 470f, 55f, 44f)) {
                    s.stadiumIndex = (s.stadiumIndex + 1) % GameDatabase.stadiums.size
                    s.save(); return true
                }
                // Ball prev/next
                if (inRect(x, y, 800f, 390f, 55f, 44f)) {
                    s.ballIndex = (s.ballIndex - 1 + GameDatabase.balls.size) % GameDatabase.balls.size
                    s.save(); return true
                }
                if (inRect(x, y, 1170f, 390f, 55f, 44f)) {
                    s.ballIndex = (s.ballIndex + 1) % GameDatabase.balls.size
                    s.save(); return true
                }
                // Camera cycle
                if (inRect(x, y, 800f, 290f, 425f, 48f)) {
                    val modes = CameraMode.entries
                    s.cameraMode = modes[(s.cameraMode.ordinal + 1) % modes.size]
                    s.save(); return true
                }
                // Half length cycle
                if (inRect(x, y, 800f, 210f, 425f, 44f)) {
                    s.halfLengthSeconds = when (s.halfLengthSeconds) {
                        45f -> 30f
                        30f -> 60f
                        60f -> 90f
                        else -> 45f
                    }
                    s.save(); return true
                }
                if (inRect(x, y, 800f, 100f, 200f, 60f)) {
                    game.setScreen(TransferMarketScreen(game)); return true
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.1f, 0.18f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.hudCamera.update()

        val s = game.save
        val team = s.currentTeam()
        val xi = GameDatabase.buildStartingXI(s.currentSquad(), s.formation)
        val homePos = GameDatabase.formationHomePositions(s.formation, true)

        Ui.button(game, 20f, 650f, 140f, 52f, "< MENU", Color(0.25f, 0.28f, 0.35f, 1f), scale = 1.1f)
        Ui.label(game, "TEAM MANAGEMENT — ${team.name} (OVR ${team.rating})", 180f, 685f, 1.35f, Color(1f, 0.9f, 0.3f, 1f))
        Ui.button(game, 1040f, 650f, 220f, 52f, "PLAY MATCH", Color(0.15f, 0.55f, 0.2f, 1f), scale = 1.15f)

        // Formation buttons
        GameDatabase.formations.forEachIndexed { i, f ->
            val bx = 30f + i * 145f
            val c = if (f == s.formation) Color(0.15f, 0.55f, 0.9f, 1f) else Color(0.2f, 0.25f, 0.35f, 1f)
            Ui.button(game, bx, 555f, 135f, 44f, f, c, scale = 1.1f)
        }

        // Mini pitch diagram
        val px = 30f; val py = 90f; val pw = 520f; val ph = 440f
        game.shapes.projectionMatrix = game.hudCamera.combined
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.08f, 0.42f, 0.12f, 1f)
        game.shapes.rect(px, py, pw, ph)
        game.shapes.end()
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        game.shapes.setColor(Color.WHITE)
        game.shapes.rect(px, py, pw, ph)
        game.shapes.line(px + pw / 2f, py, px + pw / 2f, py + ph)
        game.shapes.circle(px + pw / 2f, py + ph / 2f, 45f)
        game.shapes.end()

        xi.forEachIndexed { idx, (pl, role) ->
            val pos = homePos.getOrElse(idx) { Pair(0.5f, 0.5f) }
            val cx = px + pos.first * pw
            val cy = py + pos.second * ph
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(if (role == Role.GK) Color(0.9f, 0.85f, 0.1f, 1f) else team.primary)
            game.shapes.circle(cx, cy, 13f, 14)
            game.shapes.end()
            Ui.label(game, "${pl.number}", cx, cy + 4f, 0.75f, Color.WHITE, centerX = true)
            Ui.label(game, pl.name.split(" ").last().take(9), cx, cy - 18f, 0.7f, Color(0.95f, 0.98f, 1f, 1f), centerX = true)
        }

        // Starting XI list on middle right
        Ui.card(game, 575f, 90f, 220f, 495f, Color(0.10f, 0.16f, 0.26f, 1f), Color(0.3f, 0.45f, 0.6f, 1f),
            "STARTING XI", "Tap formation to re-arrange", accent = Color(0.15f, 0.35f, 0.55f, 1f))
        xi.forEachIndexed { idx, (pl, role) ->
            val ly = 510f - idx * 32f
            Ui.label(game, "${role.short}  ${pl.name.take(13)} (${pl.rating})", 590f, ly, 0.85f)
        }

        // Right settings panel
        Ui.label(game, "STADIUM", 810f, 530f, 1.1f, Color(1f, 0.85f, 0.3f, 1f))
        Ui.label(game, GameDatabase.stadiums[s.stadiumIndex % GameDatabase.stadiums.size].name, 910f, 495f, 1.0f, Color.WHITE, centerX = true)
        Ui.button(game, 800f, 470f, 55f, 44f, "<", Color(0.25f, 0.3f, 0.4f, 1f))
        Ui.button(game, 1170f, 470f, 55f, 44f, ">", Color(0.25f, 0.3f, 0.4f, 1f))

        Ui.label(game, "BALL COLOUR", 810f, 445f, 1.1f, Color(1f, 0.85f, 0.3f, 1f))
        Ui.label(game, GameDatabase.balls[s.ballIndex % GameDatabase.balls.size].name, 910f, 410f, 1.0f, Color.WHITE, centerX = true)
        Ui.button(game, 800f, 390f, 55f, 44f, "<", Color(0.25f, 0.3f, 0.4f, 1f))
        Ui.button(game, 1170f, 390f, 55f, 44f, ">", Color(0.25f, 0.3f, 0.4f, 1f))

        Ui.label(game, "CAMERA ANGLE", 810f, 355f, 1.1f, Color(1f, 0.85f, 0.3f, 1f))
        Ui.button(game, 800f, 290f, 425f, 48f, s.cameraMode.label, Color(0.2f, 0.4f, 0.65f, 1f), scale = 1.1f)

        Ui.label(game, "HALF LENGTH", 810f, 255f, 1.1f, Color(1f, 0.85f, 0.3f, 1f))
        Ui.button(game, 800f, 210f, 425f, 44f, "${s.halfLengthSeconds.toInt()} sec per half", Color(0.25f, 0.35f, 0.45f, 1f), scale = 1.0f)

        Ui.button(game, 800f, 100f, 200f, 60f, "TRANSFERS", Color(0.75f, 0.56f, 0.10f, 1f), Color.BLACK, scale = 1.1f)
        Ui.button(game, 1020f, 100f, 205f, 60f, "KICK OFF", Color(0.15f, 0.55f, 0.2f, 1f), Color.WHITE, scale = 1.15f)
    }

    override fun resize(width: Int, height: Int) { hudViewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class TransferMarketScreen(private val game: UdlGame) : Screen {
    private val hudViewport = FitViewport(1280f, 720f, game.hudCamera)
    private val tmp = Vector3()
    private var message = ""
    private var msgTimer = 0f

    private fun inRect(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float): Boolean =
        px >= x && px <= x + w && py >= y && py <= y + h

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                hudViewport.unproject(tmp)
                val x = tmp.x; val y = tmp.y
                val s = game.save

                if (inRect(x, y, 20f, 650f, 160f, 52f)) {
                    game.setScreen(TeamHubScreen(game)); return true
                }
                // Buy buttons
                GameDatabase.transferPool.forEachIndexed { idx, target ->
                    val col = idx % 2
                    val row = idx / 2
                    val cx = 30f + col * 615f
                    val cy = 480f - row * 145f
                    if (inRect(x, y, cx + 430f, cy + 18f, 155f, 52f)) {
                        val already = s.currentSquad().any { it.name == target.info.name }
                        if (already) {
                            message = "${target.info.name} is already in your squad"
                        } else if (s.coins >= target.price) {
                            s.coins -= target.price
                            s.addPlayer(target.info)
                            s.save()
                            message = "Bought ${target.info.name} for ${target.price} coins!"
                        } else {
                            message = "Not enough coins for ${target.info.name}"
                        }
                        msgTimer = 2.5f
                        return true
                    }
                }
                // Sell lowest rated button
                if (inRect(x, y, 1020f, 650f, 240f, 52f)) {
                    val squad = s.currentSquad()
                    val weakest = squad.minByOrNull { it.rating }
                    if (weakest != null && squad.size > 11 && s.customPlayers.contains(weakest)) {
                        s.customPlayers.remove(weakest)
                        val refund = weakest.rating * 6
                        s.coins += refund
                        s.save()
                        message = "Sold ${weakest.name} for $refund coins"
                    } else {
                        message = "Buy a player first or squad is minimum size"
                    }
                    msgTimer = 2.5f
                    return true
                }
                return true
            }
        }
    }

    override fun render(delta: Float) {
        if (msgTimer > 0f) msgTimer -= delta
        Gdx.gl.glClearColor(0.06f, 0.1f, 0.17f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.hudCamera.update()

        val s = game.save
        Ui.button(game, 20f, 650f, 160f, 52f, "< TEAM HUB", Color(0.25f, 0.28f, 0.35f, 1f), scale = 1.05f)
        Ui.label(game, "TRANSFER MARKET", 640f, 685f, 1.55f, Color(1f, 0.85f, 0.25f, 1f), centerX = true)
        Ui.label(game, "COINS: ${s.coins}", 640f, 655f, 1.2f, Color(1f, 0.9f, 0.3f, 1f), centerX = true)
        Ui.button(game, 1020f, 650f, 240f, 52f, "SELL EXTRA PLAYER", Color(0.55f, 0.2f, 0.2f, 1f), scale = 0.95f)

        GameDatabase.transferPool.forEachIndexed { idx, target ->
            val col = idx % 2
            val row = idx / 2
            val cx = 30f + col * 615f
            val cy = 480f - row * 145f
            val info = target.info
            val owned = s.currentSquad().any { it.name == info.name }

            game.shapes.projectionMatrix = game.hudCamera.combined
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0.12f, 0.18f, 0.28f, 1f)
            game.shapes.rect(cx, cy, 595f, 112f)
            game.shapes.end()
            game.shapes.begin(ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(0.4f, 0.55f, 0.75f, 1f)
            game.shapes.rect(cx, cy, 595f, 112f)
            game.shapes.end()

            Ui.label(game, "${info.name}   OVR ${info.rating}  [${info.role.short}]", cx + 18f, cy + 76f, 1.1f, Color.WHITE)
            Ui.label(game, "PAC ${info.pace.toInt()}  SHO ${info.shooting.toInt()}  PAS ${info.passing.toInt()}  TAK ${info.tackling.toInt()}", cx + 18f, cy + 46f, 0.9f, Color(0.8f, 0.9f, 1f, 1f))
            Ui.label(game, "Price: ${target.price} coins", cx + 18f, cy + 18f, 0.95f, Color(1f, 0.85f, 0.25f, 1f))

            val btnLabel = if (owned) "OWNED" else "BUY ${target.price}"
            val btnColor = if (owned) Color(0.2f, 0.35f, 0.25f, 1f) else Color(0.15f, 0.5f, 0.2f, 1f)
            Ui.button(game, cx + 430f, cy + 18f, 155f, 52f, btnLabel, btnColor, scale = 0.95f)
        }

        if (msgTimer > 0f) {
            Ui.label(game, message, 640f, 35f, 1.15f, Color(1f, 0.95f, 0.3f, 1f), centerX = true)
        }
    }

    override fun resize(width: Int, height: Int) { hudViewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
