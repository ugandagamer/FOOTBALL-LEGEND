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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pre-match broadcast-style lineup screen.
 * Shows home & away starting XI on mini pitches according to their formation,
 * bench strip at the bottom, and a KICK OFF button that launches MatchScreen.
 */
class LineupScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    private val kickoffRect = Rectangle()
    private var downX = 0f
    private var downY = 0f
    private var downAction: (() -> Unit)? = null
    private var touchMoved = false
    private var pressed: String? = null

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false
                downAction = null; pressed = null
                if (kickoffRect.contains(tmp.x, tmp.y)) {
                    downAction = { game.setScreen(MatchScreen(game)) }
                    pressed = "kickoff"
                }
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true; pressed = null
                }
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null; pressed = null
                return true
            }
        }
    }

    private fun roleColor(role: String): Color = when (role) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.30f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.30f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

    /**
     * Assign each starter to a formation slot. GK first, then defence, midfield, attack,
     * always picking best-rating available player matching the role.
     */
    private fun assignToFormation(formation: Formation, starters: List<Player>): List<Pair<FormPos, Player>> {
        val remaining = starters.sortedByDescending { it.rating }.toMutableList()
        val assigned = mutableListOf<Pair<FormPos, Player>>()
        fun pick(prefer: (Player) -> Boolean, fallback: (Player) -> Boolean): Player? {
            val p = remaining.firstOrNull(prefer)
                ?: remaining.firstOrNull(fallback)
                ?: remaining.maxByOrNull { it.rating }
            if (p != null) remaining.remove(p)
            return p
        }
        val sorted = formation.positions.sortedBy { pos ->
            when (pos.role) {
                "GK" -> 0
                "CB", "LB", "RB", "LWB", "RWB" -> 1
                "CDM", "CM", "CAM", "LM", "RM" -> 2
                else -> 3
            }
        }
        for (pos in sorted) {
            val player = when {
                pos.role == "GK" -> pick({ it.position == "GK" }, { true })
                pos.role in setOf("CB", "LB", "RB", "LWB", "RWB") -> pick(
                    { it.position == pos.role },
                    { it.position in setOf("CB", "LB", "RB", "LWB", "RWB") }
                )
                pos.role in setOf("CDM", "CM", "CAM", "LM", "RM") -> pick(
                    { it.position == pos.role },
                    { it.position in setOf("CDM", "CM", "CAM", "LM", "RM") }
                )
                else -> pick(
                    { it.position == pos.role },
                    { it.position in setOf("LW", "RW", "ST", "CF", "CAM") }
                )
            }
            if (player != null) assigned.add(pos to player)
        }
        return assigned
    }

    private fun shortName(name: String, max: Int): String {
        if (name.length <= max) return name
        val parts = name.split(" ")
        if (parts.size >= 2) {
            val s = "${parts[0].first()}. ${parts.drop(1).joinToString(" ")}"
            if (s.length <= max) return s
        }
        return name.take(max - 2) + ".."
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        val hTeam: Team = game.playerTeam ?: Db.allTeams().first()
        val aTeam: Team = game.opponentTeam ?: Db.allTeams().last()
        val hForm: Formation = game.playerFormation ?: Db.formations.first()
        val aForm: Formation = Db.formations.firstOrNull { it.name == "4-3-3" } ?: Db.formations.first()

        val hXI = SquadExtras.starters(hTeam, game.playerSquad)
        val hBench = SquadExtras.bench(hTeam, game.playerSquad)
        val aXI = SquadExtras.starters(aTeam, null)
        val aBench = SquadExtras.bench(aTeam, null)

        val hAssigned = assignToFormation(hForm, hXI)
        val aAssigned = assignToFormation(aForm, aXI)

        val headerH = 64f
        val stripH = 82f
        val benchH = 48f
        val buttonH = 56f
        val marginX = 20f
        val gap = 14f

        val stripY = h - headerH - stripH
        val stripCardY = stripY + 8f
        val stripCardH = stripH - 16f
        val pitchTop = stripY - 8f
        val benchY = 76f
        val pitchBottom = benchY + benchH + 6f
        val pitchH = pitchTop - pitchBottom

        val halfW = (w - marginX * 2f - gap) / 2f
        val homePitchX = marginX
        val awayPitchX = marginX + halfW + gap

        kickoffRect.set(w / 2f - 170f, 14f, 340f, buttonH)

        val compName = when (game.matchContext) {
            MatchContext.QUICK -> "QUICK MATCH"
            MatchContext.LEAGUE -> game.leagueState?.name?.uppercase() ?: "LEAGUE"
            MatchContext.TOURNAMENT -> game.currentTournament?.name?.uppercase() ?: "TOURNAMENT"
            MatchContext.MASTER_LEAGUE -> game.masterLeague?.userLeagueName?.uppercase() ?: "MASTER LEAGUE"
        }

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Background
        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.11f, 0.16f, 0.26f, 1f), Color(0.05f, 0.08f, 0.14f, 1f), 18
        )

        // Header bar
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        game.shapes.setColor(Palette.ACCENT_GOLD)
        game.shapes.rect(0f, h - headerH - 2f, w, 2f)

        // Team strip band
        game.shapes.setColor(0f, 0f, 0f, 0.25f)
        game.shapes.rect(0f, stripY, w, stripH)

        // Home card
        val stripCardW = halfW - 40f
        Ui.roundedRectBordered(game.shapes, homePitchX, stripCardY, stripCardW, stripCardH, 12f,
            Color(0.10f, 0.18f, 0.28f, 1f), Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, homePitchX + 6f, stripCardY + 8f, 10f, stripCardH - 16f, 5f, hTeam.primary)

        // Away card
        val awayCardX = awayPitchX + 40f
        Ui.roundedRectBordered(game.shapes, awayCardX, stripCardY, stripCardW, stripCardH, 12f,
            Color(0.24f, 0.12f, 0.14f, 1f), Palette.BORDER, 2f)
        Ui.roundedRectFilled(game.shapes, awayCardX + stripCardW - 16f, stripCardY + 8f, 10f, stripCardH - 16f, 5f, aTeam.primary)

        // VS circle
        val vsCx = w / 2f
        val vsCy = stripCardY + stripCardH / 2f
        game.shapes.setColor(Palette.ACCENT_GOLD)
        game.shapes.circle(vsCx, vsCy, 30f, 32)
        game.shapes.setColor(0.05f, 0.08f, 0.14f, 1f)
        game.shapes.circle(vsCx, vsCy, 26f, 32)

        // Pitches
        drawPitch(game.shapes, homePitchX, pitchBottom, halfW, pitchH)
        drawPitch(game.shapes, awayPitchX, pitchBottom, halfW, pitchH)

        // Dots
        drawDots(game.shapes, homePitchX, pitchBottom, halfW, pitchH, hAssigned, mirror = false)
        drawDots(game.shapes, awayPitchX, pitchBottom, halfW, pitchH, aAssigned, mirror = true)

        // Bench strips
        drawBenchStrip(game.shapes, homePitchX, benchY, halfW, benchH, hTeam, leftSide = true)
        drawBenchStrip(game.shapes, awayPitchX, benchY, halfW, benchH, aTeam, leftSide = false)

        // KICK OFF button
        val pressedKick = pressed == "kickoff"
        val yOff = if (pressedKick) -3f else 0f
        val topCol = if (pressedKick) Color(0.16f, 0.58f, 0.24f, 1f) else Color(0.24f, 0.76f, 0.34f, 1f)
        val botCol = if (pressedKick) Color(0.10f, 0.44f, 0.18f, 1f) else Color(0.14f, 0.56f, 0.22f, 1f)
        Ui.shadow(game.shapes, kickoffRect.x, kickoffRect.y + yOff,
            kickoffRect.width, kickoffRect.height, 14f,
            if (pressedKick) 0.15f else 0.35f)
        roundedGradient(game.shapes, kickoffRect.x, kickoffRect.y + yOff,
            kickoffRect.width, kickoffRect.height, 14f, topCol, botCol, 12)

        game.shapes.end()

        // ============ TEXT ============
        game.batch.projectionMatrix = proj
        game.batch.begin()

        drawCentered("PRE-MATCH LINEUP", w / 2f, h - headerH / 2f, 1.6f, Palette.TEXT_PRIMARY)
        drawLeft(compName, marginX + 8f, h - headerH / 2f, 0.95f, Palette.ACCENT_GOLD)

        // Home strip text — 2 lines only (name + formation · OVR)
        val homeTextX = homePitchX + 26f
        val stripLine1Y = stripCardY + stripCardH - 22f
        val stripLine2Y = stripCardY + 16f
        drawLeft(fitText(hTeam.name, stripCardW - 60f, 1.35f), homeTextX, stripLine1Y, 1.35f, Palette.TEXT_PRIMARY)
        drawLeft("${hForm.name}  ·  OVR ${hTeam.overall}", homeTextX, stripLine2Y, 0.85f, Palette.ACCENT_GOLD)

        val awayTextRight = awayCardX + stripCardW - 26f
        drawRight(fitText(aTeam.name, stripCardW - 60f, 1.35f), awayTextRight, stripLine1Y, 1.35f, Palette.TEXT_PRIMARY)
        drawRight("${aForm.name}  ·  OVR ${aTeam.overall}", awayTextRight, stripLine2Y, 0.85f, Palette.ACCENT_GOLD)

        drawCentered("VS", vsCx, vsCy, 1.35f, Palette.ACCENT_GOLD)

        // Dot text (rating inside + short name below)
        drawDotsText(homePitchX, pitchBottom, halfW, pitchH, hAssigned, mirror = false)
        drawDotsText(awayPitchX, pitchBottom, halfW, pitchH, aAssigned, mirror = true)

        // Bench text
        drawBenchText(homePitchX, benchY, halfW, benchH, hBench, leftSide = true)
        drawBenchText(awayPitchX, benchY, halfW, benchH, aBench, leftSide = false)

        // KICK OFF text
        val pressedKickT = pressed == "kickoff"
        val yOffT = if (pressedKickT) -3f else 0f
        drawCentered("KICK OFF", kickoffRect.x + kickoffRect.width / 2f,
            kickoffRect.y + yOffT + kickoffRect.height / 2f, 1.4f, Color.WHITE)

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)
        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawPitch(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float) {
        Ui.roundedRectFilled(shapes, x, y, w, h, 8f, Color(0.11f, 0.42f, 0.16f, 1f))
        shapes.setColor(0.14f, 0.48f, 0.20f, 1f)
        val stripes = 6
        val sw = w / stripes
        for (i in 0 until stripes step 2) {
            shapes.rect(x + i * sw, y + 4f, sw, h - 8f)
        }
        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.rect(x, y, w, 1.5f)
        shapes.rect(x, y + h - 1.5f, w, 1.5f)
        shapes.rect(x, y, 1.5f, h)
        shapes.rect(x + w - 1.5f, y, 1.5f, h)

        // Center line + circle
        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.rect(x + w / 2f - 1f, y, 2f, h)
        shapes.circle(x + w / 2f, y + h / 2f, 28f, 32)
        shapes.setColor(0.11f, 0.42f, 0.16f, 1f)
        shapes.circle(x + w / 2f, y + h / 2f, 26f, 32)

        // Penalty boxes
        val boxW = 55f
        val boxH = h * 0.5f
        val boxY = y + (h - boxH) / 2f
        shapes.setColor(1f, 1f, 1f, 0.30f)
        shapes.rect(x, boxY, boxW, 1.5f)
        shapes.rect(x, boxY + boxH - 1.5f, boxW, 1.5f)
        shapes.rect(x + boxW - 1.5f, boxY, 1.5f, boxH)
        shapes.rect(x + w - boxW, boxY, boxW, 1.5f)
        shapes.rect(x + w - boxW, boxY + boxH - 1.5f, boxW, 1.5f)
        shapes.rect(x + w - boxW, boxY, 1.5f, boxH)
    }

    private fun dotCenter(x: Float, y: Float, w: Float, h: Float, pos: FormPos, mirror: Boolean): Pair<Float, Float> {
        val cx = if (mirror) x + w - 22f - pos.x * (w - 60f) else x + 22f + pos.x * (w - 60f)
        val cy = y + 22f + pos.y * (h - 60f)
        return cx to cy
    }

    private fun drawDots(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
                         assigned: List<Pair<FormPos, Player>>, mirror: Boolean) {
        val dotR = 15f
        for ((pos, _) in assigned) {
            val (cx, cy) = dotCenter(x, y, w, h, pos, mirror)
            shapes.setColor(0f, 0f, 0f, 0.45f)
            shapes.circle(cx, cy, dotR + 2.5f, 20)
            shapes.setColor(roleColor(pos.role))
            shapes.circle(cx, cy, dotR, 20)
            shapes.setColor(1f, 1f, 1f, 0.20f)
            shapes.circle(cx, cy, dotR - 4f, 20)
        }
    }

    private fun drawDotsText(x: Float, y: Float, w: Float, h: Float,
                             assigned: List<Pair<FormPos, Player>>, mirror: Boolean) {
        val dotR = 15f
        for ((pos, player) in assigned) {
            val (cx, cy) = dotCenter(x, y, w, h, pos, mirror)
            // Rating inside the dot
            drawCentered("${player.rating}", cx, cy, 0.72f, Color(0.05f, 0.05f, 0.08f, 1f))
            // Short name just below the dot
            drawCentered(shortName(player.name, 14), cx, cy - dotR - 10f, 0.60f, Color.WHITE)
        }
    }

    private fun drawBenchStrip(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
                               team: Team, leftSide: Boolean) {
        Ui.roundedRectBordered(shapes, x, y, w, h, 10f, Color(0.06f, 0.10f, 0.18f, 1f), Palette.BORDER, 1.5f)
        if (leftSide) {
            Ui.roundedRectFilled(shapes, x + 4f, y + 8f, 4f, h - 16f, 2f, team.primary)
        } else {
            Ui.roundedRectFilled(shapes, x + w - 8f, y + 8f, 4f, h - 16f, 2f, team.primary)
        }
    }

    private fun drawBenchText(x: Float, y: Float, w: Float, h: Float,
                              bench: List<Player>, leftSide: Boolean) {
        val labelY = y + h - 12f
        if (leftSide) drawLeft("SUBS (${bench.size})", x + 14f, labelY, 0.75f, Palette.TEXT_MUTED)
        else drawRight("SUBS (${bench.size})", x + w - 14f, labelY, 0.75f, Palette.TEXT_MUTED)

        val names = bench.sortedByDescending { it.rating }.take(7)
            .joinToString("  ·  ") { "${shortName(it.name, 12)} ${it.rating}" }
        if (names.isNotEmpty()) {
            val fitted = fitText(names, w - 28f, 0.65f)
            if (leftSide) drawLeft(fitted, x + 14f, y + 18f, 0.65f, Palette.TEXT_PRIMARY)
            else drawRight(fitted, x + w - 14f, y + 18f, 0.65f, Palette.TEXT_PRIMARY)
        }
    }

    // ============ HELPERS ============

    private fun roundedGradient(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, topColor: Color, bottomColor: Color, steps: Int
    ) {
        val r = radius.coerceAtMost(min(w, h) / 2f)
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val t = ((sc - y) / h).coerceIn(0f, 1f)
            val cr = bottomColor.r + (topColor.r - bottomColor.r) * t
            val cg = bottomColor.g + (topColor.g - bottomColor.g) * t
            val cb = bottomColor.b + (topColor.b - bottomColor.b) * t
            val ca = bottomColor.a + (topColor.a - bottomColor.a) * t
            var inset = 0f
            if (r > 0f) {
                val distBottom = sc - y
                val distTop = (y + h) - sc
                if (distBottom < r) {
                    val d = r - distBottom
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
                if (distTop < r) {
                    val d = r - distTop
                    inset = max(inset, r - sqrt(max(0f, r * r - d * d)))
                }
            }
            shapes.setColor(cr, cg, cb, ca)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) {
            game.font.data.setScale(1f)
            return str
        }
        var s = str
        while (s.length > 3) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) {
                game.font.data.setScale(1f)
                return "$s.."
            }
        }
        game.font.data.setScale(1f)
        return "$s.."
    }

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

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color.set(color)
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
