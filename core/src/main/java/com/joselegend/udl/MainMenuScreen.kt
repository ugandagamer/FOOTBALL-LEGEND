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

        Ui.label(game, "GEMS:
