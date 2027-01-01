package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.abs

class CareerScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle()

    private var backPressed = false
    private var downX = 0f
    private var downY = 0f
    private var touchMoved = false

    private data class StatCard(
        val label: String,
        val value: String,
        val col: Int,
        val row: Int,
        val accent: Color
    )

    override fun show() {
        backPressed = false
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                backPressed = backRect.contains(tmp.x, tmp.y)
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    backPressed = false
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (backPressed && !touchMoved) game.setScreen(MenuScreen(game))
                backPressed = false
                return true
            }
        }
    }

    override fun render(delta: Float) {
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val c = game.career

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "career.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.62f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("career.png") != null
        val headerH = 92f
        val margin = 40f
        val gap = 20f
        val cardW = (w - margin * 2 - gap) / 2f
        val cardH = 92f
        val topStart = h - headerH - 26f - cardH

        val team = game.playerTeam ?: Db.allTeams().first()
        val titles = c.leagueTitles + c.cupTitles + c.tournamentTitles

        val cards = listOf(
            StatCard("MATCHES PLAYED", "${c.matches}", 0, 0, Palette.ACCENT_GOLD),
            StatCard("WINS", "${c.wins}", 1, 0, Palette.ACCENT_GREEN),
            StatCard("DRAWS", "${c.draws}", 0, 1, Palette.TEXT_MUTED),
            StatCard("LOSSES", "${c.losses}", 1, 1, Palette.DANGER_RED),
            StatCard("GOALS FOR", "${c.goalsFor}", 0, 2, Palette.ACCENT_GOLD),
            StatCard("GOALS AGAINST", "${c.goalsAgainst}", 1, 2, Palette.DANGER_RED),
            StatCard("LEAGUE TITLES", "${c.leagueTitles}", 0, 3, Palette.ACCENT_GOLD),
            StatCard("TROPHIES", "$titles", 1, 3, Palette.ACCENT_GOLD)
        )

        backRect.set(18f, h - headerH + (headerH - 56f) / 2f, 56f, 56f)

        // ====================== FILLED SHAPES ======================
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (!hasBgPng) {
            game.shapes.color = Palette.BG_DARK
            game.shapes.rect(0f, 0f, w, h)
        }

        // Subtle stadium glow behind header
        Ui.roundedRectFilled(
            game.shapes, 0f, h - headerH - 40f, w, 40f,
            0f, Color(0.1f, 0.14f, 0.22f, 0.35f)
        )

        // Header bar
        game.shapes.color = Color(0.04f, 0.06f, 0.1f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)

        // Header bottom accent line
        game.shapes.color = Palette.ACCENT_GOLD
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        // Back button
        val backBg = if (backPressed) {
            Palette.SURFACE_HI.cpy().lerp(Color.BLACK, 0.2f)
        } else {
            Palette.SURFACE
        }
        val backYOff = if (backPressed) -2f else 0f
        Ui.roundedRectBordered(
            game.shapes, backRect.x, backRect.y + backYOff,
            backRect.width, backRect.height,
            14f, backBg, Palette.BORDER, 2f
        )

        // Stat cards
        for (card in cards) {
            val x = margin + card.col * (cardW + gap)
            val y = topStart - card.row * (cardH + gap)

            Ui.shadow(game.shapes, x, y, cardW, cardH, 16f, 0.35f)
            Ui.roundedRectBordered(
                game.shapes, x, y, cardW, cardH,
                16f, Palette.SURFACE, Palette.BORDER, 2f
            )
            // Left accent strip (rounded)
            Ui.roundedRectFilled(game.shapes, x + 10f, y + 14f, 6f, cardH - 28f, 3f, card.accent)
        }

        game.shapes.end()

        // ====================== BATCH ART + TEXT ======================
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Header title
        drawCentered("CAREER", w / 2f, h - headerH / 2f + 12f, 2.0f, Palette.TEXT_PRIMARY)

        // Header subtitle + club badge
        val subtitle = "${team.name}  ·  ${team.short}"
        game.font.data.setScale(0.85f)
        layout.setText(game.font, subtitle)
        game.font.data.setScale(1f)
        val subY = h - headerH / 2f - 22f
        val badgeR = 12f
        val badgeX = w / 2f - layout.width / 2f - badgeR - 10f
        ScreenArt.drawTeamBadge(
            batch = game.batch,
            teamName = team.name,
            cx = badgeX,
            cy = subY,
            r = badgeR,
            shortCode = team.short
        )
        drawCentered(subtitle, w / 2f, subY, 0.85f, Palette.TEXT_MUTED)

        // Back chevron
        drawCentered("<", backRect.x + backRect.width / 2f, backRect.y + backYOff + backRect.height / 2f, 1.5f, Palette.TEXT_PRIMARY)

        // Stat cards
        for (card in cards) {
            val x = margin + card.col * (cardW + gap)
            val y = topStart - card.row * (cardH + gap)

            drawLeft(card.label, x + 30f, y + cardH - 26f, 0.85f, Palette.TEXT_MUTED)
            drawLeft(card.value, x + 30f, y + 34f, 2.2f, Palette.TEXT_PRIMARY)
        }

        // Footer hint
        drawCentered("Tap < to return to menu", w / 2f, 28f, 0.72f, Palette.TEXT_MUTED)

        // Reset font state
        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    // ====================== TEXT HELPERS ======================

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
