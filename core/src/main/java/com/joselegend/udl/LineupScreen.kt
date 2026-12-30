package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.abs
import kotlin.math.sin

class LineupScreen(private val game: UdlGame) : Screen {

    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()

    // ── Data ────────────────────────────────────────────────
    private val hTeam: Team = game.playerTeam ?: Db.allTeams().first()
    private val aTeam: Team = game.opponentTeam ?: Db.allTeams().last()
    private val hForm: Formation = game.playerFormation ?: Db.formationByName("4-3-3") ?: Db.formations.first()
    private val aForm: Formation = Db.formationByName("4-3-3") ?: Db.formations.first()
    private val hXI: List<Player> = SquadExtras.starters(hTeam, game.playerSquad)
    private val aXI: List<Player> = SquadExtras.starters(aTeam, null)
    private val hBench: List<Player> = SquadExtras.bench(hTeam, game.playerSquad)
    private val aBench: List<Player> = SquadExtras.bench(aTeam, null)
    private val hPairs: List<Pair<FormPos, Player>> = assignToFormation(hForm, hXI)
    private val aPairs: List<Pair<FormPos, Player>> = assignToFormation(aForm, aXI)
    private val hAvg: Int = if (hXI.isEmpty()) 0 else hXI.map { it.effectiveRating }.average().toInt()
    private val aAvg: Int = if (aXI.isEmpty()) 0 else aXI.map { it.effectiveRating }.average().toInt()

    private val competition: String = when (game.matchContext) {
        MatchContext.QUICK -> "QUICK MATCH"
        MatchContext.LEAGUE -> game.leagueState?.name ?: "LEAGUE"
        MatchContext.TOURNAMENT -> game.currentTournament?.name ?: "TOURNAMENT"
        MatchContext.MASTER_LEAGUE -> game.masterLeague?.userLeagueName ?: "MASTER LEAGUE"
    }

    // ── Animation timeline (seconds) ────────────────────────
    private var animTime = 0f
    private var skipped = false
    private val T_BANNER = 0.00f;  private val T_BANNER_DUR = 0.35f
    private val T_VS_START = 0.30f; private val T_VS_DUR = 0.45f
    private val T_RATING_START = 0.50f; private val T_RATING_DUR = 0.30f
    private val T_DOTS_HOME = 0.65f; private val T_DOTS_AWAY = 0.72f
    private val T_DOT_STAGGER = 0.05f; private val T_DOT_DUR = 0.30f
    private val T_NUMBERS_START = 0.90f; private val T_NUMBERS_DUR = 0.25f
    private val T_SUBS_START = 1.10f; private val T_SUBS_DUR = 0.30f
    private val T_KICKOFF_START = 1.20f; private val T_KICKOFF_DUR = 0.35f
    private val T_REVEAL_TOTAL = 1.60f

    // ── Input ──────────────────────────────────────────────
    private var downX = 0f; private var downY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null
    private var pressedId: String? = null

    // ── Palette (precomputed) ──────────────────────────────
    private val cGK = Color(1f, 0.85f, 0.15f, 1f)
    private val cDEF = Color(0.25f, 0.55f, 1f, 1f)
    private val cMID = Color(0.25f, 0.85f, 0.45f, 1f)
    private val cATT = Color(1f, 0.30f, 0.30f, 1f)
    private val cGold = Color(1f, 0.85f, 0.25f, 1f)
    private val cSilver = Color(0.75f, 0.80f, 0.88f, 1f)
    private val cBronze = Color(0.85f, 0.55f, 0.30f, 1f)

    // ── Layout constants ───────────────────────────────────
    private val HEADER_H = 30f
    private val BANNER_H = 92f
    private val DOT_R = 15f
    private val PAD_X = 26f
    private val PAD_Y = 26f
    private val SUBS_H = 46f

