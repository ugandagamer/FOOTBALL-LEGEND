package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.FitViewport

class MainMenuScreen(private val game: UdlGame) : Screen {
    private val hudViewport = FitViewport(1280f, 720f, game.hudCamera)
    private val tmp = Vector3()
    private var banner = ""
    private var bannerTimer = 0f

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                hudViewport.unproject(tmp)
                val x = tmp.x
                val y = tmp.y
                val s = game.save

                // Top bar buttons
                if (inRect(x, y, 1080f, 650f, 110f, 56f)) {
                    game.setScreen(LeagueSelectScreen(game))
                    return true
                }
                if (inRect(x, y, 1200f, 650f, 65f, 56f)) {
                    banner = "UDL v2 • 11v11 Rules Engine"
                    bannerTimer = 2f
                    return true
                }

                // Card 1: CAREER
                if (inRect(x, y, 25f, 365f, 400f, 265f)) {
                    game.matchOpponent = chooseOpponent()
                    game.setScreen(MatchScreen(game))
                    return true
                }
                // Card 2: DREAM LEAGUE LIVE / QUICK MATCH
                if (inRect(x, y, 440f, 365f, 400f, 265f)) {
                    game.matchOpponent = chooseOpponent()
                    game.setScreen(MatchScreen(game))
                    return true
                }
                // Card 3: DAILY BONUS
                if (inRect(x, y, 855f, 365f, 400f, 265f)) {
                    if (!s.bonusClaimed) {
                        s.coins += 500
                        s.bonusClaimed = true
                        s.save()
                        banner = "+500 COINS CLAIMED!"
                    } else {
                        banner = "Daily bonus already claimed"
                    }
                    bannerTimer = 2.5f
                    return true
                }
                // Card 4: TEAM MANAGEMENT
                if (inRect(x, y, 25f, 70f, 400f, 265f)) {
                    game.setScreen(TeamHubScreen(game))
                    return true
                }
                // Card 5: TRANSFERS
                if (inRect(x, y, 440f, 70f, 400f, 265f)) {
                    game.setScreen(TransferMarketScreen(game))
                    return true
                }
                // Card 6: TEAM SELECT / LEAGUES
                if (inRect(x, y, 855f, 70f, 400f, 265f)) {
                    game.setScreen(LeagueSelectScreen(game))
                    return true
                }
                return true
            }
        }
    }

    private fun inRect(px: Float, py: Float, x: Float, y: Float, w: Float, h: Float): Boolean =
        px >= x && px <= x + w && py >= y && py <= y + h

    private fun chooseOpponent(): TeamInfo {
        val mine = game.save.currentTeam()
        val others = GameDatabase.teams.filter { it.id != mine.id }
        val idx = ((game.save.wins + game.save.draws + game.save.losses) * 3 + 2) % others.size
        return others[idx]
    }

    override fun render(delta: Float) {
        if (bannerTimer > 0f) bannerTimer -= delta

        Gdx.gl.glClearColor(0.05f, 0.11f, 0.20f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.hudCamera.update()
        val s = game.save
        val team = s.currentTeam()

        // Background bands
        game.shapes.projectionMatrix = game.hudCamera.combined
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.07f, 0.15f, 0.27f, 1f)
        game.shapes.rect(0f, 630f, 1280f, 90f)
        game.shapes.setColor(0.04f, 0.09f, 0.17f, 1f)
        game.shapes.rect(0f, 0f, 1280f, 55f)
        game.shapes.end()

        // Top bar
        Ui.label(game, "UDL", 30f, 690f, 2.2f, Color(1f, 0.85f, 0.15f, 1f))
        Ui.label(game, "Uganda Dream League", 115f, 690f, 1.05f, Color(0.8f, 0.9f, 1f, 1f))
        Ui.label(game, "Club: ${team.name}  (OVR ${team.rating})", 115f, 655f, 1.05f, Color.WHITE)
        Ui.stars(game, 520f, 665f, team.stars)
        Ui.crest(game, 990f, 676f, 26f, team)

        Ui.button(game, 1080f, 650f, 110f, 56f, "TEAMS", Color(0.15f, 0.55f, 0.35f, 1f), scale = 1.1f)
        Ui.button(game, 1200f, 650f, 65f, 56f, "i", Color(0.25f, 0.3f, 0.42f, 1f), scale = 1.4f)

        Ui.label(game, "GEMS: ${s.gems}", 760f, 692f, 1.25f, Color(0.4f, 0.85f, 1f, 1f))
        Ui.label(game, "COINS: ${s.coins}", 760f, 656f, 1.25f, Color(1f, 0.85f, 0.2f, 1f))

        // Row 1
        Ui.card(
            game, 25f, 365f, 400f, 265f,
            Color(0.82f, 0.18f, 0.12f, 1f), Color(1f, 0.8f, 0.4f, 1f),
            "CAREER", "Next Match: ${team.shortName} vs ${game.matchOpponent.shortName}",
            accent = Color(0.92f, 0.25f, 0.15f, 1f)
        )
        Ui.label(game, "Record: ${s.wins}W ${s.draws}D ${s.losses}L", 45f, 490f, 1.1f)
        Ui.label(game, "GF ${s.goalsFor}  GA ${s.goalsAgainst}", 45f, 455f, 1.0f, Color(0.85f, 0.9f, 1f, 1f))
        Ui.button(game, 45f, 385f, 220f, 48f, "PLAY CAREER", Color(0.15f, 0.25f, 0.1f, 1f), scale = 1.05f)

        Ui.card(
            game, 440f, 365f, 400f, 265f,
            Color(0.10f, 0.48f, 0.78f, 1f), Color(0.5f, 0.85f, 1f, 1f),
            "DREAM LEAGUE LIVE", "11 v 11 • FIFA Rules • Refs & Linesmen",
            accent = Color(0.08f, 0.58f, 0.88f, 1f)
        )
        Ui.label(game, "Formation: ${s.formation}", 460f, 500f, 1.1f)
        Ui.label(game, "Camera: ${s.cameraMode.label}", 460f, 465f, 1.0f)
        Ui.button(game, 460f, 385f, 250f, 48f, "KICK OFF", Color(0.08f, 0.3f, 0.55f, 1f), scale = 1.1f)

        Ui.card(
            game, 855f, 365f, 400f, 265f,
            Color(0.08f, 0.65f, 0.78f, 1f), Color(0.7f, 0.95f, 1f, 1f),
            "DAILY BONUS", if (s.bonusClaimed) "Claimed today" else "Free +500 Coins available",
            accent = Color(0.05f, 0.72f, 0.85f, 1f)
        )
        Ui.button(game, 895f, 415f, 300f, 75f, if (s.bonusClaimed) "CLAIMED" else "CLAIM +500", Color(0.1f, 0.35f, 0.15f, 1f), scale = 1.3f)

        // Row 2
        Ui.card(
            game, 25f, 70f, 400f, 265f,
            Color(0.85f, 0.48f, 0.10f, 1f), Color(1f, 0.85f, 0.45f, 1f),
            "TEAM MANAGEMENT", "Formation • Squad • Stadium • Ball • Camera",
            accent = Color(0.92f, 0.55f, 0.12f, 1f)
        )
        Ui.label(game, "Stadium: ${GameDatabase.stadiums[s.stadiumIndex % GameDatabase.stadiums.size].name}", 45f, 495f, 0.95f)
        Ui.label(game, "Ball: ${GameDatabase.balls[s.ballIndex % GameDatabase.balls.size].name}", 45f, 460f, 0.95f)
        Ui.button(game, 45f, 90f, 230f, 48f, "OPEN SQUAD", Color(0.18f, 0.22f, 0.38f, 1f), scale = 1.1f)

        Ui.card(
            game, 440f, 70f, 400f, 265f,
            Color(0.75f, 0.56f, 0.10f, 1f), Color(1f, 0.9f, 0.5f, 1f),
            "TRANSFERS", "Buy & sell star players with coins",
            accent = Color(0.82f, 0.62f, 0.12f, 1f)
        )
        Ui.label(game, "Squad size: ${s.currentSquad().size} players", 460f, 495f, 1.0f)
        Ui.button(game, 460f, 90f, 230f, 48f, "TRANSFER MARKET", Color(0.3f, 0.2f, 0.05f, 1f), scale = 0.95f)

        Ui.card(
            game, 855f, 70f, 400f, 265f,
            Color(0.16f, 0.36f, 0.55f, 1f), Color(0.6f, 0.85f, 1f, 1f),
            "MY CLUB / LEAGUES", "Premier League • La Liga • Bundesliga",
            accent = Color(0.2f, 0.42f, 0.62f, 1f)
        )
        Ui.label(game, "30 Clubs • Real Players • 5★ Ratings", 875f, 495f, 0.95f)
        Ui.button(game, 875f, 90f, 230f, 48f, "SELECT TEAM", Color(0.1f, 0.45f, 0.3f, 1f), scale = 1.05f)

        // Bottom banner
        if (bannerTimer > 0f && banner.isNotEmpty()) {
            Ui.label(game, banner, 640f, 22f, 1.2f, Color(1f, 0.9f, 0.2f, 1f), centerX = true)
        } else {
            Ui.label(game, "UDL • All systems saved locally", 640f, 22f, 0.95f, Color(0.7f, 0.8f, 0.9f, 1f), centerX = true)
        }
    }

    override fun resize(width: Int, height: Int) { hudViewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
