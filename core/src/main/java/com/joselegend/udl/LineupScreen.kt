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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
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

    private val competition: String = when (game.matchContext) {
        MatchContext.QUICK -> "QUICK MATCH"
        MatchContext.LEAGUE -> game.leagueState?.name ?: "LEAGUE"
        MatchContext.TOURNAMENT -> game.currentTournament?.name ?: "TOURNAMENT"
        MatchContext.MASTER_LEAGUE -> game.masterLeague?.userLeagueName ?: "MASTER LEAGUE"
    }

    // ── 30s timeline (15s home / 15s away) ──────────────────
    private val T_PHASE_2 = 15.0f
    private val T_TOTAL = 30.0f
    private val T_KICKOFF_START = 29.2f
    private val T_KICKOFF_DUR = 0.8f

    // team-relative schedule (tt = animTime - phaseStart)
    private val R_BANNER_START = 0.25f; private val R_BANNER_DUR = 0.75f
    private val R_CREST_START = 0.35f; private val R_CREST_DUR = 0.70f
    private val R_MGR_START = 0.55f; private val R_MGR_DUR = 0.75f
    private val R_LEAGUE_START = 0.75f; private val R_LEAGUE_DUR = 0.75f
    private val R_PLAYER_START = 1.80f
    private val R_PLAYER_STAGGER = 0.84f
    private val R_PLAYER_DUR = 1.45f
    private val R_BENCH_HDR_START = 10.55f; private val R_BENCH_HDR_DUR = 0.45f
    private val R_BENCH_START = 10.85f
    private val R_BENCH_STAGGER = 0.30f
    private val R_BENCH_DUR = 0.45f
    private val R_SUMMARY_START = 12.0f; private val R_SUMMARY_END = 14.0f
    private val R_FADE_OUT_START = 14.55f; private val R_FADE_OUT_END = 15.0f

    // ── Animation state ─────────────────────────────────────
    private var animTime = 0f
    private var skipped = false

    // ── Input ───────────────────────────────────────────────
    private var downX = 0f; private var downY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null
    private var pressedId: String? = null

    // ── Palettes ────────────────────────────────────────────
    private val skinPalette = arrayOf(
        Color(0.96f, 0.80f, 0.68f, 1f),
        Color(0.88f, 0.72f, 0.58f, 1f),
        Color(0.78f, 0.60f, 0.45f, 1f),
        Color(0.62f, 0.44f, 0.30f, 1f),
        Color(0.48f, 0.32f, 0.22f, 1f),
        Color(0.35f, 0.22f, 0.15f, 1f),
        Color(0.24f, 0.15f, 0.10f, 1f)
    )
    private val hairPalette = arrayOf(
        Color(0.10f, 0.08f, 0.06f, 1f),
        Color(0.22f, 0.15f, 0.10f, 1f),
        Color(0.35f, 0.22f, 0.12f, 1f),
        Color(0.55f, 0.40f, 0.20f, 1f),
        Color(0.80f, 0.65f, 0.35f, 1f),
        Color(0.55f, 0.28f, 0.12f, 1f)
    )

    private val gkKit = Color(0.62f, 0.94f, 0.24f, 1f)
    private val gkCollar = Color(0.10f, 0.16f, 0.06f, 1f)
    private val gkSleeve = Color(0.48f, 0.78f, 0.18f, 1f)

    private val rateGold = Color(0.96f, 0.80f, 0.28f, 1f)
    private val rateGreen = Color(0.22f, 0.82f, 0.48f, 1f)
    private val rateCyan = Color(0.22f, 0.70f, 0.95f, 1f)
    private val rateSlate = Color(0.52f, 0.58f, 0.68f, 1f)
    private val rateDark = Color(0.13f, 0.09f, 0.02f, 1f)
    private val rateWhite = Color(1f, 1f, 1f, 1f)

    // ── Layout constants ───────────────────────────────────
    private val HEADER_H = 42f
    private val SIDEBAR_W = 228f
    private val BANNER_H = 62f

    // ═══════════════════════════════════════════════════════
    // LIFECYCLE
    // ═══════════════════════════════════════════════════════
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
                val w = viewport.worldWidth
                val skipRect = Rectangle(w - 140f, 10f, 128f, 38f)
                if (animTime < T_TOTAL && skipRect.contains(tmp.x, tmp.y)) {
                    downAction = { skipped = true; animTime = T_TOTAL }
                    pressedId = "skip"
                    return true
                }
                if (animTime >= T_TOTAL) {
                    val bw = 280f; val bh = 58f
                    val bx = (w - bw) / 2f; val by = 16f
                    if (tmp.x >= bx && tmp.x <= bx + bw && tmp.y >= by && tmp.y <= by + bh) {
                        downAction = { goToMatch() }
                        pressedId = "kick"
                    }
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

    private fun goToMatch() { game.setScreen(MatchScreen(game)) }

    // ═══════════════════════════════════════════════════════
    // EASING / TIMELINE HELPERS
    // ═══════════════════════════════════════════════════════
    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f; val x = t - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }

    private fun local(t: Float, start: Float, dur: Float): Float {
        if (dur <= 0f) return if (t >= start) 1f else 0f
        if (t <= start) return 0f
        if (t >= start + dur) return 1f
        return (t - start) / dur
    }

    // ═══════════════════════════════════════════════════════
    // PLAYER / RATING HELPERS
    // ═══════════════════════════════════════════════════════
    private fun skinFor(p: Player): Color = skinPalette[abs(p.name.hashCode()) % skinPalette.size]
    private fun hairFor(p: Player): Color = hairPalette[(abs(p.name.hashCode()) / 7) % hairPalette.size]
    private fun hairStyleFor(p: Player): Int = (abs(p.name.hashCode()) / 13) % 6

    private fun surname(full: String): String {
        val parts = full.trim().split(Regex("\\s+"))
        return if (parts.size >= 2) parts.last() else full.trim()
    }

    private fun roleOf(s: String): String = when (s.uppercase()) {
        "GK" -> "GK"
        "CB", "RB", "LB", "LWB", "RWB" -> "DEF"
        "CDM", "CM", "CAM", "LM", "RM" -> "MID"
        "LW", "RW", "ST", "CF" -> "ATT"
        else -> "MID"
    }

    private fun roleLayer(role: String): Int = when (roleOf(role)) {
        "GK" -> 0
        "DEF" -> 1
        "MID" -> 2
        else -> 3
    }

    private fun ratingColor(r: Int): Color = when {
        r >= 85 -> rateGold
        r >= 80 -> rateGreen
        r >= 75 -> rateCyan
        else -> rateSlate
    }

    private fun ratingTextColor(r: Int): Color = if (r >= 85) rateDark else rateWhite

    private fun formationLabel(f: Formation): String {
        var def = 0; var mid = 0; var att = 0
        f.positions.forEach { p ->
            when (roleOf(p.role)) {
                "DEF" -> def++
                "MID" -> mid++
                "ATT" -> att++
            }
        }
        return if (def + mid + att == 0) "XI" else "$def-$mid-$att"
    }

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

    // ═══════════════════════════════════════════════════════
    // LAYOUT BOUNDS
    // ═══════════════════════════════════════════════════════
    private data class Bounds(
        val headerY: Float, val headerH: Float,
        val sidebarX: Float, val sidebarY: Float, val sidebarW: Float, val sidebarH: Float,
        val bannerX: Float, val bannerY: Float, val bannerW: Float, val bannerH: Float,
        val pitchX: Float, val pitchY: Float, val pitchW: Float, val pitchH: Float
    )

    private fun bounds(): Bounds {
        val w = viewport.worldWidth; val h = viewport.worldHeight
        val headerY = h - HEADER_H
        val bannerX = SIDEBAR_W + 12f
        val bannerW = w - bannerX - 12f
        val bannerY = headerY - BANNER_H - 6f
        val pitchX = SIDEBAR_W + 12f
        val pitchW = w - pitchX - 12f
        val pitchY = 84f
        val pitchH = bannerY - pitchY - 8f
        return Bounds(
            headerY, HEADER_H,
            0f, 0f, SIDEBAR_W, headerY,
            bannerX, bannerY, bannerW, BANNER_H,
            pitchX, pitchY, pitchW, pitchH
        )
    }

    private data class SideMetrics(
        val x: Float, val w: Float, val top: Float,
        val crestY: Float, val crestH: Float,
        val mgrY: Float, val mgrH: Float,
        val subHdrY: Float, val subHdrH: Float,
        val rowTop: Float, val rowH: Float, val rowGap: Float,
        val leagueY: Float, val leagueH: Float
    )

    private fun sideMetrics(): SideMetrics {
        val h = viewport.worldHeight
        val top = h - HEADER_H
        val x = 0f; val w = SIDEBAR_W
        val pad = 10f
        val crestH = 126f
        val crestY = top - pad - crestH
        val mgrH = 74f
        val mgrY = crestY - 8f - mgrH
        val subHdrH = 28f
        val subHdrY = mgrY - 8f - subHdrH
        val rowH = 31f; val rowGap = 3f
        val rowTop = subHdrY - 5f
        val rowsBottom = rowTop - 7f * rowH - 6f * rowGap
        val leagueY = 12f
        val leagueH = (rowsBottom - 10f - leagueY).coerceAtLeast(118f)
        return SideMetrics(x, w, top, crestY, crestH, mgrY, mgrH, subHdrY, subHdrH, rowTop, rowH, rowGap, leagueY, leagueH)
    }

    private fun playerPos(pitch: Rectangle, slot: FormPos): Pair<Float, Float> {
        val padX = 96f; val padY = 88f
        val sx = pitch.x + padX + slot.y * (pitch.width - padX * 2f)
        val sy = pitch.y + pitch.height - padY - slot.x * (pitch.height - padY * 2f)
        return sx to sy
    }

    // ═══════════════════════════════════════════════════════
    // RENDER
    // ═══════════════════════════════════════════════════════
    override fun render(delta: Float) {
        if (!skipped) animTime += delta else animTime = T_TOTAL
        if (animTime > T_TOTAL) animTime = T_TOTAL

        Gdx.gl.glClearColor(0.03f, 0.04f, 0.06f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        game.shapes.projectionMatrix = proj
        game.batch.projectionMatrix = proj

        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val b = bounds()
        val side = sideMetrics()

        val isAway = animTime >= T_PHASE_2
        val phaseStart = if (isAway) T_PHASE_2 else 0f
        val tt = animTime - phaseStart
        val teamAlpha = if (isAway) {
            easeOutCubic(local(animTime, T_PHASE_2, 0.35f))
        } else {
            1f - local(animTime, R_FADE_OUT_START, R_FADE_OUT_END - R_FADE_OUT_START)
        }

        val showingTeam = if (isAway) aTeam else hTeam
        val showingForm = if (isAway) aForm else hForm
        val showingPairs = if (isAway) aPairs else hPairs
        val showingBench = if (isAway) aBench else hBench
        val teamIndexLabel = if (isAway) "TEAM 2 OF 2" else "TEAM 1 OF 2"
        val captain = showingPairs.maxByOrNull { it.second.effectiveRating }?.second

        val pulse = if (tt >= R_SUMMARY_START && tt <= R_SUMMARY_END) {
            val u = (tt - R_SUMMARY_START) / (R_SUMMARY_END - R_SUMMARY_START)
            sin((u * PI).toFloat()).coerceAtLeast(0f)
        } else 0f

        val chromeEase = easeOutCubic(local(animTime, 0f, 0.70f))
        val sidebarOffX = -(1f - easeOutCubic(local(animTime, 0f, 0.65f))) * SIDEBAR_W
        val pitchRect = Rectangle(b.pitchX, b.pitchY, b.pitchW, b.pitchH)

        // ═════ FILLED PASS ═════
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        drawBackground(w, h)
        drawPitchBoardFill(pitchRect, chromeEase)
        drawSidebarPanel(side, sidebarOffX, chromeEase)
        drawSidebarFills(side, sidebarOffX, showingTeam, showingBench, tt, teamAlpha)
        drawBannerFills(b, showingTeam, showingForm, tt, teamAlpha)
        drawConnectors(pitchRect, showingPairs, showingTeam, tt, teamAlpha, pulse)
        drawPlayersFills(pitchRect, showingPairs, showingTeam, tt, teamAlpha, pulse, captain)
        drawHeaderFills(w, h, competition)
        drawKickoffFills(w)
        drawSkipFills(w)
        game.shapes.end()

        // ═════ LINE PASS ═════
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        drawPitchLines(pitchRect, chromeEase)
        game.shapes.end()

        // ═════ TEXT PASS ═════
        game.batch.begin()
        drawHeaderTexts(w, h, competition, teamIndexLabel)
        drawSidebarTexts(side, sidebarOffX, showingTeam, showingBench, tt, teamAlpha)
        drawBannerTexts(b, showingTeam, showingForm, tt, teamAlpha)
        drawPlayersTexts(pitchRect, showingPairs, tt, teamAlpha, captain)
        drawKickoffTexts(w)
        drawSkipTexts(w)
        game.batch.end()
    }

    // ═══════════════════════════════════════════════════════
    // GLASS / ROUNDED RECT HELPERS
    // ═══════════════════════════════════════════════════════
    private fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) {
        if (w <= 0.01f || h <= 0.01f) return
        val rad = r.coerceAtMost(min(w, h) / 2f).coerceAtLeast(0.01f)
        // non-overlapping body strips
        game.shapes.rect(x, y + rad, w, h - 2f * rad)
        game.shapes.rect(x + rad, y, w - 2f * rad, rad)
        game.shapes.rect(x + rad, y + h - rad, w - 2f * rad, rad)
        // corner sectors (filled arcs)
        game.shapes.arc(x + rad, y + rad, rad, 180f, 90f, 8)
        game.shapes.arc(x + w - rad, y + rad, rad, 270f, 90f, 8)
        game.shapes.arc(x + w - rad, y + h - rad, rad, 0f, 90f, 8)
        game.shapes.arc(x + rad, y + h - rad, rad, 90f, 90f, 8)
    }

    private fun drawGlassPanel(
        x: Float, y: Float, w: Float, h: Float, rad: Float,
        br: Float, bg: Float, bb: Float, alpha: Float, shadow: Float
    ) {
        if (alpha <= 0.004f) return
        // shadow
        game.shapes.color.set(0f, 0f, 0f, shadow * alpha)
        roundRect(x, y - 3f, w, h, rad)
        // body
        game.shapes.color.set(br, bg, bb, alpha)
        roundRect(x, y, w, h, rad)
        // top sheen
        game.shapes.color.set(1f, 1f, 1f, 0.10f * alpha)
        game.shapes.rect(x + rad, y + h - 3f, w - 2f * rad, 2f)
        // rim highlight
        game.shapes.color.set(1f, 1f, 1f, 0.30f * alpha)
        game.shapes.rect(x + rad, y + h - 1.2f, w - 2f * rad, 1.2f)
        // bottom shadow line
        game.shapes.color.set(0f, 0f, 0f, 0.14f * alpha)
        game.shapes.rect(x + rad, y, w - 2f * rad, 1.2f)
    }

    // ═══════════════════════════════════════════════════════
    // BACKGROUND / HEADER / BANNER / PITCH
    // ═══════════════════════════════════════════════════════
    private fun drawBackground(w: Float, h: Float) {
        val steps = 12
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val r = 0.038f + 0.018f * t
            val g = 0.095f - 0.030f * t
            val bl = 0.062f + 0.020f * t
            game.shapes.color.set(r, g, bl, 1f)
            game.shapes.rect(0f, h * i / steps, w, h / steps + 1f)
        }
    }

    private fun drawHeaderFills(w: Float, h: Float, competition: String) {
        val headerY = h - HEADER_H
        val steps = 8
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val r = 0.042f + 0.032f * t
            val g = 0.052f + 0.038f * t
            val b = 0.078f + 0.048f * t
            game.shapes.color.set(r, g, b, 1f)
            game.shapes.rect(0f, headerY + HEADER_H * i / steps, w, HEADER_H / steps + 1f)
        }
        val cy = h - HEADER_H / 2f
        val gold = Palette.ACCENT_GOLD
        game.shapes.color.set(gold.r, gold.g, gold.b, 1f)
        game.shapes.rect(14f, cy - 9f, 3.2f, 18f)

        val pillTextW = measureText(competition, 0.46f)
        val pillW = pillTextW + 30f; val pillH = 24f
        val pillX = w / 2f - pillW / 2f; val pillY = cy - pillH / 2f
        drawGlassPanel(pillX, pillY, pillW, pillH, 12f, 1f, 1f, 1f, 0.065f, 0.12f)

        game.shapes.color.set(1f, 1f, 1f, 0.08f)
        game.shapes.rect(0f, h - 1.2f, w, 1.2f)

        game.shapes.color.set(1f, 1f, 1f, 0.08f)
        game.shapes.rect(0f, headerY, w, 2.6f)
        val prog = (animTime / T_TOTAL).coerceIn(0f, 1f)
        game.shapes.color.set(gold.r, gold.g, gold.b, 0.95f)
        game.shapes.rect(0f, headerY, w * prog, 2.6f)
    }

    private fun drawHeaderTexts(w: Float, h: Float, competition: String, teamIndex: String) {
        val cy = h - HEADER_H / 2f
        val gold = Palette.ACCENT_GOLD
        drawLeft("PRE-MATCH LINEUP", 24f, cy + 5f, 0.50f, Color(gold.r, gold.g, gold.b, 1f))
        drawCentered(competition, w / 2f, cy + 5f, 0.46f, Color(1f, 1f, 1f, 0.92f))
        drawRight(teamIndex, w - 18f, cy + 5f, 0.45f, Color(1f, 1f, 1f, 0.70f))
    }

    private fun drawBannerFills(b: Bounds, team: Team, form: Formation, tt: Float, teamAlpha: Float) {
        val t = local(tt, R_BANNER_START, R_BANNER_DUR)
        if (t <= 0f) return
        val e = easeOutCubic(t)
        val a = e * teamAlpha
        if (a <= 0.004f) return
        val offY = (1f - e) * 22f
        val x = b.bannerX; val w = b.bannerW; val h = b.bannerH
        val y = b.bannerY + offY
        val p = team.primary

        val steps = 10
        for (i in 0 until steps) {
            val f = i / (steps - 1f)
            val mul = 0.32f + 0.22f * f
            game.shapes.color.set(p.r * mul, p.g * mul, p.b * mul, a)
            game.shapes.rect(x, y + h * i / steps, w, h / steps + 1f)
        }
        // diagonal sheen
        game.shapes.color.set(1f, 1f, 1f, 0.055f * a)
        game.shapes.triangle(x, y, x + w * 0.35f, y + h, x + w * 0.55f, y + h)
        game.shapes.color.set(1f, 1f, 1f, 0.035f * a)
        game.shapes.triangle(x + w * 0.45f, y, x + w * 0.75f, y + h, x + w * 0.62f, y)

        val gold = Palette.ACCENT_GOLD
        game.shapes.color.set(gold.r, gold.g, gold.b, 0.95f * a)
        game.shapes.rect(x, y, 3.5f, h)
        game.shapes.color.set(1f, 1f, 1f, 0.14f * a)
        game.shapes.rect(x, y + h - 1.5f, w, 1.5f)
        game.shapes.color.set(0f, 0f, 0f, 0.25f * a)
        game.shapes.rect(x, y, w, 2f)

        val cy = y + h / 2f
        val ovrText = "OVR ${team.overall}"
        val formText = formationLabel(form)
        val ovrW = measureText(ovrText, 0.44f) + 24f
        val formW = measureText(formText, 0.44f) + 22f
        val pillH = 26f
        val pillY = cy - pillH / 2f
        val ovrX = x + w - 14f - ovrW
        val formX = ovrX - 8f - formW

        drawGlassPanel(ovrX, pillY, ovrW, pillH, 9f, 0f, 0f, 0f, 0.32f * a, 0.12f)
        game.shapes.color.set(gold.r, gold.g, gold.b, 0.55f * a)
        game.shapes.rect(ovrX + 6f, pillY + 2.2f, ovrW - 12f, 1.4f)
        drawGlassPanel(formX, pillY, formW, pillH, 9f, 1f, 1f, 1f, 0.13f * a, 0.10f)
    }

    private fun drawBannerTexts(b: Bounds, team: Team, form: Formation, tt: Float, teamAlpha: Float) {
        val t = local(tt, R_BANNER_START, R_BANNER_DUR)
        if (t <= 0f) return
        val e = easeOutCubic(t); val a = e * teamAlpha
        if (a <= 0.004f) return
        val offY = (1f - e) * 22f
        val x = b.bannerX; val w = b.bannerW; val h = b.bannerH
        val y = b.bannerY + offY
        val cy = y + h / 2f

        val ovrText = "OVR ${team.overall}"
        val formText = formationLabel(form)
        val ovrW = measureText(ovrText, 0.44f) + 24f
        val formW = measureText(formText, 0.44f) + 22f
        val ovrX = x + w - 14f - ovrW
        val formX = ovrX - 8f - formW

        val maxNameW = formX - (x + 22f) - 14f
        drawLeft(fitText(team.name.uppercase(), maxNameW, 0.80f), x + 22f, cy + 10f, 0.80f, Color(1f, 1f, 1f, a))

        val gold = Palette.ACCENT_GOLD
        drawCentered(ovrText, ovrX + ovrW / 2f, cy + 5.2f, 0.44f, Color(gold.r, gold.g, gold.b, a))
        drawCentered(formText, formX + formW / 2f, cy + 5.2f, 0.44f, Color(1f, 1f, 1f, 0.92f * a))
    }

    private fun drawPitchBoardFill(r: Rectangle, chromeEase: Float) {
        if (chromeEase <= 0.004f) return
        val a = chromeEase
        // shadow
        game.shapes.color.set(0f, 0f, 0f, 0.45f * a)
        game.shapes.rect(r.x - 2f, r.y - 6f, r.width + 4f, r.height + 6f)
        // white frame
        game.shapes.color.set(0.94f, 0.95f, 0.97f, a)
        game.shapes.rect(r.x - 4f, r.y - 4f, r.width + 8f, r.height + 8f)
        // base grey board
        game.shapes.color.set(0.865f, 0.875f, 0.905f, a)
        game.shapes.rect(r.x, r.y, r.width, r.height)
        // subtle vertical sheen
        val steps = 8
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            game.shapes.color.set(1f, 1f, 1f, 0.022f * t * a)
            game.shapes.rect(r.x, r.y + r.height * i / steps, r.width, r.height / steps + 1f)
        }
        // diagonal sheen bands
        game.shapes.color.set(1f, 1f, 1f, 0.030f * a)
        game.shapes.triangle(r.x, r.y, r.x + r.width * 0.42f, r.y + r.height, r.x + r.width * 0.58f, r.y + r.height)
        game.shapes.color.set(0f, 0f, 0f, 0.018f * a)
        game.shapes.triangle(r.x + r.width, r.y + r.height, r.x + r.width * 0.58f, r.y, r.x + r.width * 0.42f, r.y)

        // box fills
        val pbW = r.width * 0.40f
        val pbH = r.height * 0.17f
        val pbX = r.x + (r.width - pbW) / 2f
        game.shapes.color.set(0.925f, 0.935f, 0.955f, 0.85f * a)
        game.shapes.rect(pbX, r.y + r.height - pbH, pbW, pbH)
        game.shapes.rect(pbX, r.y, pbW, pbH)
        val gbW = r.width * 0.17f
        val gbH = r.height * 0.065f
        val gbX = r.x + (r.width - gbW) / 2f
        game.shapes.color.set(0.945f, 0.952f, 0.968f, 0.9f * a)
        game.shapes.rect(gbX, r.y + r.height - gbH, gbW, gbH)
        game.shapes.rect(gbX, r.y, gbW, gbH)

        // white line strips
        val la = 0.96f * a
        val th = 2.4f
        game.shapes.color.set(1f, 1f, 1f, la)
        game.shapes.rect(r.x + 1.2f, r.y + r.height - th - 1.2f, r.width - 2.4f, th)
        game.shapes.rect(r.x + 1.2f, r.y + 1.2f, r.width - 2.4f, th)
        game.shapes.rect(r.x + 1.2f, r.y + 1.2f, th, r.height - 2.4f)
        game.shapes.rect(r.x + r.width - th - 1.2f, r.y + 1.2f, th, r.height - 2.4f)
        game.shapes.rect(r.x + 1.2f, r.y + r.height / 2f - th / 2f, r.width - 2.4f, th)

        val tth = 2.2f
        game.shapes.rect(pbX, r.y + r.height - pbH, tth, pbH)
        game.shapes.rect(pbX + pbW - tth, r.y + r.height - pbH, tth, pbH)
        game.shapes.rect(pbX, r.y + r.height - pbH, pbW, tth)
        game.shapes.rect(pbX, r.y, tth, pbH)
        game.shapes.rect(pbX + pbW - tth, r.y, tth, pbH)
        game.shapes.rect(pbX, r.y + pbH - tth, pbW, tth)

        val gth = 2.0f
        game.shapes.rect(gbX, r.y + r.height - gbH, gth, gbH)
        game.shapes.rect(gbX + gbW - gth, r.y + r.height - gbH, gth, gbH)
        game.shapes.rect(gbX, r.y + r.height - gbH, gbW, gth)
        game.shapes.rect(gbX, r.y, gth, gbH)
        game.shapes.rect(gbX + gbW - gth, r.y, gth, gbH)
        game.shapes.rect(gbX, r.y + gbH - gth, gbW, gth)

        game.shapes.color.set(1f, 1f, 1f, la)
        game.shapes.circle(r.x + r.width / 2f, r.y + r.height / 2f, 3.8f, 12)
        game.shapes.circle(r.x + r.width / 2f, r.y + r.height - pbH * 0.66f, 2.6f, 10)
        game.shapes.circle(r.x + r.width / 2f, r.y + pbH * 0.66f, 2.6f, 10)
    }

    private fun drawPitchLines(r: Rectangle, chromeEase: Float) {
        if (chromeEase <= 0.004f) return
        val a = 0.92f * chromeEase
        game.shapes.color.set(1f, 1f, 1f, a)
        val cx = r.x + r.width / 2f
        val cy = r.y + r.height / 2f
        game.shapes.circle(cx, cy, 58f, 48)
        val pbH = r.height * 0.17f
        game.shapes.arc(cx, r.y + r.height - pbH, 50f, 200f, 140f, 20)
        game.shapes.arc(cx, r.y + pbH, 50f, 20f, 140f, 20)
        val cr = 14f
        game.shapes.arc(r.x, r.y, cr, 0f, 90f, 8)
        game.shapes.arc(r.x + r.width, r.y, cr, 90f, 90f, 8)
        game.shapes.arc(r.x + r.width, r.y + r.height, cr, 180f, 90f, 8)
        game.shapes.arc(r.x, r.y + r.height, cr, 270f, 90f, 8)
    }

    // ═══════════════════════════════════════════════════════
    // SIDEBAR
    // ═══════════════════════════════════════════════════════
    private fun drawSidebarPanel(side: SideMetrics, offX: Float, chromeEase: Float) {
        if (chromeEase <= 0.004f) return
        val x = side.x + offX
        for (i in 0 until 4) {
            game.shapes.color.set(0f, 0f, 0f, (0.20f - i * 0.045f) * chromeEase)
            game.shapes.rect(x + side.w + i * 2.2f, 0f, 2.4f, side.top)
        }
        val steps = 10
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val r = 0.90f + 0.07f * t
            val g = 0.91f + 0.065f * t
            val b = 0.94f + 0.055f * t
            game.shapes.color.set(r, g, b, chromeEase)
            game.shapes.rect(x, side.top * i / steps, side.w, side.top / steps + 1f)
        }
        game.shapes.color.set(1f, 1f, 1f, 0.75f * chromeEase)
        game.shapes.rect(x + side.w - 1.5f, 0f, 1.5f, side.top)
    }

    private fun drawSidebarFills(
        side: SideMetrics, offX: Float, team: Team,
        bench: List<Player>, tt: Float, teamAlpha: Float
    ) {
        val x0 = side.x + offX
        val w = side.w

        // crest
        run {
            val t = local(tt, R_CREST_START, R_CREST_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val sc = 0.65f + 0.35f * easeOutBack(t)
                val cx = x0 + w / 2f; val cy = side.crestY + side.crestH / 2f
                if (a > 0.004f) {
                    val p = team.primary
                    game.shapes.color.set(p.r, p.g, p.b, 0.10f * a)
                    game.shapes.circle(cx, cy, 58f * sc, 40)
                    drawClubCrest(cx, cy, 44f * sc, team, a)
                }
            }
        }

        // manager card
        run {
            val t = local(tt, R_MGR_START, R_MGR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 18f
                val x = x0 + 10f + slide; val ww = w - 20f
                val p = team.primary
                drawGlassPanel(x, side.mgrY, ww, side.mgrH, 10f,
                    p.r * 0.30f + 0.035f, p.g * 0.30f + 0.038f, p.b * 0.30f + 0.045f, 0.94f * a, 0.30f)
                val bx = x + 36f; val by = side.mgrY + side.mgrH / 2f + 1f
                game.shapes.color.set(1f, 1f, 1f, 0.10f * a)
                game.shapes.circle(bx, by, 25f, 32)
                drawManagerBust(bx, by, 1.0f, team, a)
            }
        }

        // subs header
        run {
            val t = local(tt, R_BENCH_HDR_START, R_BENCH_HDR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 14f
                drawGlassPanel(x0 + 10f + slide, side.subHdrY, w - 20f, side.subHdrH, 7f,
                    0.11f, 0.80f, 0.42f, 0.95f * a, 0.18f)
            }
        }

        // bench rows
        for (i in 0 until min(7, bench.size)) {
            val t = local(tt, R_BENCH_START + i * R_BENCH_STAGGER, R_BENCH_DUR)
            if (t <= 0f) continue
            val e = easeOutCubic(t); val a = e * teamAlpha
            if (a <= 0.004f) continue
            val slide = -(1f - e) * 12f
            val rowY = side.rowTop - (i + 1) * side.rowH - i * side.rowGap
            val rx = x0 + 10f + slide; val rw = w - 20f
            drawGlassPanel(rx, rowY, rw, side.rowH, 6f, 1f, 1f, 1f, 0.88f * a, 0.12f)
            val p = bench[i]
            val rc = ratingColor(p.effectiveRating)
            val bw = 27f; val bh = 17f
            val bx = rx + rw - 8f - bw; val by = rowY + (side.rowH - bh) / 2f
            game.shapes.color.set(rc.r, rc.g, rc.b, a)
            roundRect(bx, by, bw, bh, 5f)
            game.shapes.color.set(1f, 1f, 1f, 0.22f * a)
            game.shapes.rect(bx + 3f, by + bh - 2.6f, bw - 6f, 1.4f)
        }

        // league card
        run {
            val t = local(tt, R_LEAGUE_START, R_LEAGUE_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                if (a > 0.004f) {
                    val slideY = -(1f - e) * 14f
                    val lx = x0 + 10f; val lw = w - 20f
                    val ly = side.leagueY + slideY
                    drawGlassPanel(lx, ly, lw, side.leagueH, 10f, 1f, 1f, 1f, 0.88f * a, 0.16f)
                    val cx = lx + lw / 2f
                    val cy = ly + side.leagueH * 0.60f
                    drawLeagueEmblem(cx, cy, 44f * (0.85f + 0.15f * e), team, a)
                    val rw = 92f; val rh = 22f
                    val rx = cx - rw / 2f; val ry = ly + 20f
                    game.shapes.color.set(0f, 0f, 0f, 0.20f * a)
                    roundRect(rx, ry - 2.5f, rw, rh, 6f)
                    game.shapes.color.set(0.06f, 0.08f, 0.17f, a)
                    roundRect(rx, ry, rw, rh, 6f)
                    val g = Palette.ACCENT_GOLD
                    game.shapes.color.set(g.r, g.g, g.b, 0.75f * a)
                    game.shapes.rect(rx + 8f, ry + rh - 1.8f, rw - 16f, 1.4f)
                }
            }
        }
    }

    private fun drawSidebarTexts(
        side: SideMetrics, offX: Float, team: Team,
        bench: List<Player>, tt: Float, teamAlpha: Float
    ) {
        val x0 = side.x + offX
        val w = side.w

        // crest code
        run {
            val t = local(tt, R_CREST_START, R_CREST_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val sc = 0.65f + 0.35f * easeOutBack(t)
                val cx = x0 + w / 2f; val cy = side.crestY + side.crestH / 2f
                if (a > 0.004f) drawCentered(team.short, cx, cy + 7f * sc, 0.82f * sc, Color(1f, 1f, 1f, a))
            }
        }

        // manager
        run {
            val t = local(tt, R_MGR_START, R_MGR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 18f
                val tx = x0 + 10f + slide + 66f
                val maxW = (w - 20f) - 66f - 12f
                val g = Palette.ACCENT_GOLD
                drawLeft("MANAGER", tx, side.mgrY + side.mgrH - 22f, 0.30f, Color(g.r, g.g, g.b, 0.95f * a))
                drawLeft(fitText(team.manager, maxW, 0.52f), tx, side.mgrY + 25f, 0.52f, Color(1f, 1f, 1f, a))
            }
        }

        // subs header
        run {
            val t = local(tt, R_BENCH_HDR_START, R_BENCH_HDR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 14f
                val hx = x0 + 10f + slide
                drawLeft("SUBSTITUTES", hx + 12f, side.subHdrY + 18.5f, 0.42f, Color(0.02f, 0.09f, 0.05f, a))
                drawRight(min(7, bench.size).toString(), hx + w - 20f - 12f, side.subHdrY + 18.5f, 0.40f,
                    Color(0.02f, 0.09f, 0.05f, 0.85f * a))
            }
        }

        // bench rows
        for (i in 0 until min(7, bench.size)) {
            val t = local(tt, R_BENCH_START + i * R_BENCH_STAGGER, R_BENCH_DUR)
            if (t <= 0f) continue
            val e = easeOutCubic(t); val a = e * teamAlpha
            if (a <= 0.004f) continue
            val slide = -(1f - e) * 12f
            val rowY = side.rowTop - (i + 1) * side.rowH - i * side.rowGap
            val rx = x0 + 10f + slide; val rw = w - 20f
            val p = bench[i]
            val baseline = rowY + 20f
            drawLeft(p.number.toString(), rx + 10f, baseline, 0.38f, Color(0.33f, 0.36f, 0.44f, a))
            drawLeft(fitText(surname(p.name), rw - 32f - 34f - 10f, 0.42f), rx + 32f, baseline, 0.42f,
                Color(0.07f, 0.08f, 0.12f, a))
            val rT = local(t, 0.12f, 0.5f)
            val shown = (p.effectiveRating * easeOutCubic(rT)).roundToInt()
            val bw = 27f; val bh = 17f
            val bx = rx + rw - 8f - bw; val by = rowY + (side.rowH - bh) / 2f
            val tc = ratingTextColor(p.effectiveRating)
            drawCentered(shown.toString(), bx + bw / 2f, by + bh / 2f + 4.4f, 0.35f, Color(tc.r, tc.g, tc.b, a))
        }

        // league ribbon code
        run {
            val t = local(tt, R_LEAGUE_START, R_LEAGUE_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                if (a > 0.004f) {
                    val slideY = -(1f - e) * 14f
                    val lx = x0 + 10f; val lw = w - 20f
                    val ly = side.leagueY + slideY
                    val cx = lx + lw / 2f
                    val rw = 92f; val rh = 22f
                    val rx = cx - rw / 2f; val ry = ly + 20f
                    val code = team.league.uppercase().take(3)
                    drawCentered(code, cx, ry + 15f, 0.40f, Color(1f, 1f, 1f, 0.95f * a))
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════
    // VECTOR EMBLEMS
    // ═══════════════════════════════════════════════════════
    private fun drawClubCrest(cx: Float, cy: Float, r: Float, team: Team, alpha: Float) {
        if (alpha <= 0.004f || r <= 1f) return
        game.shapes.color.set(0f, 0f, 0f, 0.20f * alpha)
        game.shapes.circle(cx, cy - 2.5f, r + 2f, 40)
        game.shapes.color.set(1f, 1f, 1f, alpha)
        game.shapes.circle(cx, cy, r + 4f, 44)
        val sec = team.secondary
        game.shapes.color.set(sec.r, sec.g, sec.b, alpha)
        game.shapes.circle(cx, cy, r, 44)
        val pri = team.primary
        game.shapes.color.set(pri.r, pri.g, pri.b, alpha)
        game.shapes.circle(cx, cy, r - 7f, 44)
        game.shapes.color.set(1f, 1f, 1f, 0.95f * alpha)
        game.shapes.circle(cx, cy, r - 12.5f, 44)
        game.shapes.color.set(pri.r * 0.88f, pri.g * 0.88f, pri.b * 0.88f, alpha)
        game.shapes.circle(cx, cy, r - 16.5f, 44)
        for (i in 0 until 12) {
            val ang = PI * 2.0 * i / 12.0
            val dx = cx + cos(ang).toFloat() * (r - 3.5f)
            val dy = cy + sin(ang).toFloat() * (r - 3.5f)
            game.shapes.color.set(1f, 1f, 1f, 0.80f * alpha)
            game.shapes.circle(dx, dy, 1.7f * (r / 44f), 8)
        }
    }

    private fun drawManagerBust(cx: Float, cy: Float, scale: Float, team: Team, alpha: Float) {
        if (alpha <= 0.004f) return
        val hash = abs(team.manager.hashCode())
        val skin = skinPalette[hash % skinPalette.size]
        val hair = hairPalette[(hash / 7) % hairPalette.size]
        val style = (hash / 13) % 4
        val hasBeard = (hash / 17) % 4 == 0
        val hasGlasses = (hash / 23) % 5 == 0

        val sec = team.secondary
        val suitR = sec.r * 0.35f + 0.06f
        val suitG = sec.g * 0.35f + 0.07f
        val suitB = sec.b * 0.35f + 0.09f

        val bw = 30f * scale
        val bh = 13f * scale
        val baseY = cy - 16f * scale

        // shoulders
        game.shapes.color.set(suitR, suitG, suitB, alpha)
        roundRect(cx - bw / 2f, baseY, bw, bh, 6f * scale)
        // shirt V
        game.shapes.color.set(0.95f, 0.96f, 0.98f, alpha)
        game.shapes.triangle(cx - 4.5f * scale, baseY + bh, cx + 4.5f * scale, baseY + bh, cx, baseY + bh - 7f * scale)
        // tie
        val pri = team.primary
        game.shapes.color.set(pri.r, pri.g, pri.b, alpha)
        game.shapes.triangle(cx - 1.6f * scale, baseY + bh - 1f * scale, cx + 1.6f * scale, baseY + bh - 1f * scale, cx, baseY + 2.2f * scale)
        // neck
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.rect(cx - 3.2f * scale, baseY + bh - 1f * scale, 6.4f * scale, 5f * scale)
        // head
        val headR = 10.5f * scale
        val headCy = baseY + bh + headR * 0.72f
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.circle(cx, headCy, headR, 22)
        game.shapes.circle(cx - headR * 0.98f, headCy, 2.1f * scale, 8)
        game.shapes.circle(cx + headR * 0.98f, headCy, 2.1f * scale, 8)

        // hair cap above forehead
        game.shapes.color.set(hair.r, hair.g, hair.b, alpha)
        val hairCy = headCy + headR * 0.30f
        when (style) {
            0 -> game.shapes.arc(cx, hairCy, headR * 0.98f, 0f, 180f, 14)
            1 -> game.shapes.arc(cx, hairCy + 1f * scale, headR * 1.05f, 12f, 156f, 14)
            2 -> {
                game.shapes.arc(cx, hairCy, headR * 1.0f, 0f, 180f, 14)
                game.shapes.rect(cx - headR, hairCy - 3f * scale, headR * 0.42f, 8f * scale)
                game.shapes.rect(cx + headR - headR * 0.42f, hairCy - 3f * scale, headR * 0.42f, 8f * scale)
            }
            else -> game.shapes.arc(cx, hairCy + 1f * scale, headR * 1.08f, 0f, 180f, 14)
        }
        // beard
        if (hasBeard && style != 1) {
            game.shapes.color.set(hair.r, hair.g, hair.b, 0.80f * alpha)
            game.shapes.arc(cx, headCy - 1.2f * scale, headR * 0.88f, 180f, 180f, 14)
        }
        // brows
        game.shapes.color.set(hair.r * 0.8f, hair.g * 0.8f, hair.b * 0.8f, 0.85f * alpha)
        game.shapes.rect(cx - 5.6f * scale, headCy + 2.6f * scale, 4.2f * scale, 1.1f * scale)
        game.shapes.rect(cx + 1.4f * scale, headCy + 2.6f * scale, 4.2f * scale, 1.1f * scale)
        // eyes / glasses
        if (hasGlasses) {
            game.shapes.color.set(0.05f, 0.05f, 0.08f, alpha)
            game.shapes.circle(cx - 4.0f * scale, headCy + 0.8f * scale, 3.0f * scale, 10)
            game.shapes.circle(cx + 4.0f * scale, headCy + 0.8f * scale, 3.0f * scale, 10)
            game.shapes.rect(cx - 1.4f * scale, headCy + 0.4f * scale, 2.8f * scale, 0.9f * scale)
            game.shapes.color.set(skin.r * 0.88f, skin.g * 0.88f, skin.b * 0.88f, alpha)
            game.shapes.circle(cx - 4.0f * scale, headCy + 0.8f * scale, 1.6f * scale, 8)
            game.shapes.circle(cx + 4.0f * scale, headCy + 0.8f * scale, 1.6f * scale, 8)
        } else {
            game.shapes.color.set(0.07f, 0.07f, 0.09f, alpha)
            game.shapes.circle(cx - 3.6f * scale, headCy + 0.8f * scale, 1.2f * scale, 8)
            game.shapes.circle(cx + 3.6f * scale, headCy + 0.8f * scale, 1.2f * scale, 8)
        }
    }

    private fun drawStar(
        cx: Float, cy: Float, rOut: Float, rIn: Float,
        points: Int, rotation: Float, color: Color, alpha: Float
    ) {
        if (alpha <= 0.004f || rOut <= 0.5f) return
        game.shapes.color.set(color.r, color.g, color.b, alpha)
        val step = (PI / points).toFloat()
        var prevX = cx + cos(rotation) * rOut
        var prevY = cy + sin(rotation) * rOut
        for (i in 1..points * 2) {
            val ang = rotation + step * i
            val rad = if (i % 2 == 0) rOut else rIn
            val x = cx + cos(ang) * rad
            val y = cy + sin(ang) * rad
            game.shapes.triangle(cx, cy, prevX, prevY, x, y)
            prevX = x; prevY = y
        }
    }

    private fun drawLeagueEmblem(cx: Float, cy: Float, r: Float, team: Team, alpha: Float) {
        if (alpha <= 0.004f || r <= 1f) return
        val gold = Palette.ACCENT_GOLD
        game.shapes.color.set(0f, 0f, 0f, 0.22f * alpha)
        game.shapes.circle(cx, cy - 2.5f, r + 2f, 40)
        game.shapes.color.set(gold.r, gold.g, gold.b, alpha)
        game.shapes.circle(cx, cy, r, 44)
        game.shapes.color.set(gold.r * 0.55f, gold.g * 0.50f, gold.b * 0.28f, alpha)
        game.shapes.circle(cx, cy, r * 0.94f, 44)
        game.shapes.color.set(0.09f, 0.11f, 0.22f, alpha)
        game.shapes.circle(cx, cy, r * 0.87f, 44)
        game.shapes.color.set(gold.r, gold.g, gold.b, alpha * 0.95f)
        game.shapes.circle(cx, cy, r * 0.80f, 44)
        game.shapes.color.set(0.075f, 0.09f, 0.19f, alpha)
        game.shapes.circle(cx, cy, r * 0.76f, 44)

        for (i in 0 until 10) {
            val ang = PI * 2.0 * i / 10.0 - PI / 2.0
            val dx = cx + cos(ang).toFloat() * r * 0.835f
            val dy = cy + sin(ang).toFloat() * r * 0.835f
            game.shapes.color.set(1f, 1f, 1f, 0.85f * alpha)
            game.shapes.circle(dx, dy, r * 0.045f, 8)
        }

        // shield
        val sw = r * 0.56f
        val yTop = cy + r * 0.34f
        val yMid = cy - r * 0.08f
        val yBot = cy - r * 0.46f
        val sec = team.secondary
        val sr = 0.25f + sec.r * 0.70f
        val sg = 0.25f + sec.g * 0.70f
        val sb = 0.25f + sec.b * 0.70f

        game.shapes.color.set(0f, 0f, 0f, 0.25f * alpha)
        game.shapes.rect(cx - sw / 2f + 1f, yMid - 1f, sw, yTop - yMid)
        game.shapes.triangle(cx - sw / 2f + 1f, yMid - 1f, cx + sw / 2f + 1f, yMid - 1f, cx + 1f, yBot - 1f)

        game.shapes.color.set(sr, sg, sb, alpha)
        game.shapes.rect(cx - sw / 2f, yMid, sw, yTop - yMid)
        game.shapes.triangle(cx - sw / 2f, yMid, cx + sw / 2f, yMid, cx, yBot)

        // team band
        val pri = team.primary
        game.shapes.color.set(pri.r * 0.8f, pri.g * 0.8f, pri.b * 0.8f, alpha)
        game.shapes.rect(cx - sw / 2f + 3f, cy - r * 0.02f, sw - 6f, r * 0.07f)

        drawStar(cx, cy + r * 0.13f, r * 0.17f, r * 0.075f, 5, (PI / 2.0).toFloat(), gold, alpha)
    }

    // ═══════════════════════════════════════════════════════
    // CONNECTORS + PLAYERS
    // ═══════════════════════════════════════════════════════
    private fun drawConnectors(
        pitch: Rectangle, pairs: List<Pair<FormPos, Player>>,
        team: Team, tt: Float, teamAlpha: Float, pulse: Float
    ) {
        if (pairs.isEmpty() || teamAlpha <= 0.004f) return
        val n = pairs.size
        val layers = IntArray(n)
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        pairs.forEachIndexed { i, pair ->
            layers[i] = roleLayer(pair.first.role)
            val (cx, by) = playerPos(pitch, pair.first)
            xs[i] = cx
            ys[i] = by + 30f
        }
        for (i in 0 until n) {
            val L = layers[i]
            if (L == 0) continue
            var bestJ = -1; var bestD = Float.MAX_VALUE
            for (j in 0 until n) {
                if (layers[j] < L) {
                    val dx = xs[j] - xs[i]; val dy = ys[j] - ys[i]
                    val d = dx * dx + dy * dy
                    if (d < bestD) { bestD = d; bestJ = j }
                }
            }
            if (bestJ < 0) continue
            val lt = local(tt, R_PLAYER_START + i * R_PLAYER_STAGGER, R_PLAYER_DUR)
            val e = easeOutCubic(lt)
            if (e <= 0f) continue
            val a = (0.22f + 0.20f * pulse) * e * teamAlpha
            game.shapes.color.set(
                0.30f + team.primary.r * 0.25f,
                0.36f + team.primary.g * 0.25f,
                0.52f + team.primary.b * 0.25f,
                a
            )
            game.shapes.rectLine(xs[bestJ], ys[bestJ], xs[i], ys[i], 2.2f + pulse * 0.8f)
        }
    }

    private data class CardGeo(
        val x: Float, val y: Float, val w: Float, val h: Float,
        val textX: Float, val textBaselineY: Float,
        val badgeX: Float, val badgeY: Float, val badgeW: Float, val badgeH: Float,
        val cX: Float, val cY: Float
    )

    private fun cardGeo(cx: Float, baseY: Float, p: Player, isCaptain: Boolean): CardGeo {
        val label = "${p.number} ${surname(p.name)}"
        val textW = measureText(label, 0.46f)
        val padL = if (isCaptain) 25f else 10f
        val badgeW = 27f; val badgeH = 18f
        val cardH = 25f
        val cardW = padL + textW + 8f + badgeW + 4f
        val cardX = cx - cardW / 2f
        val cardY = baseY - cardH - 7f
        val badgeX = cardX + cardW - badgeW - 3f
        val badgeY = cardY + (cardH - badgeH) / 2f
        return CardGeo(
            cardX, cardY, cardW, cardH,
            cardX + padL, cardY + 18.2f,
            badgeX, badgeY, badgeW, badgeH,
            cardX + 12.2f, cardY + cardH / 2f
        )
    }

    private fun drawPlayersFills(
        pitch: Rectangle, pairs: List<Pair<FormPos, Player>>,
        team: Team, tt: Float, teamAlpha: Float, pulse: Float, captain: Player?
    ) {
        if (teamAlpha <= 0.004f) return
        pairs.forEachIndexed { i, (slot, p) ->
            val lt = local(tt, R_PLAYER_START + i * R_PLAYER_STAGGER, R_PLAYER_DUR)
            if (lt <= 0f) return@forEachIndexed
            val eased = easeOutCubic(lt)
            val bounce = easeOutBack(lt.coerceIn(0f, 1f))
            val scale = 0.50f + 0.50f * bounce
            val alphaP = eased * teamAlpha
            if (alphaP <= 0.004f) return@forEachIndexed
            val yOff = (1f - eased) * -26f
            val (cx, by) = playerPos(pitch, slot)
            val py = by + yOff
            val isGK = roleOf(slot.role) == "GK" || roleOf(p.position) == "GK"
            val isCap = captain != null && p.name == captain.name && p.number == captain.number

            drawPortrait(cx, py, scale, p, team, alphaP, isGK, isCap, pulse)

            val cardT = local(lt, 0.22f, 1.0f)
            val cardE = easeOutCubic(cardT)
            val cardA = cardE * teamAlpha
            if (cardA > 0.004f) {
                val slide = (1f - cardE) * 6f
                val g = cardGeo(cx, py - slide, p, isCap)
                game.shapes.color.set(0f, 0f, 0f, 0.22f * cardA)
                roundRect(g.x, g.y - 2.5f, g.w, g.h, 6.5f)
                if (isCap) {
                    val gold = Palette.ACCENT_GOLD
                    game.shapes.color.set(gold.r, gold.g, gold.b, (0.80f + 0.20f * pulse) * cardA)
                    roundRect(g.x - 1.8f, g.y - 1.8f, g.w + 3.6f, g.h + 3.6f, 8f)
                }
                game.shapes.color.set(1f, 1f, 1f, 0.95f * cardA)
                roundRect(g.x, g.y, g.w, g.h, 6.5f)
                game.shapes.color.set(0f, 0f, 0f, 0.10f * cardA)
                game.shapes.rect(g.x + 4f, g.y, g.w - 8f, 1.2f)

                val rc = ratingColor(p.effectiveRating)
                game.shapes.color.set(rc.r, rc.g, rc.b, cardA)
                roundRect(g.badgeX, g.badgeY, g.badgeW, g.badgeH, 5.5f)
                game.shapes.color.set(1f, 1f, 1f, 0.25f * cardA)
                game.shapes.rect(g.badgeX + 3f, g.badgeY + g.badgeH - 2.6f, g.badgeW - 6f, 1.3f)
                game.shapes.color.set(0f, 0f, 0f, 0.10f * cardA)
                game.shapes.rect(g.badgeX - 4f, g.y + 4f, 1.2f, g.h - 8f)

                if (isCap) {
                    val gold = Palette.ACCENT_GOLD
                    game.shapes.color.set(gold.r, gold.g, gold.b, cardA)
                    game.shapes.circle(g.cX, g.cY, 8f, 16)
                }
            }
        }
    }

    private fun drawPlayersTexts(
        pitch: Rectangle, pairs: List<Pair<FormPos, Player>>,
        tt: Float, teamAlpha: Float, captain: Player?
    ) {
        if (teamAlpha <= 0.004f) return
        pairs.forEachIndexed { i, (slot, p) ->
            val lt = local(tt, R_PLAYER_START + i * R_PLAYER_STAGGER, R_PLAYER_DUR)
            if (lt <= 0f) return@forEachIndexed
            val eased = easeOutCubic(lt)
            val yOff = (1f - eased) * -26f
            val (cx, by) = playerPos(pitch, slot)
            val py = by + yOff
            val isCap = captain != null && p.name == captain.name && p.number == captain.number
            val cardT = local(lt, 0.22f, 1.0f)
            val cardE = easeOutCubic(cardT)
            val cardA = cardE * teamAlpha
            if (cardA <= 0.004f) return@forEachIndexed
            val slide = (1f - cardE) * 6f
            val g = cardGeo(cx, py - slide, p, isCap)
            val label = "${p.number} ${surname(p.name)}"
            drawLeft(label, g.textX, g.textBaselineY, 0.46f, Color(0.07f, 0.08f, 0.12f, cardA))
            val rT = local(lt, 0.30f, 0.75f)
            val shown = (p.effectiveRating * easeOutCubic(rT)).roundToInt()
            val tc = ratingTextColor(p.effectiveRating)
            drawCentered(shown.toString(), g.badgeX + g.badgeW / 2f, g.badgeY + g.badgeH / 2f + 4.6f, 0.38f,
                Color(tc.r, tc.g, tc.b, cardA))
            if (isCap) {
                drawCentered("C", g.cX, g.cY + 4f, 0.36f, Color(0.12f, 0.09f, 0.02f, cardA))
            }
        }
    }

    private fun drawPortrait(
        cx: Float, baseY: Float, scale: Float, p: Player, team: Team,
        alpha: Float, isGK: Boolean, isCaptain: Boolean, pulse: Float
    ) {
        if (alpha <= 0.004f || scale <= 0.004f) return
        val skin = skinFor(p)
        val hair = hairFor(p)
        val style = hairStyleFor(p)
        val hash = abs(p.name.hashCode())
        val hasBeard = (hash / 19) % 4 == 0

        val jersey: Color = if (isGK) gkKit else team.primary
        val collar: Color = if (isGK) gkCollar else team.secondary
        val sleeve: Color = if (isGK) gkSleeve else team.primary

        val bodyW = 46f * scale
        val bodyH = 24f * scale
        val headR = 15.5f * scale

        // shadow
        game.shapes.color.set(0f, 0f, 0f, 0.20f * alpha)
        game.shapes.ellipse(cx - bodyW * 0.68f, baseY - 6f * scale, bodyW * 1.36f, 11f * scale, 20)

        // captain glow
        if (isCaptain) {
            val g = Palette.ACCENT_GOLD
            game.shapes.color.set(g.r, g.g, g.b, (0.20f + 0.25f * pulse) * alpha)
            game.shapes.ellipse(cx - bodyW * 0.85f, baseY - 8f * scale, bodyW * 1.70f, 14f * scale, 20)
        }

        // sleeves
        val slW = 8f * scale
        val slY = baseY + bodyH * 0.36f
        val slH = bodyH * 0.48f
        game.shapes.color.set(sleeve.r * 0.92f, sleeve.g * 0.92f, sleeve.b * 0.92f, alpha)
        roundRect(cx - bodyW / 2f - slW + 0.5f, slY, slW, slH, 3f * scale)
        roundRect(cx + bodyW / 2f - 0.5f, slY, slW, slH, 3f * scale)

        // body
        game.shapes.color.set(jersey.r, jersey.g, jersey.b, alpha)
        roundRect(cx - bodyW / 2f, baseY, bodyW, bodyH, 8f * scale)
        game.shapes.color.set(0f, 0f, 0f, 0.10f * alpha)
        game.shapes.rect(cx - bodyW / 2f + 4f * scale, baseY, bodyW - 8f * scale, bodyH * 0.22f)
        game.shapes.color.set(1f, 1f, 1f, 0.12f * alpha)
        game.shapes.rect(cx - bodyW / 2f + 5f * scale, baseY + bodyH - 4f * scale, bodyW - 10f * scale, 2.2f * scale)

        // sleeve cuffs
        game.shapes.color.set(collar.r, collar.g, collar.b, alpha)
        game.shapes.rect(cx - bodyW / 2f - slW + 1f, slY + 1f * scale, slW - 2f, 2.4f * scale)
        game.shapes.rect(cx + bodyW / 2f + 1f, slY + 1f * scale, slW - 2f, 2.4f * scale)

        // collar V
        game.shapes.color.set(collar.r, collar.g, collar.b, alpha)
        game.shapes.triangle(cx - 6f * scale, baseY + bodyH, cx + 6f * scale, baseY + bodyH, cx, baseY + bodyH - 8f * scale)

        // neck
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.rect(cx - 4.5f * scale, baseY + bodyH - 2f * scale, 9f * scale, 8f * scale)

        // head
        val headCy = baseY + bodyH + headR * 0.90f + 2.5f * scale
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.circle(cx, headCy, headR, 24)
        game.shapes.circle(cx - headR * 0.98f, headCy, 3f * scale, 8)
        game.shapes.circle(cx + headR * 0.98f, headCy, 3f * scale, 8)

        // hair cap (lifted so face stays visible)
        game.shapes.color.set(hair.r, hair.g, hair.b, alpha)
        val hairCy = headCy + headR * 0.30f
        when (style) {
            0 -> game.shapes.arc(cx, hairCy, headR * 0.98f, 0f, 180f, 14)
            1 -> {} // bald
            2 -> game.shapes.arc(cx, hairCy + 1f * scale, headR * 1.12f, 10f, 160f, 16)
            3 -> {
                game.shapes.arc(cx, hairCy, headR * 1.0f, 0f, 180f, 14)
                game.shapes.rect(cx - headR, hairCy - 4f * scale, 4f * scale, 11f * scale)
                game.shapes.rect(cx + headR - 4f * scale, hairCy - 4f * scale, 4f * scale, 11f * scale)
            }
            4 -> game.shapes.arc(cx, hairCy + 1f * scale, headR * 0.96f, 0f, 180f, 14)
            else -> game.shapes.arc(cx, hairCy + 2f * scale, headR * 1.26f, 0f, 180f, 16)
        }

        // beard
        if (hasBeard && style != 1) {
            game.shapes.color.set(hair.r, hair.g, hair.b, 0.80f * alpha)
            game.shapes.arc(cx, headCy - 1.2f * scale, headR * 0.88f, 180f, 180f, 14)
        }

        // brows
        game.shapes.color.set(hair.r * 0.8f, hair.g * 0.8f, hair.b * 0.8f, 0.85f * alpha)
        game.shapes.rect(cx - 7.2f * scale, headCy + 3.0f * scale, 5.2f * scale, 1.2f * scale)
        game.shapes.rect(cx + 2.0f * scale, headCy + 3.0f * scale, 5.2f * scale, 1.2f * scale)

        // eyes
        game.shapes.color.set(0.07f, 0.07f, 0.09f, alpha)
        game.shapes.circle(cx - 4.6f * scale, headCy + 0.7f * scale, 1.45f * scale, 8)
        game.shapes.circle(cx + 4.6f * scale, headCy + 0.7f * scale, 1.45f * scale, 8)

        // captain armband
        if (isCaptain) {
            val g = Palette.ACCENT_GOLD
            game.shapes.color.set(g.r, g.g, g.b, alpha)
            game.shapes.rect(cx - bodyW / 2f - slW + 1f, slY + slH * 0.45f, slW - 2f, 3.2f * scale)
        }
    }

    // ═══════════════════════════════════════════════════════
    // KICK OFF / SKIP
    // ═══════════════════════════════════════════════════════
    private fun drawKickoffFills(w: Float) {
        val raw = local(animTime, T_KICKOFF_START, T_KICKOFF_DUR)
        if (raw <= 0.001f) return
        val e = easeOutCubic(raw)
        val a = e
        val pressed = pressedId == "kick" && animTime >= T_TOTAL
        val bw = 280f; val bh = 58f
        val bx = (w - bw) / 2f
        val by = 16f - (1f - e) * 16f - if (pressed) 2f else 0f
        val cy = by + bh / 2f
        val pulse = 0.5f + 0.5f * sin(animTime * 3.2f)

        for (i in 0 until 3) {
            val grow = 4f + i * 4f
            game.shapes.color.set(0.20f, 0.95f, 0.50f, 0.10f * (1f - i / 3f) * (0.6f + 0.4f * pulse) * a)
            roundRect(bx - grow, by - grow, bw + grow * 2f, bh + grow * 2f, 16f + grow)
        }
        game.shapes.color.set(0f, 0f, 0f, 0.35f * a)
        roundRect(bx, by - 4f, bw, bh, 14f)

        game.shapes.color.set(0.10f, 0.56f, 0.26f, a)
        roundRect(bx, by, bw, bh, 14f)

        val upH = bh * 0.55f
        val topY = by + bh - 14f
        val cutY = by + bh - upH
        game.shapes.color.set(0.26f, 0.88f, 0.46f, a)
        game.shapes.rect(bx, cutY, bw, topY - cutY)
        game.shapes.rect(bx + 14f, topY, bw - 28f, 14f)
        game.shapes.arc(bx + 14f, topY, 14f, 90f, 90f, 8)
        game.shapes.arc(bx + bw - 14f, topY, 14f, 0f, 90f, 8)

        game.shapes.color.set(1f, 1f, 1f, 0.28f * a)
        game.shapes.rect(bx + 18f, by + bh - 5f, bw - 36f, 2.2f)

        if (pressed) {
            game.shapes.color.set(0f, 0f, 0f, 0.14f * a)
            roundRect(bx, by, bw, bh, 14f)
        }

        val tw = measureText("KICK OFF", 0.78f)
        val tx = w / 2f - tw / 2f - 20f
        game.shapes.color.set(1f, 1f, 1f, a)
        game.shapes.triangle(tx, cy - 7f, tx, cy + 9f, tx + 12f, cy + 1f)
    }

    private fun drawKickoffTexts(w: Float) {
        val raw = local(animTime, T_KICKOFF_START, T_KICKOFF_DUR)
        if (raw <= 0.001f) return
        val e = easeOutCubic(raw); val a = e
        val pressed = pressedId == "kick" && animTime >= T_TOTAL
        val bw = 280f; val bh = 58f
        val bx = (w - bw) / 2f
        val by = 16f - (1f - e) * 16f - if (pressed) 2f else 0f
        drawCentered("KICK OFF", w / 2f, by + bh / 2f + 9f, 0.78f, Color(1f, 1f, 1f, a))
    }

    private fun drawSkipFills(w: Float) {
        if (animTime >= T_TOTAL) return
        val pressed = pressedId == "skip"
        val x = w - 140f; val y = 10f - if (pressed) 2f else 0f
        val bw = 128f; val bh = 38f
        drawGlassPanel(x, y, bw, bh, 10f, 0.07f, 0.09f, 0.14f, 0.88f, 0.30f)
        val prog = (animTime / T_TOTAL).coerceIn(0f, 1f)
        if (prog > 0.01f) {
            val g = Palette.ACCENT_GOLD
            game.shapes.color.set(g.r, g.g, g.b, 0.85f)
            game.shapes.rect(x + 6f, y + 4f, (bw - 12f) * prog, 2.5f)
        }
    }

    private fun drawSkipTexts(w: Float) {
        if (animTime >= T_TOTAL) return
        val pressed = pressedId == "skip"
        val x = w - 140f; val y = 10f - if (pressed) 2f else 0f
        val bw = 128f; val bh = 38f
        drawCentered("SKIP >>", x + bw / 2f, y + bh / 2f + 5f, 0.46f, Color(1f, 1f, 1f, 0.92f))
    }

    // ═══════════════════════════════════════════════════════
    // TEXT HELPERS
    // ═══════════════════════════════════════════════════════
    private fun measureText(text: String, scale: Float): Float {
        game.font.data.setScale(scale)
        layout.setText(game.font, text)
        val w = layout.width
        game.font.data.setScale(1f)
        return w
    }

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