    override fun show() {
        animTime = 0f
        skipped = false
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y
                touchMoved = false
                downAction = null
                pressedId = null
                if (animTime < T_REVEAL_TOTAL) {
                    downAction = { skipped = true; animTime = T_REVEAL_TOTAL }
                    return true
                }
                val w = viewport.worldWidth
                val bw = 300f; val bh = 54f
                val bx = (w - bw) / 2f; val by = 26f
                if (tmp.x >= bx && tmp.x <= bx + bw && tmp.y >= by && tmp.y <= by + bh) {
                    downAction = { goToMatch() }
                    pressedId = "kick"
                }
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedId = null
                }
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downAction?.invoke()
                downAction = null
                pressedId = null
                return true
            }
        }
    }

    override fun hide() {}
    override fun pause() {}
    override fun resume() {}
    override fun dispose() {}
    override fun resize(w: Int, h: Int) { viewport.update(w, h, true) }

    private fun goToMatch() {
        game.setScreen(MatchScreen(game))
    }

    // ── Easing ─────────────────────────────────────────────
    private fun local(t: Float, start: Float, dur: Float): Float {
        if (t <= start) return 0f
        if (t >= start + dur) return 1f
        return (t - start) / dur
    }
    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f; val x = t - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }

    // ── Role / rating helpers ──────────────────────────────
    private fun roleOf(s: String): String = when (s.uppercase()) {
        "GK" -> "GK"
        "CB", "RB", "LB", "LWB", "RWB" -> "DEF"
        "CDM", "CM", "CAM", "LM", "RM" -> "MID"
        "LW", "RW", "ST", "CF" -> "ATT"
        else -> "MID"
    }
    private fun roleColor(role: String): Color = when (role) {
        "GK" -> cGK; "DEF" -> cDEF; "MID" -> cMID; else -> cATT
    }
    private fun ratingColor(r: Int): Color = when {
        r >= 85 -> cGold; r >= 75 -> cSilver; else -> cBronze
    }
    private fun shortName(name: String): String {
        val parts = name.trim().split(" ").filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts.first().first().uppercase()}. ${parts.last().take(11)}"
            parts.size == 1 -> parts[0].take(11)
            else -> name.take(11)
        }
    }

    // ── Formation assignment ───────────────────────────────
    private fun assignToFormation(formation: Formation, starters: List<Player>): List<Pair<FormPos, Player>> {
        if (starters.isEmpty()) return emptyList()
        val remaining = starters.toMutableList()
        val slots = formation.positions.sortedBy { pos ->
            when (roleOf(pos.role)) { "GK" -> 0; "DEF" -> 1; "MID" -> 2; else -> 3 }
        }
        val out = mutableListOf<Pair<FormPos, Player>>()
        for (slot in slots) {
            if (remaining.isEmpty()) break
            val role = roleOf(slot.role)
            val pick = remaining.maxByOrNull {
                if (roleOf(it.position) == role) it.effectiveRating + 100 else it.effectiveRating
            } ?: break
            out.add(slot to pick)
            remaining.remove(pick)
        }
        return out
    }

    // ── Layout ─────────────────────────────────────────────
    private data class PB(
        val homeX: Float, val homeY: Float, val homeW: Float, val homeH: Float,
        val awayX: Float, val awayY: Float, val awayW: Float, val awayH: Float,
        val centerX: Float
    )
    private fun panelBounds(): PB {
        val w = viewport.worldWidth; val h = viewport.worldHeight
        val bottom = 90f
        val top = h - HEADER_H - 8f
        val panelH = top - bottom
        val gap = 14f
        val sideW = (w - 40f - gap) / 2f
        return PB(
            20f, bottom, sideW, panelH,
            w - 20f - sideW, bottom, sideW, panelH,
            w / 2f
        )
    }
    private fun pitchRect(panelX: Float, panelY: Float, panelW: Float, panelH: Float): Rectangle {
        val padX = 16f; val topPad = BANNER_H + 44f; val bottomPad = 80f
        return Rectangle(panelX + padX, panelY + bottomPad, panelW - padX * 2f, panelH - topPad - bottomPad)
    }
    private fun dotPos(rect: Rectangle, slot: FormPos, away: Boolean): Pair<Float, Float> {
        val fx = slot.x; val fy = slot.y
        val cx = rect.x + PAD_X + (if (away) 1f - fy else fy) * (rect.width - PAD_X * 2f)
        val cy = if (!away) rect.y + PAD_Y + fx * (rect.height - PAD_Y * 2f)
                 else rect.y + rect.height - PAD_Y - fx * (rect.height - PAD_Y * 2f)
        return cx to cy
    }

    // ═══════════════════════════════════════════════════════
    // RENDER
    // ═══════════════════════════════════════════════════════
    override fun render(delta: Float) {
        if (!skipped) animTime += delta else animTime = T_REVEAL_TOTAL

        Gdx.gl.glClearColor(0.02f, 0.03f, 0.05f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        game.camera.update()
        val proj = game.camera.combined
        game.shapes.projectionMatrix = proj
        game.batch.projectionMatrix = proj

        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val pb = panelBounds()

        // ── FILLED pass ──
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        drawBackground(w, h)
        drawTeamGlow(pb, w, h)
        drawPanels(pb)
        drawHeaderFill(w, h)
        drawBannersFill(pb)
        drawVsFill(pb)
        drawPitchesFill(pb)
        drawDotsFill(pb)
        drawSubsFill(pb)
        drawKickoffFill(w, h)
        game.shapes.end()

        // ── LINE pass ──
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        drawPitchesLine(pb)
        drawPanelsLine(pb)
        drawKickoffLine(w, h)
        game.shapes.end()

        // ── TEXT pass ──
        game.batch.begin()
        drawHeaderText(w, h)
        drawBannersText(pb)
        drawVsText(pb)
        drawDotsText(pb)
        drawSubsText(pb)
        drawKickoffText(w, h)
        if (animTime < T_REVEAL_TOTAL) drawSkipText(w, h)
        game.batch.end()
    }

    // ═══════════════════════════════════════════════════════
    // FILLED
    // ═══════════════════════════════════════════════════════
    private fun drawBackground(w: Float, h: Float) {
        val steps = 14
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            game.shapes.color.set(
                0.04f * (1 - t) + 0.015f * t,
                0.05f * (1 - t) + 0.02f * t,
                0.09f * (1 - t) + 0.04f * t, 1f
            )
            game.shapes.rect(0f, h * i / steps, w, h / steps + 1f)
        }
    }
    private fun drawTeamGlow(pb: PB, w: Float, h: Float) {
        val hc = hTeam.primary; val ac = aTeam.primary
        val steps = 10
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val a = 0.14f * (1f - t)
            val bw = 200f * (1f - t * 0.65f)
            game.shapes.color.set(hc.r, hc.g, hc.b, a)
            game.shapes.rect(0f, 0f, bw, h)
            game.shapes.color.set(ac.r, ac.g, ac.b, a)
            game.shapes.rect(w - bw, 0f, bw, h)
        }
    }
    private fun drawPanels(pb: PB) {
        game.shapes.color.set(0.05f, 0.07f, 0.11f, 0.94f)
        game.shapes.rect(pb.homeX, pb.homeY, pb.homeW, pb.homeH)
        game.shapes.rect(pb.awayX, pb.awayY, pb.awayW, pb.awayH)
    }
    private fun drawHeaderFill(w: Float, h: Float) {
        game.shapes.color.set(0.02f, 0.03f, 0.05f, 1f)
        game.shapes.rect(0f, h - HEADER_H, w, HEADER_H)
        game.shapes.color.set(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, 1f)
        game.shapes.rect(0f, h - HEADER_H, w, 1.5f)
    }
    private fun drawBannersFill(pb: PB) {
        val tb = easeOutCubic(local(animTime, T_BANNER, T_BANNER_DUR))
        val ho = -(1f - tb) * 400f
        val ao = (1f - tb) * 400f
        drawBannerColor(pb.homeX + ho, pb.homeY + pb.homeH - BANNER_H, pb.homeW, BANNER_H, hTeam.primary)
        drawBannerColor(pb.awayX + ao, pb.awayY + pb.awayH - BANNER_H, pb.awayW, BANNER_H, aTeam.primary)
    }
    private fun drawBannerColor(x: Float, y: Float, w: Float, h: Float, c: Color) {
        val steps = 8
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            game.shapes.color.set(c.r, c.g, c.b, 0.55f * (1f - t))
            game.shapes.rect(x, y + h - h * (i + 1) / steps, w, h / steps + 1f)
        }
    }
    private fun drawVsFill(pb: PB) {
        val t = easeOutBack(local(animTime, T_VS_START, T_VS_DUR))
        if (t <= 0f) return
        val cx = pb.centerX
        val cy = pb.homeY + pb.homeH - BANNER_H / 2f
        val r = 42f * t
        // Glow
        for (i in 0..5) {
            game.shapes.color.set(0.3f, 0.9f, 0.5f, 0.14f * (1f - i / 5f) * t)
            game.shapes.circle(cx, cy, r + 6f + i * 6f, 24)
        }
        // White ring + dark interior + gold inner ring
        game.shapes.color.set(1f, 1f, 1f, 1f); game.shapes.circle(cx, cy, r, 32)
        game.shapes.color.set(0.04f, 0.06f, 0.10f, 1f); game.shapes.circle(cx, cy, r - 4f, 32)
        game.shapes.color.set(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, 1f)
        game.shapes.circle(cx, cy, r - 8f, 32)
        game.shapes.color.set(0.04f, 0.06f, 0.10f, 1f); game.shapes.circle(cx, cy, r - 10f, 32)
        // Rating badges flanking VS
        val rt = easeOutCubic(local(animTime, T_RATING_START, T_RATING_DUR))
        if (rt > 0f) {
            val rr = 32f * rt
            drawRatingBadgeFill(cx - 74f, cy, rr, hAvg)
            drawRatingBadgeFill(cx + 74f, cy, rr, aAvg)
        }
    }
    private fun drawRatingBadgeFill(cx: Float, cy: Float, r: Float, rating: Int) {
        val col = ratingColor(rating)
        game.shapes.color.set(0f, 0f, 0f, 0.5f); game.shapes.circle(cx, cy - 2f, r + 2f, 24)
        game.shapes.color.set(col.r, col.g, col.b, 1f); game.shapes.circle(cx, cy, r, 24)
        game.shapes.color.set(0.06f, 0.08f, 0.12f, 1f); game.shapes.circle(cx, cy, r - 4f, 24)
    }
    private fun drawPitchesFill(pb: PB) {
        drawPitchGrass(pitchRect(pb.homeX, pb.homeY, pb.homeW, pb.homeH))
        drawPitchGrass(pitchRect(pb.awayX, pb.awayY, pb.awayW, pb.awayH))
    }
    private fun drawPitchGrass(r: Rectangle) {
        val steps = 14
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            game.shapes.color.set(0.10f + 0.10f * t, 0.28f + 0.16f * t, 0.14f + 0.08f * t, 1f)
            game.shapes.rect(r.x, r.y + r.height * i / steps, r.width, r.height / steps + 1f)
        }
        // Faint mow bands
        game.shapes.color.set(0f, 0f, 0f, 0.05f)
        for (i in 0 until 7 step 2) {
            game.shapes.rect(r.x, r.y + r.height * i / 7f, r.width, r.height / 7f)
        }
    }
    private fun drawDotsFill(pb: PB) {
        drawTeamDotsFill(pitchRect(pb.homeX, pb.homeY, pb.homeW, pb.homeH), hPairs, T_DOTS_HOME, false)
        drawTeamDotsFill(pitchRect(pb.awayX, pb.awayY, pb.awayW, pb.awayH), aPairs, T_DOTS_AWAY, true)
    }
    private fun drawTeamDotsFill(rect: Rectangle, pairs: List<Pair<FormPos, Player>>, startT: Float, away: Boolean) {
        pairs.forEachIndexed { i, (slot, player) ->
            val lt = easeOutBack(local(animTime, startT + i * T_DOT_STAGGER, T_DOT_DUR))
            if (lt <= 0f) return@forEachIndexed
            val (cx, cy) = dotPos(rect, slot, away)
            val rc = roleColor(roleOf(slot.role))
            val r = DOT_R * lt
            game.shapes.color.set(0f, 0f, 0f, 0.5f * lt); game.shapes.circle(cx, cy - 2f, r + 1f, 20)
            val rg = ratingColor(player.effectiveRating)
            for (k in 0..3) {
                game.shapes.color.set(rg.r, rg.g, rg.b, 0.14f * lt * (1f - k / 3f))
                game.shapes.circle(cx, cy, r + 4f + k * 4f, 18)
            }
            game.shapes.color.set(1f, 1f, 1f, 1f); game.shapes.circle(cx, cy, r, 22)
            game.shapes.color.set(rc.r * 0.55f, rc.g * 0.55f, rc.b * 0.55f, 1f)
            game.shapes.circle(cx, cy, r - 2.5f, 22)
            game.shapes.color.set(1f, 1f, 1f, 0.30f * lt)
            game.shapes.circle(cx - r * 0.30f, cy + r * 0.30f, r * 0.32f, 14)
            // Number badge
            val nbT = easeOutCubic(local(animTime, T_NUMBERS_START + i * T_DOT_STAGGER, T_NUMBERS_DUR))
            if (nbT > 0f) {
                val nbR = 8f * nbT
                val nx = cx + r * 0.78f
                val ny = cy + r * 0.78f
                game.shapes.color.set(0f, 0f, 0f, 0.9f * nbT); game.shapes.circle(nx, ny, nbR + 1.5f, 16)
                game.shapes.color.set(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, nbT)
                game.shapes.circle(nx, ny, nbR, 16)
            }
        }
    }
    private fun drawSubsFill(pb: PB) {
        val t = easeOutCubic(local(animTime, T_SUBS_START, T_SUBS_DUR))
        if (t <= 0f) return
        val yOff = -(1f - t) * 14f
        drawSubsStripFill(pb.homeX + 16f, pb.homeY + 8f + yOff, pb.homeW - 32f, t)
        drawSubsStripFill(pb.awayX + 16f, pb.awayY + 8f + yOff, pb.awayW - 32f, t)
    }
    private fun drawSubsStripFill(x: Float, y: Float, w: Float, alpha: Float) {
        game.shapes.color.set(0.02f, 0.03f, 0.06f, 0.85f * alpha)
        game.shapes.rect(x, y, w, SUBS_H)
        game.shapes.color.set(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, 0.4f * alpha)
        game.shapes.rect(x, y, w, 1.5f)
    }
    private fun drawKickoffFill(w: Float, h: Float) {
        val t = easeOutCubic(local(animTime, T_KICKOFF_START, T_KICKOFF_DUR))
        if (t <= 0f) return
        val bw = 300f; val bh = 54f
        val bx = (w - bw) / 2f
        val pressed = pressedId == "kick"
        val by = 26f + (1f - t) * -20f - if (pressed) 2f else 0f
        val pulse = 0.5f + 0.5f * sin(animTime * 3f)
        for (i in 0..4) {
            val gr = 6f + i * 4f
            game.shapes.color.set(0.25f, 0.9f, 0.45f, 0.12f * (1f - i / 4f) * pulse * t)
            game.shapes.rect(bx - gr, by - gr, bw + gr * 2f, bh + gr * 2f)
        }
        game.shapes.color.set(0f, 0f, 0f, 0.4f * t)
        game.shapes.rect(bx + 2f, by - 4f, bw, bh)
        val topC = if (pressed) Color(0.15f, 0.55f, 0.25f, 1f) else Color(0.25f, 0.85f, 0.40f, 1f)
        val botC = if (pressed) Color(0.10f, 0.40f, 0.18f, 1f) else Color(0.15f, 0.65f, 0.28f, 1f)
        val steps = 10
        for (i in 0 until steps) {
            val f = i / (steps - 1f)
            game.shapes.color.set(
                topC.r * (1 - f) + botC.r * f,
                topC.g * (1 - f) + botC.g * f,
                topC.b * (1 - f) + botC.b * f, t
            )
            game.shapes.rect(bx, by + bh * i / steps, bw, bh / steps + 1f)
        }
        game.shapes.color.set(1f, 1f, 1f, 0.2f * t)
        game.shapes.rect(bx, by + bh - 4f, bw, 2f)
    }

    // ═══════════════════════════════════════════════════════
    // LINE
    // ═══════════════════════════════════════════════════════
    private fun drawPitchesLine(pb: PB) {
        drawPitchLine(pitchRect(pb.homeX, pb.homeY, pb.homeW, pb.homeH))
        drawPitchLine(pitchRect(pb.awayX, pb.awayY, pb.awayW, pb.awayH))
    }
    private fun drawPitchLine(r: Rectangle) {
        game.shapes.color.set(1f, 1f, 1f, 0.25f)
        game.shapes.rect(r.x, r.y, r.width, r.height)
        game.shapes.line(r.x, r.y + r.height / 2f, r.x + r.width, r.y + r.height / 2f)
        game.shapes.circle(r.x + r.width / 2f, r.y + r.height / 2f, 32f, 28)
        val pbW = r.width * 0.55f; val pbH = r.height * 0.16f
        game.shapes.rect(r.x + (r.width - pbW) / 2f, r.y, pbW, pbH)
        game.shapes.rect(r.x + (r.width - pbW) / 2f, r.y + r.height - pbH, pbW, pbH)
        val gbW = r.width * 0.30f; val gbH = r.height * 0.06f
        game.shapes.rect(r.x + (r.width - gbW) / 2f, r.y, gbW, gbH)
        game.shapes.rect(r.x + (r.width - gbW) / 2f, r.y + r.height - gbH, gbW, gbH)
    }
    private fun drawPanelsLine(pb: PB) {
        game.shapes.color.set(1f, 1f, 1f, 0.08f)
        game.shapes.rect(pb.homeX, pb.homeY, pb.homeW, pb.homeH)
        game.shapes.rect(pb.awayX, pb.awayY, pb.awayW, pb.awayH)
    }
    private fun drawKickoffLine(w: Float, h: Float) {
        val t = easeOutCubic(local(animTime, T_KICKOFF_START, T_KICKOFF_DUR))
        if (t <= 0f) return
        val bw = 300f; val bh = 54f
        val bx = (w - bw) / 2f
        val pressed = pressedId == "kick"
        val by = 26f + (1f - t) * -20f - if (pressed) 2f else 0f
        game.shapes.color.set(1f, 1f, 1f, 0.35f * t)
        game.shapes.rect(bx, by, bw, bh)
    }

    // ═══════════════════════════════════════════════════════
    // TEXT
    // ═══════════════════════════════════════════════════════
    private fun drawHeaderText(w: Float, h: Float) {
        drawLeft("PRE-MATCH LINEUP", 24f, h - 13f, 0.55f, Palette.ACCENT_GOLD)
        drawCentered(competition, w / 2f, h - 13f, 0.55f, Color(1f, 1f, 1f, 0.85f))
        drawRight("MATCHDAY", w - 24f, h - 13f, 0.5f, Color(1f, 1f, 1f, 0.5f))
    }
    private fun drawBannersText(pb: PB) {
        val tb = easeOutCubic(local(animTime, T_BANNER, T_BANNER_DUR))
        val ho = -(1f - tb) * 400f
        val ao = (1f - tb) * 400f
        drawBannerText(pb.homeX + ho, pb.homeY + pb.homeH - BANNER_H, pb.homeW, hTeam, hForm, false)
        drawBannerText(pb.awayX + ao, pb.awayY + pb.awayH - BANNER_H, pb.awayW, aTeam, aForm, true)
    }
    private fun drawBannerText(x: Float, y: Float, w: Float, team: Team, form: Formation, away: Boolean) {
        val badge = 62f
        val bx = if (!away) x + 14f else x + w - badge - 14f
        val by = y + (BANNER_H - badge) / 2f
        drawCentered(team.short, bx + badge / 2f, by + badge / 2f + 8f, 0.9f, team.primary)
        val tx = if (!away) bx + badge + 14f else bx - 14f
        val nameScale = 0.8f
        val name = fitText(team.name.uppercase(), w - badge - 40f, nameScale)
        if (!away) {
            drawLeft("HOME", tx, y + 58f, 0.45f, Color(1f, 1f, 1f, 0.5f))
            drawLeft(name, tx, y + 32f, nameScale, Palette.TEXT_PRIMARY)
            drawLeft("FORMATION: ${form.name}", tx, y + 14f, 0.42f, Color(1f, 1f, 1f, 0.6f))
        } else {
            drawRight("AWAY", tx, y + 58f, 0.45f, Color(1f, 1f, 1f, 0.5f))
            drawRight(name, tx, y + 32f, nameScale, Palette.TEXT_PRIMARY)
            drawRight("FORMATION: ${form.name}", tx, y + 14f, 0.42f, Color(1f, 1f, 1f, 0.6f))
        }
    }
    private fun drawVsText(pb: PB) {
        val t = easeOutBack(local(animTime, T_VS_START, T_VS_DUR))
        if (t <= 0f) return
        val cx = pb.centerX
        val cy = pb.homeY + pb.homeH - BANNER_H / 2f
        drawCentered("VS", cx, cy + 10f, (1.1f * t).coerceAtLeast(0.5f), Color(1f, 1f, 1f, 1f))
        val rt = easeOutCubic(local(animTime, T_RATING_START, T_RATING_DUR))
        if (rt > 0f) {
            val rr = 32f * rt
            val hcol = ratingColor(hAvg); val acol = ratingColor(aAvg)
            val s = (0.9f * (rr / 32f)).coerceAtLeast(0.6f)
            drawCentered(hAvg.toString(), cx - 74f, cy + 8f, s, hcol)
            drawCentered(aAvg.toString(), cx + 74f, cy + 8f, s, acol)
        }
    }
    private fun drawDotsText(pb: PB) {
        drawTeamDotsText(pitchRect(pb.homeX, pb.homeY, pb.homeW, pb.homeH), hPairs, T_DOTS_HOME, false)
        drawTeamDotsText(pitchRect(pb.awayX, pb.awayY, pb.awayW, pb.awayH), aPairs, T_DOTS_AWAY, true)
    }
    private fun drawTeamDotsText(rect: Rectangle, pairs: List<Pair<FormPos, Player>>, startT: Float, away: Boolean) {
        pairs.forEachIndexed { i, (slot, player) ->
            val lt = easeOutBack(local(animTime, startT + i * T_DOT_STAGGER, T_DOT_DUR))
            if (lt <= 0f) return@forEachIndexed
            val (cx, cy) = dotPos(rect, slot, away)
            val r = DOT_R * lt
            val rScale = (0.42f * lt).coerceAtLeast(0.28f)
            drawCenteredShadow(player.effectiveRating.toString(), cx, cy + 5f * lt, rScale,
                Color(1f, 1f, 1f, lt), Color(0f, 0f, 0f, 0.85f * lt))
            val nbT = easeOutCubic(local(animTime, T_NUMBERS_START + i * T_DOT_STAGGER, T_NUMBERS_DUR))
            if (nbT > 0f) {
                val nx = cx + r * 0.78f
                val ny = cy + r * 0.78f
                drawCentered(player.number.toString(), nx, ny + 3f, 0.30f * nbT,
                    Color(0.05f, 0.05f, 0.05f, nbT))
            }
            val nm = shortName(player.name)
            drawCenteredShadow(nm, cx, cy - DOT_R - 8f, 0.30f * lt,
                Color(1f, 1f, 1f, lt * 0.95f), Color(0f, 0f, 0f, 0.75f * lt))
        }
    }
    private fun drawSubsText(pb: PB) {
        val t = easeOutCubic(local(animTime, T_SUBS_START, T_SUBS_DUR))
        if (t <= 0f) return
        val yOff = -(1f - t) * 14f
        drawSubsTextFor(pb.homeX + 16f, pb.homeY + 8f + yOff, pb.homeW - 32f, hBench, t)
        drawSubsTextFor(pb.awayX + 16f, pb.awayY + 8f + yOff, pb.awayW - 32f, aBench, t)
    }
    private fun drawSubsTextFor(sx: Float, sy: Float, sw: Float, bench: List<Player>, alpha: Float) {
        drawLeft("SUBS (${bench.size})", sx + 10f, sy + SUBS_H - 12f, 0.38f,
            Color(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, alpha))
        val topN = bench.take(6)
        val colW = (sw - 20f) / 2f
        topN.forEachIndexed { i, p ->
            val col = i % 2; val row = i / 2
            val nx = sx + 10f + col * colW
            val ny = sy + SUBS_H - 28f - row * 10f
            val nm = shortName(p.name)
            drawLeft(nm, nx, ny, 0.30f, Color(1f, 1f, 1f, alpha * 0.85f))
            drawRight(p.number.toString(), nx + colW - 34f, ny, 0.30f, Color(1f, 1f, 1f, alpha * 0.55f))
            val rc = ratingColor(p.effectiveRating)
            drawRight(p.effectiveRating.toString(), nx + colW - 6f, ny, 0.32f,
                Color(rc.r, rc.g, rc.b, alpha))
        }
    }
    private fun drawKickoffText(w: Float, h: Float) {
        val t = easeOutCubic(local(animTime, T_KICKOFF_START, T_KICKOFF_DUR))
        if (t <= 0f) return
        val bh = 54f
        val pressed = pressedId == "kick"
        val by = 26f + (1f - t) * -20f - if (pressed) 2f else 0f
        drawCentered("KICK OFF", w / 2f, by + bh / 2f + 8f, 0.75f, Color(1f, 1f, 1f, t))
    }
    private fun drawSkipText(w: Float, h: Float) {
        val alpha = 0.5f * (1f - animTime / T_REVEAL_TOTAL)
        drawCentered("tap to skip", w / 2f, 12f, 0.38f, Color(1f, 1f, 1f, alpha))
    }

    // ── Text helpers (local, per-screen style) ────────────
    private fun fitText(str: String, maxW: Float, scale: Float): String {
        game.font.data.setScale(scale)
        layout.setText(game.font, str)
        if (layout.width <= maxW) { game.font.data.setScale(1f); return str }
        var s = str
        while (s.length > 2) {
            s = s.dropLast(1)
            layout.setText(game.font, "$s..")
            if (layout.width <= maxW) { game.font.data.setScale(1f); return "$s.." }
        }
        game.font.data.setScale(1f)
        return s
    }
    private fun drawCentered(text: String, cx: Float, y: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, text)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, y)
        game.font.data.setScale(1f)
    }
    private fun drawCenteredShadow(text: String, cx: Float, y: Float, scale: Float, color: Color, shadow: Color) {
        game.font.data.setScale(scale)
        game.font.color = shadow
        layout.setText(game.font, text)
        game.font.draw(game.batch, layout, cx - layout.width / 2f + 1f, y - 1f)
        game.font.color = color
        game.font.draw(game.batch, layout, cx - layout.width / 2f, y)
        game.font.data.setScale(1f)
    }
    private fun drawLeft(text: String, x: Float, y: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, text)
        game.font.draw(game.batch, layout, x, y)
        game.font.data.setScale(1f)
    }
    private fun drawRight(text: String, x: Float, y: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, text)
        game.font.draw(game.batch, layout, x - layout.width, y)
        game.font.data.setScale(1f)
    }
}
