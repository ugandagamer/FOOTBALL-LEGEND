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

    // ── Animation timeline (seconds) ────────────────────────
    private var animTime = 0f
    private var skipped = false

    private val T_SIDEBAR_IN = 0.40f
    private val T_BANNER_IN = 0.40f
    private val T_BANNER_START = 0.10f

    private val T_HOME_PLAYER_START = 0.50f
    private val T_PLAYER_STAGGER = 0.10f
    private val T_PLAYER_DUR = 2.00f  // each portrait animates for 2s

    private val T_HOME_FADE_START = 4.20f
    private val T_HOME_FADE_END = 4.50f

    private val T_AWAY_FADE_START = 4.50f
    private val T_AWAY_FADE_END = 4.80f

    private val T_AWAY_PLAYER_START = 5.00f

    private val T_KICKOFF_START = 9.00f
    private val T_KICKOFF_DUR = 0.40f

    private val T_TOTAL = 9.40f

    // ── Input ──────────────────────────────────────────────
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

    // ── Layout constants ───────────────────────────────────
    private val HEADER_H = 40f
    private val SIDEBAR_W = 220f
    private val BANNER_H = 60f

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
                // Skip button (bottom-right)
                val skipRect = Rectangle(w - 130f, 8f, 120f, 34f)
                if (animTime < T_TOTAL && skipRect.contains(tmp.x, tmp.y)) {
                    downAction = { skipped = true; animTime = T_TOTAL }
                    pressedId = "skip"
                    return true
                }
                // Kickoff button (bottom-center, after reveal)
                if (animTime >= T_TOTAL) {
                    val bw = 260f; val bh = 55f
                    val bx = (w - bw) / 2f; val by = 20f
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
    // EASING
    // ═══════════════════════════════════════════════════════
    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f; val x = t - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }
    private fun easeInOut(t: Float): Float =
        if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).let { it * it } / 2f

    private fun local(t: Float, start: Float, dur: Float): Float {
        if (t <= start) return 0f
        if (t >= start + dur) return 1f
        return (t - start) / dur
    }

    // ═══════════════════════════════════════════════════════
    // PLAYER HELPERS
    // ═══════════════════════════════════════════════════════
    private fun skinFor(p: Player): Color {
        val idx = abs(p.name.hashCode()) % skinPalette.size
        return skinPalette[idx]
    }
    private fun hairFor(p: Player): Color {
        val idx = abs(p.name.hashCode() / 7) % hairPalette.size
        return hairPalette[idx]
    }
    private fun hairStyleFor(p: Player): Int {
        return abs(p.name.hashCode() / 13) % 4
    }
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

    private fun playerPos(pitch: Rectangle, slot: FormPos): Pair<Float, Float> {
        val padX = 80f; val padY = 80f
        val sx = pitch.x + padX + slot.y * (pitch.width - padX * 2f)
        val sy = pitch.y + pitch.height - padY - slot.x * (pitch.height - padY * 2f)
        return sx to sy
    }

    // ═══════════════════════════════════════════════════════
    // RENDER
    // ═══════════════════════════════════════════════════════
    override fun render(delta: Float) {
        if (!skipped) animTime += delta
        else animTime = T_TOTAL

        Gdx.gl.glClearColor(0.06f, 0.07f, 0.09f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        game.camera.update()
        val proj = game.camera.combined
        game.shapes.projectionMatrix = proj
        game.batch.projectionMatrix = proj

        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val b = bounds()

        // Determine phase / current team / alphas
        val homeAlpha = when {
            animTime < 0.3f -> animTime / 0.3f
            animTime < T_HOME_FADE_START -> 1f
            animTime < T_HOME_FADE_END -> 1f - (animTime - T_HOME_FADE_START) / (T_HOME_FADE_END - T_HOME_FADE_START)
            else -> 0f
        }
        val awayAlpha = when {
            animTime < T_AWAY_FADE_START -> 0f
            animTime < T_AWAY_FADE_END -> (animTime - T_AWAY_FADE_START) / (T_AWAY_FADE_END - T_AWAY_FADE_START)
            else -> 1f
        }
        val kickoffAlpha = ((animTime - T_KICKOFF_START) / T_KICKOFF_DUR).coerceIn(0f, 1f)

        val showingTeam: Team
        val showingForm: Formation
        val showingPairs: List<Pair<FormPos, Player>>
        val showingBench: List<Player>
        val showingAlpha: Float
        val showingPlayerStart: Float
        val teamIndexLabel: String

        if (awayAlpha > 0f || animTime >= T_AWAY_FADE_START) {
            showingTeam = aTeam; showingForm = aForm; showingPairs = aPairs; showingBench = aBench
            showingAlpha = awayAlpha; showingPlayerStart = T_AWAY_PLAYER_START
            teamIndexLabel = "TEAM 2 OF 2"
        } else {
            showingTeam = hTeam; showingForm = hForm; showingPairs = hPairs; showingBench = hBench
            showingAlpha = homeAlpha; showingPlayerStart = T_HOME_PLAYER_START
            teamIndexLabel = "TEAM 1 OF 2"
        }

        // Sliding offsets
        val sidebarOffX = -(1f - easeOutCubic((animTime / T_SIDEBAR_IN).coerceIn(0f, 1f))) * SIDEBAR_W
        val bannerOffY = (1f - easeOutCubic(local(animTime, T_BANNER_START, T_BANNER_IN))) * BANNER_H

        // ═════ FILLED PASS ═════
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        drawBackground(w, h)
        drawPitchFill(Rectangle(b.pitchX, b.pitchY, b.pitchW, b.pitchH))
        drawSidebarFill(b, sidebarOffX, showingTeam, showingBench, showingAlpha, animTime)
        drawBannerFill(b.bannerX, b.bannerY + bannerOffY, b.bannerW, b.bannerH, showingTeam, showingAlpha)
        drawHeaderFill(w, b.headerY, b.headerH)
        // Portraits
        val pitchRect = Rectangle(b.pitchX, b.pitchY, b.pitchW, b.pitchH)
        drawPlayersFill(pitchRect, showingPairs, showingTeam, showingPlayerStart, showingAlpha)
        // Kickoff + skip buttons
        drawKickoffFill(w, kickoffAlpha)
        drawSkipFill(w, h)
        game.shapes.end()

        // ═════ LINE PASS ═════
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        drawPitchLines(Rectangle(b.pitchX, b.pitchY, b.pitchW, b.pitchH))
        drawBannerOutline(b.bannerX, b.bannerY + bannerOffY, b.bannerW, b.bannerH, showingAlpha)
        drawKickoffOutline(w, kickoffAlpha)
        game.shapes.end()

        // ═════ TEXT PASS ═════
        game.batch.begin()
        drawHeaderText(w, b.headerY + b.headerH, teamIndexLabel)
        drawBannerText(b.bannerX, b.bannerY + bannerOffY, b.bannerW, b.bannerH, showingTeam, showingAlpha)
        drawSidebarText(b, sidebarOffX, showingTeam, showingBench, showingAlpha)
        drawPlayersText(pitchRect, showingPairs, showingPlayerStart, showingAlpha)
        drawKickoffText(w, kickoffAlpha)
        drawSkipText(w, h)
        game.batch.end()
    }

    // ═══════════════════════════════════════════════════════
    // BACKGROUND / HEADER / BANNER
    // ═══════════════════════════════════════════════════════
    private fun drawBackground(w: Float, h: Float) {
        game.shapes.color.set(0.88f, 0.88f, 0.90f, 1f)
        game.shapes.rect(0f, 0f, w, h)
    }

    private fun drawHeaderFill(w: Float, headerY: Float, headerH: Float) {
        game.shapes.color.set(0.05f, 0.06f, 0.09f, 1f)
        game.shapes.rect(0f, headerY, w, headerH)
        game.shapes.color.set(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, 1f)
        game.shapes.rect(0f, headerY, w, 1.5f)
    }

    private fun drawHeaderText(w: Float, headerTopY: Float, teamIndex: String) {
        val cy = headerTopY - 16f
        drawLeft("PRE-MATCH LINEUP", 16f, cy, 0.55f, Palette.ACCENT_GOLD)
        drawCentered(competition, w / 2f, cy, 0.55f, Color(1f, 1f, 1f, 0.9f))
        drawRight(teamIndex, w - 16f, cy, 0.50f, Color(1f, 1f, 1f, 0.65f))
    }

    private fun drawBannerFill(x: Float, y: Float, w: Float, h: Float, team: Team, alpha: Float) {
        if (alpha <= 0f) return
        val base = team.primary
        val steps = 12
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val r = base.r * 0.42f * (1f - t * 0.35f)
            val g = base.g * 0.42f * (1f - t * 0.35f)
            val b = base.b * 0.42f * (1f - t * 0.35f)
            game.shapes.color.set(r, g, b, alpha)
            game.shapes.rect(x, y + h * i / steps, w, h / steps + 1f)
        }
    }

    private fun drawBannerOutline(x: Float, y: Float, w: Float, h: Float, alpha: Float) {
        if (alpha <= 0f) return
        game.shapes.color.set(1f, 1f, 1f, 0.15f * alpha)
        game.shapes.rect(x, y, w, h)
    }

    private fun drawBannerText(x: Float, y: Float, w: Float, h: Float, team: Team, alpha: Float) {
        if (alpha <= 0f) return
        drawLeft(team.name.uppercase(), x + 24f, y + h / 2f + 8f, 0.95f,
            Color(1f, 1f, 1f, alpha))
        // small formation label right side
        drawRight("OVR ${team.overall}", x + w - 24f, y + h / 2f + 8f, 0.6f,
            Color(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, alpha))
    }

    // ═══════════════════════════════════════════════════════
    // PITCH
    // ═══════════════════════════════════════════════════════
    private fun drawPitchFill(r: Rectangle) {
        // light grey pitch
        game.shapes.color.set(0.86f, 0.86f, 0.88f, 1f)
        game.shapes.rect(r.x, r.y, r.width, r.height)
        // subtle top-down gradient
        val steps = 8
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            game.shapes.color.set(0f, 0f, 0f, 0.03f * (1f - t))
            game.shapes.rect(r.x, r.y + r.height * i / steps, r.width, r.height / steps + 1f)
        }
    }

    private fun drawPitchLines(r: Rectangle) {
        game.shapes.color.set(1f, 1f, 1f, 0.95f)
        // outer box
        game.shapes.rect(r.x, r.y, r.width, r.height)
        // halfway
        game.shapes.line(r.x, r.y + r.height / 2f, r.x + r.width, r.y + r.height / 2f)
        // center circle
        game.shapes.circle(r.x + r.width / 2f, r.y + r.height / 2f, 58f, 40)
        // penalty boxes top/bottom
        val pbW = r.width * 0.42f
        val pbH = r.height * 0.18f
        game.shapes.rect(r.x + (r.width - pbW) / 2f, r.y + r.height - pbH, pbW, pbH)
        game.shapes.rect(r.x + (r.width - pbW) / 2f, r.y, pbW, pbH)
        // goal boxes
        val gbW = r.width * 0.20f
        val gbH = r.height * 0.07f
        game.shapes.rect(r.x + (r.width - gbW) / 2f, r.y + r.height - gbH, gbW, gbH)
        game.shapes.rect(r.x + (r.width - gbW) / 2f, r.y, gbW, gbH)
    }

    // ═══════════════════════════════════════════════════════
    // SIDEBAR (logo, manager, subs, league)
    // ═══════════════════════════════════════════════════════
    private fun drawSidebarFill(
        b: Bounds, offX: Float,
        team: Team, bench: List<Player>,
        alpha: Float, t: Float
    ) {
        val x = b.sidebarX + offX
        val y = b.sidebarY
        val w = b.sidebarW
        val h = b.sidebarH
        // Sidebar base (light grey/white)
        game.shapes.color.set(0.95f, 0.95f, 0.96f, 1f)
        game.shapes.rect(x, y, w, h)
        // Club logo circle
        drawClubCrest(x + w / 2f, y + h - 100f, 60f, team, 1f)
        // Manager bar (team primary darkened)
        val mbY = y + h - 185f
        val base = team.primary
        game.shapes.color.set(base.r * 0.45f, base.g * 0.45f, base.b * 0.45f, alpha)
        game.shapes.rect(x + 12f, mbY, w - 24f, 34f)
        // Subs green bar
        val sbY = mbY - 38f
        game.shapes.color.set(0.25f, 0.95f, 0.45f, alpha)
        game.shapes.rect(x + 12f, sbY, w - 24f, 30f)
        // Subs rows
        val rowH = 30f
        val startY = sbY - rowH
        bench.take(7).forEachIndexed { i, _ ->
            val rowY = startY - i * rowH
            // alternate light grey/white
            game.shapes.color.set(0.97f, 0.97f, 0.98f, alpha)
            game.shapes.rect(x + 12f, rowY, w - 24f, rowH - 2f)
            game.shapes.color.set(0.82f, 0.82f, 0.85f, alpha)
            game.shapes.rect(x + 12f, rowY, w - 24f, 1f)
        }
        // League badge circle
        drawLeagueBadge(x + w / 2f, y + 90f, 38f, team, alpha)
    }

    private fun drawClubCrest(cx: Float, cy: Float, r: Float, team: Team, alpha: Float) {
        // Outer white ring
        game.shapes.color.set(1f, 1f, 1f, alpha)
        game.shapes.circle(cx, cy, r + 4f, 36)
        // Team primary
        game.shapes.color.set(team.primary.r, team.primary.g, team.primary.b, alpha)
        game.shapes.circle(cx, cy, r, 36)
        // Team secondary ring
        game.shapes.color.set(team.secondary.r, team.secondary.g, team.secondary.b, alpha)
        game.shapes.circle(cx, cy, r - 8f, 36)
        // Inner primary
        game.shapes.color.set(team.primary.r, team.primary.g, team.primary.b, alpha)
        game.shapes.circle(cx, cy, r - 14f, 36)
    }

    private fun drawLeagueBadge(cx: Float, cy: Float, r: Float, team: Team, alpha: Float) {
        val g = Palette.ACCENT_GOLD
        game.shapes.color.set(g.r, g.g, g.b, alpha)
        game.shapes.circle(cx, cy, r, 32)
        game.shapes.color.set(0.20f, 0.15f, 0.05f, alpha)
        game.shapes.circle(cx, cy, r - 5f, 32)
        game.shapes.color.set(g.r, g.g, g.b, alpha)
        game.shapes.circle(cx, cy, r - 12f, 32)
    }

    private fun drawSidebarText(b: Bounds, offX: Float, team: Team, bench: List<Player>, alpha: Float) {
        val x = b.sidebarX + offX
        val y = b.sidebarY
        val w = b.sidebarW
        val h = b.sidebarH
        // Club short code
        drawCentered(team.short, x + w / 2f, y + h - 92f, 1.1f, Color(1f, 1f, 1f, alpha))
        // Manager bar text
        val mbY = y + h - 185f
        drawLeft("MANAGER", x + 18f, mbY + 26f, 0.35f,
            Color(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, alpha))
        drawLeft(team.manager, x + 18f, mbY + 10f, 0.55f, Color(1f, 1f, 1f, alpha))
        // Subs bar text
        val sbY = mbY - 38f
        drawLeft("Substitutes", x + 18f, sbY + 10f, 0.55f, Color(0.05f, 0.05f, 0.05f, alpha))
        // Subs rows text
        val rowH = 30f
        val startY = sbY - rowH
        bench.take(7).forEachIndexed { i, p ->
            val rowY = startY - i * rowH
            val label = "${p.number} ${surname(p.name)}"
            drawLeft(label, x + 20f, rowY + 20f, 0.45f, Color(0.10f, 0.10f, 0.12f, alpha))
            drawRight(p.effectiveRating.toString(), x + w - 20f, rowY + 20f, 0.42f,
                Color(0.35f, 0.35f, 0.40f, alpha))
        }
        // League badge text
        drawCentered(team.league.take(2).uppercase(), x + w / 2f, y + 84f, 0.55f,
            Color(0.20f, 0.15f, 0.05f, alpha))
    }

    // ═══════════════════════════════════════════════════════
    // PLAYERS (portraits + labels)
    // ═══════════════════════════════════════════════════════
    private fun drawPlayersFill(
        pitch: Rectangle, pairs: List<Pair<FormPos, Player>>,
        team: Team, baseStart: Float, alpha: Float
    ) {
        if (alpha <= 0f) return
        pairs.forEachIndexed { i, (slot, p) ->
            val startT = baseStart + i * T_PLAYER_STAGGER
            val lt = local(animTime, startT, T_PLAYER_DUR)
            if (lt <= 0f) return@forEachIndexed
            val eased = easeOutCubic(lt)
            val bounce = easeOutBack(lt.coerceIn(0f, 1f))
            val scale = 0.4f + 0.6f * bounce
            val pAlpha = eased * alpha
            val yOff = (1f - eased) * -34f
            val (cx, baseY) = playerPos(pitch, slot)
            drawPortrait(cx, baseY + yOff, scale, p, team, pAlpha)
            // label box
            val labelText = "${p.number} ${surname(p.name)}"
            val labelScale = 0.48f * eased
            if (labelScale > 0.05f) {
                drawLabelBox(cx, baseY + yOff, labelText, pAlpha, labelScale)
            }
        }
    }

    private fun drawPortrait(
        cx: Float, baseY: Float, scale: Float,
        p: Player, team: Team, alpha: Float
    ) {
        if (alpha <= 0.01f || scale <= 0.01f) return
        val skin = skinFor(p)
        val hair = hairFor(p)
        val style = hairStyleFor(p)
        val jersey = team.primary
        val collar = team.secondary
        val bodyH = 22f * scale
        val bodyW = 42f * scale
        val headR = 15f * scale

        // Shadow ellipse
        game.shapes.color.set(0f, 0f, 0f, 0.20f * alpha)
        game.shapes.ellipse(cx - bodyW * 0.6f, baseY - 4f * scale, bodyW * 1.2f, 10f * scale, 20)

        // Shoulders / jersey
        game.shapes.color.set(jersey.r, jersey.g, jersey.b, alpha)
        game.shapes.rect(cx - bodyW / 2f, baseY, bodyW, bodyH)
        game.shapes.circle(cx - bodyW * 0.28f, baseY + bodyH - 6f * scale, 9f * scale, 14)
        game.shapes.circle(cx + bodyW * 0.28f, baseY + bodyH - 6f * scale, 9f * scale, 14)
        game.shapes.rect(cx - bodyW * 0.28f, baseY + bodyH - 6f * scale, bodyW * 0.56f, 6f * scale)

        // Collar V
        game.shapes.color.set(collar.r, collar.g, collar.b, alpha)
        game.shapes.triangle(
            cx - 6f * scale, baseY + bodyH,
            cx + 6f * scale, baseY + bodyH,
            cx, baseY + bodyH - 8f * scale
        )

        // Neck
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.rect(cx - 4.5f * scale, baseY + bodyH - 2f * scale, 9f * scale, 8f * scale)

        // Head
        val headCy = baseY + bodyH + headR * 0.9f + 3f * scale
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.circle(cx, headCy, headR, 22)

        // Ears
        game.shapes.circle(cx - headR * 0.95f, headCy, 3f * scale, 10)
        game.shapes.circle(cx + headR * 0.95f, headCy, 3f * scale, 10)

        // Hair
        game.shapes.color.set(hair.r, hair.g, hair.b, alpha)
        when (style) {
            0 -> { // short — top half
                game.shapes.arc(cx, headCy, headR, 0f, 180f, 14)
            }
            1 -> { // bald — nothing
            }
            2 -> { // curly / fro — bigger arc
                game.shapes.arc(cx, headCy + 2f * scale, headR * 1.15f, 10f, 160f, 16)
            }
            3 -> { // long — top + sides
                game.shapes.arc(cx, headCy, headR, 0f, 180f, 14)
                game.shapes.rect(cx - headR, headCy - 4f * scale, 4f * scale, 12f * scale)
                game.shapes.rect(cx + headR - 4f * scale, headCy - 4f * scale, 4f * scale, 12f * scale)
            }
        }

        // Eyes
        game.shapes.color.set(0.08f, 0.08f, 0.10f, alpha)
        game.shapes.circle(cx - 4.5f * scale, headCy + 1f * scale, 1.4f * scale, 8)
        game.shapes.circle(cx + 4.5f * scale, headCy + 1f * scale, 1.4f * scale, 8)
    }

    private fun drawLabelBox(cx: Float, baseY: Float, text: String, alpha: Float, scale: Float) {
        game.font.data.setScale(scale)
        layout.setText(game.font, text)
        val textW = layout.width
        game.font.data.setScale(1f)
        val boxW = textW + 16f
        val boxH = 22f * (scale / 0.48f)
        val boxY = baseY - boxH - 6f
        game.shapes.color.set(0.97f, 0.97f, 0.98f, alpha)
        game.shapes.rect(cx - boxW / 2f, boxY, boxW, boxH)
    }

    private fun drawPlayersText(
        pitch: Rectangle, pairs: List<Pair<FormPos, Player>>,
        baseStart: Float, alpha: Float
    ) {
        if (alpha <= 0f) return
        pairs.forEachIndexed { i, (slot, p) ->
            val startT = baseStart + i * T_PLAYER_STAGGER
            val lt = local(animTime, startT, T_PLAYER_DUR)
            if (lt <= 0f) return@forEachIndexed
            val eased = easeOutCubic(lt)
            val pAlpha = eased * alpha
            val yOff = (1f - eased) * -34f
            val (cx, baseY) = playerPos(pitch, slot)
            val labelText = "${p.number} ${surname(p.name)}"
            val labelScale = 0.48f * eased
            if (labelScale > 0.05f) {
                game.font.data.setScale(labelScale)
                layout.setText(game.font, labelText)
                val textW = layout.width
                val boxH = 22f * (labelScale / 0.48f)
                val boxY = baseY + yOff - boxH - 6f
                game.font.color = Color(0.10f, 0.10f, 0.12f, pAlpha)
                game.font.draw(game.batch, layout, cx - textW / 2f, boxY + boxH / 2f + 6f)
                game.font.data.setScale(1f)
            }
        }
    }

    // ═══════════════════════════════════════════════════════
    // KICK OFF / SKIP BUTTONS
    // ═══════════════════════════════════════════════════════
    private fun drawKickoffFill(w: Float, alpha: Float) {
        if (alpha <= 0f) return
        val bw = 260f; val bh = 55f
        val bx = (w - bw) / 2f
        val pressed = pressedId == "kick"
        val by = 20f - (1f - alpha) * 20f - if (pressed) 2f else 0f
        // glow pulse
        val pulse = 0.5f + 0.5f * sin(animTime * 3f)
        for (i in 0..3) {
            game.shapes.color.set(0.25f, 0.9f, 0.45f, 0.12f * (1f - i / 3f) * pulse * alpha)
            game.shapes.rect(bx - 6f - i * 4f, by - 6f - i * 4f, bw + 12f + i * 8f, bh + 12f + i * 8f)
        }
        // shadow
        game.shapes.color.set(0f, 0f, 0f, 0.35f * alpha)
        game.shapes.rect(bx + 2f, by - 4f, bw, bh)
        // button gradient
        val topC = if (pressed) Color(0.15f, 0.55f, 0.25f, 1f) else Color(0.28f, 0.88f, 0.42f, 1f)
        val botC = if (pressed) Color(0.10f, 0.40f, 0.18f, 1f) else Color(0.15f, 0.65f, 0.28f, 1f)
        val steps = 10
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            game.shapes.color.set(
                topC.r * (1 - t) + botC.r * t,
                topC.g * (1 - t) + botC.g * t,
                topC.b * (1 - t) + botC.b * t,
                alpha
            )
            game.shapes.rect(bx, by + bh * i / steps, bw, bh / steps + 1f)
        }
    }

    private fun drawKickoffOutline(w: Float, alpha: Float) {
        if (alpha <= 0f) return
        val bw = 260f; val bh = 55f
        val bx = (w - bw) / 2f
        val pressed = pressedId == "kick"
        val by = 20f - (1f - alpha) * 20f - if (pressed) 2f else 0f
        game.shapes.color.set(1f, 1f, 1f, 0.35f * alpha)
        game.shapes.rect(bx, by, bw, bh)
    }

    private fun drawKickoffText(w: Float, alpha: Float) {
        if (alpha <= 0f) return
        val bh = 55f
        val pressed = pressedId == "kick"
        val by = 20f - (1f - alpha) * 20f - if (pressed) 2f else 0f
        drawCentered("KICK OFF", w / 2f, by + bh / 2f + 8f, 0.85f, Color(1f, 1f, 1f, alpha))
    }

    private fun drawSkipFill(w: Float, h: Float) {
        if (animTime >= T_TOTAL) return
        val x = w - 130f; val y = 8f; val bw = 120f; val bh = 34f
        val pressed = pressedId == "skip"
        game.shapes.color.set(0f, 0f, 0f, if (pressed) 0.75f else 0.55f)
        game.shapes.rect(x, y - if (pressed) 2f else 0f, bw, bh)
    }

    private fun drawSkipText(w: Float, h: Float) {
        if (animTime >= T_TOTAL) return
        val pressed = pressedId == "skip"
        val y = 8f + 24f - if (pressed) 2f else 0f
        drawRight("SKIP >>", w - 20f, y, 0.5f, Color(1f, 1f, 1f, 0.9f))
    }

    // ═══════════════════════════════════════════════════════
    // TEXT HELPERS (local)
    // ═══════════════════════════════════════════════════════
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
