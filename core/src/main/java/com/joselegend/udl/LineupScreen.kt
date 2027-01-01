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

    private val allFormations: List<Formation> =
        runCatching { Db.formations }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(Db.formationByName("4-3-3"))

    private var hForm: Formation = game.playerFormation ?: Db.formationByName("4-3-3") ?: allFormations.first()
    private var aForm: Formation = Db.formationByName("4-3-3") ?: allFormations.first()

    private var hXI: List<Player> = SquadExtras.starters(hTeam, game.playerSquad)
    private val aXI: List<Player> = SquadExtras.starters(aTeam, null)
    private var hBench: List<Player> = SquadExtras.bench(hTeam, game.playerSquad)
    private val aBench: List<Player> = SquadExtras.bench(aTeam, null)

    private var hPairs: List<Pair<FormPos, Player>> = assignToFormation(hForm, hXI)
    private var aPairs: List<Pair<FormPos, Player>> = assignToFormation(aForm, aXI)

    private val competition: String = when (game.matchContext) {
        MatchContext.QUICK -> "QUICK MATCH"
        MatchContext.LEAGUE -> game.leagueState?.name ?: "LEAGUE"
        MatchContext.TOURNAMENT -> game.currentTournament?.name ?: "TOURNAMENT"
        MatchContext.MASTER_LEAGUE -> game.masterLeague?.userLeagueName ?: "MASTER LEAGUE"
    }

    // ── 30s timeline (15s home / 15s away) ──────────────────
    private val T_PHASE_2 = 15.0f
    private val T_TOTAL = 30.0f
    private val T_KICKOFF_START = 29.0f
    private val T_KICKOFF_DUR = 1.0f

    private val R_BANNER_START = 0.25f; private val R_BANNER_DUR = 0.70f
    private val R_CREST_START = 0.30f; private val R_CREST_DUR = 0.70f
    private val R_MGR_START = 0.50f; private val R_MGR_DUR = 0.70f
    private val R_LEAGUE_START = 0.65f; private val R_LEAGUE_DUR = 0.70f
    private val R_PLAYER_START = 1.70f
    private val R_PLAYER_STAGGER = 0.82f
    private val R_PLAYER_DUR = 1.45f
    private val R_BENCH_HDR_START = 10.50f; private val R_BENCH_HDR_DUR = 0.45f
    private val R_BENCH_START = 10.85f
    private val R_BENCH_STAGGER = 0.30f
    private val R_BENCH_DUR = 0.45f
    private val R_SUMMARY_START = 12.1f; private val R_SUMMARY_END = 14.1f
    private val R_FADE_OUT_START = 14.60f; private val R_FADE_OUT_END = 15.0f

    // ── State ───────────────────────────────────────────────
    private var animTime = 0f
    private var skipped = false
    private var formSwitchFlash = 0f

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

    private val rateGold = Color(0.98f, 0.82f, 0.26f, 1f)
    private val rateGreen = Color(0.20f, 0.84f, 0.48f, 1f)
    private val rateCyan = Color(0.22f, 0.72f, 0.96f, 1f)
    private val rateSlate = Color(0.55f, 0.60f, 0.70f, 1f)
    private val rateDark = Color(0.13f, 0.09f, 0.02f, 1f)
    private val rateWhite = Color(1f, 1f, 1f, 1f)

    // ── Layout constants ───────────────────────────────────
    private val HEADER_H = 50f
    private val LEFT_W = 316f
    private val RIGHT_W = 292f

    // ═══════════════════════════════════════════════════════
    // LIFECYCLE
    // ═══════════════════════════════════════════════════════
    override fun show() {
        animTime = 0f
        skipped = false
        formSwitchFlash = 0f
        syncCommittedMasterLeagueLineup()

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y
                touchMoved = false
                downAction = null
                pressedId = null
                val w = viewport.worldWidth
                val b = bounds()

                val skipRect = Rectangle(w - 148f, 10f, 136f, 40f)
                if (animTime < T_TOTAL && skipRect.contains(tmp.x, tmp.y)) {
                    downAction = { skipped = true; animTime = T_TOTAL }
                    pressedId = "skip"
                    return true
                }

                if (animTime >= T_TOTAL) {
                    val kr = kickoffRect(b)
                    if (kr.contains(tmp.x, tmp.y)) {
                        downAction = { goToMatch() }
                        pressedId = "kick"
                        return true
                    }
                }

                val rightRect = Rectangle(b.rightX, 0f, b.rightW, b.headerY)
                if (rightRect.contains(tmp.x, tmp.y)) {
                    val isAway = animTime >= T_PHASE_2
                    formationChipRects(b).forEachIndexed { idx, (rect, form) ->
                        if (rect.contains(tmp.x, tmp.y)) {
                            downAction = {
                                applyFormation(form, isAway)
                                formSwitchFlash = 1f
                            }
                            pressedId = "form_$idx"
                            return true
                        }
                    }
                    val cycleRect = cycleFormationRect(b)
                    if (cycleRect.contains(tmp.x, tmp.y)) {
                        downAction = { cycleFormation(isAway); formSwitchFlash = 1f }
                        pressedId = "form_cycle"
                        return true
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

    private fun syncCommittedMasterLeagueLineup() {
        val ml = game.masterLeague ?: return
        if (game.matchContext != MatchContext.MASTER_LEAGUE) return

        val restoredLabel = BestElevenCommitter.restoreOrder(game, ml)
        val roster = ml.playerTeam.players
        if (roster.isNotEmpty()) {
            hXI = roster.take(11)
            hBench = roster.drop(11)
        }
        if (restoredLabel != null) {
            val matched = Db.formationByName(restoredLabel)
                ?: allFormations.firstOrNull { formationLabel(it) == restoredLabel }
            if (matched != null) {
                hForm = matched
                game.playerFormation = matched
            }
        }
        hPairs = assignToFormation(hForm, hXI)
    }

    private fun goToMatch() { game.setScreen(MatchScreen(game)) }

    private fun applyFormation(form: Formation, isAway: Boolean) {
        if (isAway) {
            aForm = form
            aPairs = assignToFormation(aForm, aXI)
        } else {
            hForm = form
            game.playerFormation = form
            val ml = game.masterLeague
            if (ml != null && game.matchContext == MatchContext.MASTER_LEAGUE) {
                val committed = BestElevenCommitter.commit(game, ml, form.name, saveToDisk = true)
                hXI = committed.startingEleven
                hBench = committed.bench
            }
            hPairs = assignToFormation(hForm, hXI)
        }
    }

    private fun cycleFormation(isAway: Boolean) {
        if (allFormations.isEmpty()) return
        val cur = if (isAway) aForm else hForm
        val idx = allFormations.indexOfFirst { it === cur || it == cur }.coerceAtLeast(0)
        val next = allFormations[(idx + 1) % allFormations.size]
        applyFormation(next, isAway)
    }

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

    private fun rightThemeFor(team: Team, isAway: Boolean): Color {
        val p = team.primary
        if (isAway) return Color(0.68f, 0.11f, 0.14f, 1f)
        return when {
            p.b > p.r && p.b > p.g -> Color(0.08f, 0.26f, 0.62f, 1f)
            p.g > p.r && p.g > p.b -> Color(0.07f, 0.42f, 0.24f, 1f)
            p.r > p.g + 0.15f -> Color(0.58f, 0.12f, 0.16f, 1f)
            else -> Color(0.07f, 0.17f, 0.38f, 1f)
        }
    }

    // ═══════════════════════════════════════════════════════
    // LAYOUT BOUNDS
    // ═══════════════════════════════════════════════════════
    private data class Bounds(
        val headerY: Float, val headerH: Float,
        val leftX: Float, val leftY: Float, val leftW: Float, val leftH: Float,
        val rightX: Float, val rightY: Float, val rightW: Float, val rightH: Float,
        val pitchX: Float, val pitchY: Float, val pitchW: Float, val pitchH: Float
    )

    private fun bounds(): Bounds {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val headerY = h - HEADER_H
        val leftW = LEFT_W
        val rightW = RIGHT_W
        val gap = 10f
        val pitchX = leftW + gap
        val rightX = w - rightW
        val pitchW = rightX - pitchX - gap
        val pitchY = 14f
        val pitchH = headerY - pitchY - 10f
        return Bounds(
            headerY, HEADER_H,
            0f, 0f, leftW, headerY,
            rightX, 0f, rightW, headerY,
            pitchX, pitchY, pitchW, pitchH
        )
    }

    private fun kickoffRect(b: Bounds): Rectangle =
        Rectangle(b.rightX + 14f, 14f, b.rightW - 28f, 62f)

    private fun teamCardRect(b: Bounds): Rectangle =
        Rectangle(b.rightX + 14f, b.headerY - 108f, b.rightW - 28f, 96f)

    private fun formCardRect(b: Bounds): Rectangle =
        Rectangle(b.rightX + 14f, b.headerY - 282f, b.rightW - 28f, 164f)

    private fun leagueCardRect(b: Bounds): Rectangle =
        Rectangle(b.rightX + 14f, b.headerY - 412f, b.rightW - 28f, 120f)

    private fun cycleFormationRect(b: Bounds): Rectangle =
        Rectangle(b.rightX + 22f, b.headerY - 282f + 76f, b.rightW - 44f, 34f)

    private fun formationChipRects(b: Bounds): List<Pair<Rectangle, Formation>> {
        val list = allFormations.take(4)
        if (list.isEmpty()) return emptyList()
        val innerX = b.rightX + 22f
        val innerW = b.rightW - 44f
        val chipW = (innerW - 6f) / 2f
        val chipH = 28f
        val formY = b.headerY - 282f
        return list.mapIndexed { i, f ->
            val col = i % 2
            val row = i / 2
            val x = innerX + col * (chipW + 6f)
            val y = formY + 40f - row * (chipH + 4f)
            Rectangle(x, y, chipW, chipH) to f
        }
    }

    private data class SideMetrics(
        val x: Float, val w: Float, val top: Float,
        val crestY: Float, val crestH: Float,
        val mgrY: Float, val mgrH: Float,
        val subHdrY: Float, val subHdrH: Float,
        val rowTop: Float, val rowH: Float, val rowGap: Float
    )

    private fun sideMetrics(): SideMetrics {
        val h = viewport.worldHeight
        val top = h - HEADER_H
        val x = 0f; val w = LEFT_W
        val pad = 12f
        val crestH = 122f
        val crestY = top - pad - crestH
        val mgrH = 92f
        val mgrY = crestY - 8f - mgrH
        val subHdrH = 36f
        val subHdrY = mgrY - 10f - subHdrH
        val rowH = 44f; val rowGap = 5f
        val rowTop = subHdrY - 6f
        return SideMetrics(x, w, top, crestY, crestH, mgrY, mgrH, subHdrY, subHdrH, rowTop, rowH, rowGap)
    }

    private fun playerPos(pitch: Rectangle, slot: FormPos): Pair<Float, Float> {
        val padX = 108f; val padY = 92f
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
        if (formSwitchFlash > 0f) formSwitchFlash = (formSwitchFlash - delta * 1.8f).coerceAtLeast(0f)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "lineup.png",
            fallbackColor = Color(0.035f, 0.080f, 0.055f, 1f),
            scrimAlpha = 0.52f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        val hasBgPng = ScreenArt.get("lineup.png") != null
        game.shapes.projectionMatrix = proj
        game.batch.projectionMatrix = proj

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
        val rightTheme = rightThemeFor(showingTeam, isAway)

        val pulse = if (tt >= R_SUMMARY_START && tt <= R_SUMMARY_END) {
            val u = (tt - R_SUMMARY_START) / (R_SUMMARY_END - R_SUMMARY_START)
            sin((u * PI).toFloat()).coerceAtLeast(0f)
        } else 0f

        val chromeEase = easeOutCubic(local(animTime, 0f, 0.70f))
        val sidebarOffX = -(1f - easeOutCubic(local(animTime, 0f, 0.65f))) * LEFT_W
        val rightOffX = (1f - easeOutCubic(local(animTime, 0.08f, 0.65f))) * RIGHT_W
        val pitchRect = Rectangle(b.pitchX, b.pitchY, b.pitchW, b.pitchH)

        // ═════ FILLED PASS (all ShapeRenderer calls) ═════
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        if (!hasBgPng) drawBackground(w, h)
        drawPitchStadiumFill(pitchRect, showingTeam, chromeEase)
        drawLeftPanel(side, sidebarOffX, chromeEase)
        drawLeftSideFills(side, sidebarOffX, showingTeam, showingBench, tt, teamAlpha)
        drawRightPanel(b, rightOffX, rightTheme, showingTeam, showingForm, tt, teamAlpha, isAway)
        drawConnectors(pitchRect, showingPairs, showingTeam, tt, teamAlpha, pulse + formSwitchFlash)
        drawPlayersFills(pitchRect, showingPairs, showingTeam, tt, teamAlpha, pulse + formSwitchFlash, captain)
        drawHeaderFills(w, h)
        drawKickoffFills(b, rightOffX, rightTheme, teamAlpha)
        drawSkipFills(w)
        game.shapes.end()

        // ═════ LINE PASS ═════
        game.shapes.begin(ShapeRenderer.ShapeType.Line)
        drawPitchStadiumLines(pitchRect, chromeEase)
        game.shapes.end()

        // ═════ ART + TEXT PASS ═════
        game.batch.begin()
        drawHeaderTexts(w, h, teamIndexLabel)
        drawLeftSideArtAndTexts(side, sidebarOffX, showingTeam, showingBench, tt, teamAlpha)
        drawRightSideArtAndTexts(b, rightOffX, showingTeam, showingForm, tt, teamAlpha)
        drawPlayersArtAndTexts(pitchRect, showingPairs, showingTeam, tt, teamAlpha, captain)
        drawKickoffTexts(b, rightOffX, teamAlpha)
        drawSkipTexts(w)
        game.batch.end()
    }

    // ═══════════════════════════════════════════════════════
    // GLASS / ROUNDED RECT HELPERS
    // ═══════════════════════════════════════════════════════
    private fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) {
        if (w <= 0.01f || h <= 0.01f) return
        val rad = r.coerceAtMost(min(w, h) / 2f).coerceAtLeast(0.01f)
        game.shapes.rect(x, y + rad, w, h - 2f * rad)
        game.shapes.rect(x + rad, y, w - 2f * rad, rad)
        game.shapes.rect(x + rad, y + h - rad, w - 2f * rad, rad)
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
        game.shapes.color.set(0f, 0f, 0f, shadow * alpha)
        roundRect(x, y - 3f, w, h, rad)
        game.shapes.color.set(br, bg, bb, alpha)
        roundRect(x, y, w, h, rad)
        game.shapes.color.set(1f, 1f, 1f, 0.10f * alpha)
        game.shapes.rect(x + rad, y + h - 3f, w - 2f * rad, 2f)
        game.shapes.color.set(1f, 1f, 1f, 0.30f * alpha)
        game.shapes.rect(x + rad, y + h - 1.3f, w - 2f * rad, 1.3f)
        game.shapes.color.set(0f, 0f, 0f, 0.14f * alpha)
        game.shapes.rect(x + rad, y, w - 2f * rad, 1.2f)
    }

    // ═══════════════════════════════════════════════════════
    // BACKGROUND / HEADER
    // ═══════════════════════════════════════════════════════
    private fun drawBackground(w: Float, h: Float) {
        val steps = 12
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val r = 0.035f + 0.016f * t
            val g = 0.080f - 0.022f * t
            val bl = 0.055f + 0.018f * t
            game.shapes.color.set(r, g, bl, 1f)
            game.shapes.rect(0f, h * i / steps, w, h / steps + 1f)
        }
    }

    private fun drawHeaderFills(w: Float, h: Float) {
        val headerY = h - HEADER_H
        val steps = 8
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val r = 0.042f + 0.030f * t
            val g = 0.052f + 0.036f * t
            val b = 0.078f + 0.046f * t
            game.shapes.color.set(r, g, b, 1f)
            game.shapes.rect(0f, headerY + HEADER_H * i / steps, w, HEADER_H / steps + 1f)
        }
        val cy = h - HEADER_H / 2f
        val gold = Palette.ACCENT_GOLD
        game.shapes.color.set(gold.r, gold.g, gold.b, 1f)
        game.shapes.rect(14f, cy - 11f, 4f, 22f)

        val pillTextW = measureText(competition, 0.68f)
        val pillW = pillTextW + 36f; val pillH = 30f
        val pillX = w / 2f - pillW / 2f; val pillY = cy - pillH / 2f
        drawGlassPanel(pillX, pillY, pillW, pillH, 14f, 1f, 1f, 1f, 0.075f, 0.14f)

        game.shapes.color.set(1f, 1f, 1f, 0.08f)
        game.shapes.rect(0f, headerY, w, 3f)
        val prog = (animTime / T_TOTAL).coerceIn(0f, 1f)
        game.shapes.color.set(gold.r, gold.g, gold.b, 0.96f)
        game.shapes.rect(0f, headerY, w * prog, 3f)
    }

    private fun drawHeaderTexts(w: Float, h: Float, teamIndex: String) {
        val cy = h - HEADER_H / 2f
        val gold = Palette.ACCENT_GOLD
        drawLeft("PRE-MATCH LINEUP", 26f, cy + 7f, 0.74f, Color(gold.r, gold.g, gold.b, 1f))
        drawCentered(competition, w / 2f, cy + 7f, 0.68f, Color(1f, 1f, 1f, 0.94f))
        drawRight(teamIndex, w - 20f, cy + 7f, 0.64f, Color(1f, 1f, 1f, 0.78f))
    }

    // ═══════════════════════════════════════════════════════
    // CENTER: STADIUM PITCH
    // ═══════════════════════════════════════════════════════
    private fun drawPitchStadiumFill(r: Rectangle, team: Team, chromeEase: Float) {
        if (chromeEase <= 0.004f) return
        val a = chromeEase
        val p = team.primary
        val s = team.secondary

        game.shapes.color.set(0f, 0f, 0f, 0.55f * a)
        roundRect(r.x - 4f, r.y - 7f, r.width + 8f, r.height + 10f, 12f)
        game.shapes.color.set(0.94f, 0.95f, 0.97f, a)
        roundRect(r.x - 4f, r.y - 4f, r.width + 8f, r.height + 8f, 10f)

        val steps = 16
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val mix = 0.24f + 0.20f * sin(t * PI.toFloat())
            val rC = (p.r * 0.45f + s.r * 0.15f + 0.06f) * 0.75f + mix * 0.10f
            val gC = (p.g * 0.45f + s.g * 0.15f + 0.24f) * 0.75f + mix * 0.22f
            val bC = (p.b * 0.45f + s.b * 0.15f + 0.10f) * 0.75f + mix * 0.08f
            game.shapes.color.set(rC, gC, bC, a)
            game.shapes.rect(r.x, r.y + r.height * i / steps, r.width, r.height / steps + 1f)
        }

        val bands = 10
        val bw = r.width / bands
        for (i in 0 until bands) {
            val odd = i % 2 == 1
            game.shapes.color.set(1f, 1f, 1f, (if (odd) 0.040f else 0.015f) * a)
            game.shapes.rect(r.x + i * bw, r.y, bw, r.height)
        }

        game.shapes.color.set(
            min(1f, p.r + 0.15f), min(1f, p.g + 0.15f), min(1f, p.b + 0.15f), 0.10f * a
        )
        game.shapes.triangle(r.x, r.y, r.x + r.width * 0.45f, r.y + r.height, r.x + r.width * 0.60f, r.y + r.height)
        game.shapes.color.set(
            min(1f, s.r + 0.15f), min(1f, s.g + 0.15f), min(1f, s.b + 0.15f), 0.08f * a
        )
        game.shapes.triangle(r.x + r.width, r.y + r.height, r.x + r.width * 0.55f, r.y, r.x + r.width * 0.40f, r.y)

        val pbW = r.width * 0.40f
        val pbH = r.height * 0.17f
        val pbX = r.x + (r.width - pbW) / 2f
        game.shapes.color.set(1f, 1f, 1f, 0.09f * a)
        game.shapes.rect(pbX, r.y + r.height - pbH, pbW, pbH)
        game.shapes.rect(pbX, r.y, pbW, pbH)
        val gbW = r.width * 0.17f
        val gbH = r.height * 0.065f
        val gbX = r.x + (r.width - gbW) / 2f
        game.shapes.color.set(1f, 1f, 1f, 0.13f * a)
        game.shapes.rect(gbX, r.y + r.height - gbH, gbW, gbH)
        game.shapes.rect(gbX, r.y, gbW, gbH)

        game.shapes.color.set(1f, 1f, 1f, 0.055f * a)
        game.shapes.triangle(r.x, r.y + r.height, r.x + r.width * 0.35f, r.y, r.x, r.y + r.height * 0.45f)
        game.shapes.triangle(r.x + r.width, r.y + r.height, r.x + r.width * 0.65f, r.y, r.x + r.width, r.y + r.height * 0.45f)

        for (i in 0 until 4) {
            game.shapes.color.set(0f, 0f, 0f, 0.09f * (1f - i / 4f) * a)
            val th = 4f + i * 3f
            game.shapes.rect(r.x, r.y, r.width, th)
            game.shapes.rect(r.x, r.y + r.height - th, r.width, th)
            game.shapes.rect(r.x, r.y, th, r.height)
            game.shapes.rect(r.x + r.width - th, r.y, th, r.height)
        }

        val la = 0.95f * a
        val th = 3.2f
        game.shapes.color.set(1f, 1f, 1f, la)
        game.shapes.rect(r.x + 2f, r.y + r.height - th - 2f, r.width - 4f, th)
        game.shapes.rect(r.x + 2f, r.y + 2f, r.width - 4f, th)
        game.shapes.rect(r.x + 2f, r.y + 2f, th, r.height - 4f)
        game.shapes.rect(r.x + r.width - th - 2f, r.y + 2f, th, r.height - 4f)
        game.shapes.rect(r.x + 2f, r.y + r.height / 2f - th / 2f, r.width - 4f, th)

        val tth = 2.8f
        game.shapes.rect(pbX, r.y + r.height - pbH, tth, pbH)
        game.shapes.rect(pbX + pbW - tth, r.y + r.height - pbH, tth, pbH)
        game.shapes.rect(pbX, r.y + r.height - pbH, pbW, tth)
        game.shapes.rect(pbX, r.y, tth, pbH)
        game.shapes.rect(pbX + pbW - tth, r.y, tth, pbH)
        game.shapes.rect(pbX, r.y + pbH - tth, pbW, tth)

        val gth = 2.4f
        game.shapes.rect(gbX, r.y + r.height - gbH, gth, gbH)
        game.shapes.rect(gbX + gbW - gth, r.y + r.height - gbH, gth, gbH)
        game.shapes.rect(gbX, r.y + r.height - gbH, gbW, gth)
        game.shapes.rect(gbX, r.y, gth, gbH)
        game.shapes.rect(gbX + gbW - gth, r.y, gth, gbH)
        game.shapes.rect(gbX, r.y + gbH - gth, gbW, gth)

        game.shapes.color.set(1f, 1f, 1f, la)
        game.shapes.circle(r.x + r.width / 2f, r.y + r.height / 2f, 4.5f, 12)
        game.shapes.circle(r.x + r.width / 2f, r.y + r.height - pbH * 0.66f, 3.2f, 10)
        game.shapes.circle(r.x + r.width / 2f, r.y + pbH * 0.66f, 3.2f, 10)
    }

    private fun drawPitchStadiumLines(r: Rectangle, chromeEase: Float) {
        if (chromeEase <= 0.004f) return
        val a = 0.90f * chromeEase
        game.shapes.color.set(1f, 1f, 1f, a)
        val cx = r.x + r.width / 2f
        val cy = r.y + r.height / 2f
        game.shapes.circle(cx, cy, 64f, 48)
        val pbH = r.height * 0.17f
        game.shapes.arc(cx, r.y + r.height - pbH, 52f, 200f, 140f, 20)
        game.shapes.arc(cx, r.y + pbH, 52f, 20f, 140f, 20)
        val cr = 16f
        game.shapes.arc(r.x, r.y, cr, 0f, 90f, 8)
        game.shapes.arc(r.x + r.width, r.y, cr, 90f, 90f, 8)
        game.shapes.arc(r.x + r.width, r.y + r.height, cr, 180f, 90f, 8)
        game.shapes.arc(r.x, r.y + r.height, cr, 270f, 90f, 8)
    }

    // ═══════════════════════════════════════════════════════
    // LEFT SIDEBAR
    // ═══════════════════════════════════════════════════════
    private fun drawLeftPanel(side: SideMetrics, offX: Float, chromeEase: Float) {
        if (chromeEase <= 0.004f) return
        val x = side.x + offX
        for (i in 0 until 4) {
            game.shapes.color.set(0f, 0f, 0f, (0.22f - i * 0.05f) * chromeEase)
            game.shapes.rect(x + side.w + i * 2.2f, 0f, 2.4f, side.top)
        }
        val team = if (animTime >= T_PHASE_2) aTeam else hTeam
        val p = team.primary
        val s = team.secondary
        val steps = 14
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val rC = (p.r * 0.55f + s.r * 0.20f + 0.08f) * (0.55f + 0.35f * t)
            val gC = (p.g * 0.55f + s.g * 0.20f + 0.08f) * (0.55f + 0.35f * t)
            val bC = (p.b * 0.55f + s.b * 0.20f + 0.08f) * (0.55f + 0.35f * t)
            game.shapes.color.set(rC, gC, bC, chromeEase)
            game.shapes.rect(x, side.top * i / steps, side.w, side.top / steps + 1f)
        }
        game.shapes.color.set(1f, 1f, 1f, 0.08f * chromeEase)
        game.shapes.rect(x + side.w - 2f, 0f, 2f, side.top)
    }

    private fun drawLeftSideFills(
        side: SideMetrics, offX: Float, team: Team,
        bench: List<Player>, tt: Float, teamAlpha: Float
    ) {
        val x0 = side.x + offX
        val w = side.w
        val p = team.primary
        val s = team.secondary

        run {
            val t = local(tt, R_CREST_START, R_CREST_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val sc = 0.65f + 0.35f * easeOutBack(t)
                val cx = x0 + w / 2f; val cy = side.crestY + side.crestH / 2f
                if (a > 0.004f && ScreenArt.getTeamBadge(team.name) == null) {
                    drawClubCrest(cx, cy, 46f * sc, team, a)
                }
            }
        }

        run {
            val t = local(tt, R_MGR_START, R_MGR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 18f
                val x = x0 + 10f + slide; val ww = w - 20f
                drawGlassPanel(x, side.mgrY, ww, side.mgrH, 12f,
                    p.r * 0.28f + 0.04f, p.g * 0.28f + 0.04f, p.b * 0.28f + 0.05f, 0.94f * a, 0.34f)
                val bx = x + 46f; val by = side.mgrY + side.mgrH / 2f + 2f
                game.shapes.color.set(1f, 1f, 1f, 0.14f * a)
                game.shapes.circle(bx, by, 31f, 32)
                game.shapes.color.set(s.r, s.g, s.b, 0.28f * a)
                game.shapes.circle(bx, by, 28f, 32)
                drawManagerBust(bx, by, 1.25f, team, a)
            }
        }

        run {
            val t = local(tt, R_BENCH_HDR_START, R_BENCH_HDR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 14f
                drawGlassPanel(x0 + 10f + slide, side.subHdrY, w - 20f, side.subHdrH, 9f,
                    0.11f, 0.80f, 0.42f, 0.96f * a, 0.22f)
            }
        }

        for (i in 0 until min(7, bench.size)) {
            val t = local(tt, R_BENCH_START + i * R_BENCH_STAGGER, R_BENCH_DUR)
            if (t <= 0f) continue
            val e = easeOutCubic(t); val a = e * teamAlpha
            if (a <= 0.004f) continue
            val slide = -(1f - e) * 12f
            val rowY = side.rowTop - (i + 1) * side.rowH - i * side.rowGap
            val rx = x0 + 10f + slide; val rw = w - 20f
            val mixR = 0.72f + 0.28f * p.r
            val mixG = 0.72f + 0.28f * p.g
            val mixB = 0.72f + 0.28f * p.b
            drawGlassPanel(rx, rowY, rw, side.rowH, 8f, mixR, mixG, mixB, 0.92f * a, 0.18f)
            game.shapes.color.set(s.r, s.g, s.b, 0.95f * a)
            roundRect(rx + 4f, rowY + 7f, 4.5f, side.rowH - 14f, 2f)

            val pl = bench[i]
            val rc = ratingColor(pl.effectiveRating)
            val bw = 38f; val bh = 24f
            val bx = rx + rw - 10f - bw; val by = rowY + (side.rowH - bh) / 2f
            game.shapes.color.set(rc.r, rc.g, rc.b, a)
            roundRect(bx, by, bw, bh, 6f)
            game.shapes.color.set(1f, 1f, 1f, 0.25f * a)
            game.shapes.rect(bx + 4f, by + bh - 3f, bw - 8f, 1.6f)
        }
    }

    private fun drawLeftSideArtAndTexts(
        side: SideMetrics, offX: Float, team: Team,
        bench: List<Player>, tt: Float, teamAlpha: Float
    ) {
        val x0 = side.x + offX
        val w = side.w

        run {
            val t = local(tt, R_CREST_START, R_CREST_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val sc = 0.65f + 0.35f * easeOutBack(t)
                val cx = x0 + w / 2f; val cy = side.crestY + side.crestH / 2f
                if (a > 0.004f) {
                    val rBadge = 46f * sc
                    game.batch.setColor(1f, 1f, 1f, a)
                    val drewBadge = ScreenArt.drawTeamBadge(
                        batch = game.batch,
                        teamName = team.name,
                        cx = cx,
                        cy = cy,
                        radius = rBadge,
                        fallbackLabel = team.short
                    )
                    game.batch.setColor(Color.WHITE)
                    if (!drewBadge) {
                        drawCentered(team.short, cx, cy + 10f * sc, 1.10f * sc, Color(1f, 1f, 1f, a))
                    }
                }
            }
        }

        run {
            val t = local(tt, R_MGR_START, R_MGR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 18f
                val tx = x0 + 10f + slide + 86f
                val maxW = (w - 20f) - 86f - 12f
                val g = Palette.ACCENT_GOLD
                drawLeft("MANAGER", tx, side.mgrY + side.mgrH - 20f, 0.50f, Color(g.r, g.g, g.b, 0.98f * a))
                drawLeft(fitText(team.manager, maxW, 0.82f), tx, side.mgrY + 38f, 0.82f, Color(1f, 1f, 1f, a))
            }
        }

        run {
            val t = local(tt, R_BENCH_HDR_START, R_BENCH_HDR_DUR)
            if (t > 0f) {
                val e = easeOutCubic(t); val a = e * teamAlpha
                val slide = -(1f - e) * 14f
                val hx = x0 + 10f + slide
                drawLeft("SUBSTITUTES", hx + 14f, side.subHdrY + 24f, 0.64f, Color(0.02f, 0.09f, 0.05f, a))
                drawRight(min(7, bench.size).toString(), hx + w - 20f - 14f, side.subHdrY + 24f, 0.62f,
                    Color(0.02f, 0.09f, 0.05f, 0.88f * a))
            }
        }

        for (i in 0 until min(7, bench.size)) {
            val t = local(tt, R_BENCH_START + i * R_BENCH_STAGGER, R_BENCH_DUR)
            if (t <= 0f) continue
            val e = easeOutCubic(t); val a = e * teamAlpha
            if (a <= 0.004f) continue
            val slide = -(1f - e) * 12f
            val rowY = side.rowTop - (i + 1) * side.rowH - i * side.rowGap
            val rx = x0 + 10f + slide; val rw = w - 20f
            val p = bench[i]
            val baseline = rowY + 28f
            drawLeft(p.number.toString(), rx + 15f, baseline, 0.62f, Color(0.22f, 0.24f, 0.30f, a))
            drawLeft(fitText(surname(p.name), rw - 44f - 48f - 14f, 0.74f), rx + 46f, baseline, 0.74f,
                Color(0.06f, 0.07f, 0.11f, a))
            val rT = local(t, 0.10f, 0.50f)
            val shown = (p.effectiveRating * easeOutCubic(rT)).roundToInt()
            val bw = 38f; val bh = 24f
            val bx = rx + rw - 10f - bw; val by = rowY + (side.rowH - bh) / 2f
            val tc = ratingTextColor(p.effectiveRating)
            drawCentered(shown.toString(), bx + bw / 2f, by + bh / 2f + 7f, 0.60f, Color(tc.r, tc.g, tc.b, a))
        }
    }

    // ═══════════════════════════════════════════════════════
    // RIGHT SIDEBAR
    // ═══════════════════════════════════════════════════════
    private fun drawRightPanel(
        b: Bounds, offX: Float, theme: Color,
        team: Team, form: Formation, tt: Float, teamAlpha: Float, isAway: Boolean
    ) {
        val x = b.rightX + offX
        val w = b.rightW
        val h = b.headerY
        if (h <= 0f) return

        game.shapes.color.set(0f, 0f, 0f, 0.35f)
        game.shapes.rect(x - 4f, 0f, 4f, h)

        val steps = 14
        for (i in 0 until steps) {
            val t = i / (steps - 1f)
            val rC = theme.r * (0.38f + 0.42f * t)
            val gC = theme.g * (0.38f + 0.42f * t)
            val bC = theme.b * (0.38f + 0.42f * t)
            game.shapes.color.set(rC, gC, bC, 0.96f)
            game.shapes.rect(x, h * i / steps, w, h / steps + 1f)
        }
        game.shapes.color.set(1f, 1f, 1f, 0.20f)
        game.shapes.rect(x, 0f, 2f, h)

        val teamCard = teamCardRect(b)
        val formCard = formCardRect(b)
        val leagueCard = leagueCardRect(b)
        val e = easeOutCubic(local(tt, R_BANNER_START, R_BANNER_DUR)) * teamAlpha
        val gold = Palette.ACCENT_GOLD

        drawGlassPanel(teamCard.x + offX, teamCard.y, teamCard.width, teamCard.height, 12f,
            0f, 0f, 0f, 0.38f, 0.25f)
        drawGlassPanel(formCard.x + offX, formCard.y, formCard.width, formCard.height, 12f,
            0f, 0f, 0f, 0.34f, 0.22f)
        drawGlassPanel(leagueCard.x + offX, leagueCard.y, leagueCard.width, leagueCard.height, 12f,
            0f, 0f, 0f, 0.34f, 0.22f)

        if (e <= 0.004f) return

        game.shapes.color.set(gold.r, gold.g, gold.b, 0.95f * e)
        game.shapes.rect(teamCard.x + offX + 20f, teamCard.y + 22f, teamCard.width - 40f, 2.4f)

        val cr = cycleFormationRect(b)
        val cycleX = cr.x + offX
        val pressedCycle = pressedId == "form_cycle"
        drawGlassPanel(cycleX, cr.y - if (pressedCycle) 2f else 0f, cr.width, cr.height, 8f,
            0.10f, 0.14f, 0.22f, 0.90f * e, 0.20f)

        formationChipRects(b).forEachIndexed { idx, (rect, f) ->
            val cx = rect.x + offX
            val pressed = pressedId == "form_$idx"
            val selected = f === form || formationLabel(f) == formationLabel(form)
            val yOff = if (pressed) -2f else 0f
            if (selected) {
                game.shapes.color.set(gold.r, gold.g, gold.b, 0.95f * e)
            } else {
                game.shapes.color.set(0.95f, 0.96f, 1f, 0.16f * e)
            }
            roundRect(cx, rect.y + yOff, rect.width, rect.height, 7f)
            if (selected) {
                game.shapes.color.set(1f, 1f, 1f, 0.35f * e)
                game.shapes.rect(cx + 6f, rect.y + yOff + rect.height - 3f, rect.width - 12f, 1.6f)
            }
        }

        val leagueSlug = team.league.lowercase().replace(' ', '_')
        if (ScreenArt.get("leagues/$leagueSlug.png") == null) {
            val lcx = leagueCard.x + offX + leagueCard.width / 2f
            val lcy = leagueCard.y + 80f
            drawLeagueEmblem(lcx, lcy, 38f, team, e)
        }
    }

    private fun drawRightSideArtAndTexts(
        b: Bounds, offX: Float,
        team: Team, form: Formation,
        tt: Float, teamAlpha: Float
    ) {
        val e = easeOutCubic(local(tt, R_BANNER_START, R_BANNER_DUR)) * teamAlpha
        if (e <= 0.004f) return
        val gold = Palette.ACCENT_GOLD

        val teamCard = teamCardRect(b)
        val formCard = formCardRect(b)
        val leagueCard = leagueCardRect(b)
        val cx = teamCard.x + offX + teamCard.width / 2f

        val displayName = fitText(team.name.uppercase(), teamCard.width - 28f, 1.02f)
        drawCentered(displayName, cx, teamCard.y + 70f, 1.02f, Color(1f, 1f, 1f, e))

        val ovrLabel = "OVR ${team.overall}"
        drawCentered(ovrLabel, cx, teamCard.y + 44f, 0.80f, Color(gold.r, gold.g, gold.b, e))

        drawCentered("FORMATION", cx, formCard.y + 148f, 0.56f, Color(1f, 1f, 1f, 0.75f * e))
        drawCentered(formationLabel(form), cx, formCard.y + 116f, 1.05f, Color(1f, 1f, 1f, e))

        val cr = cycleFormationRect(b)
        val pressedCycle = pressedId == "form_cycle"
        drawCentered("SWITCH FORMATION",
            cr.x + offX + cr.width / 2f,
            cr.y - (if (pressedCycle) 2f else 0f) + 23f,
            0.62f, Color(1f, 1f, 1f, 0.95f * e))

        formationChipRects(b).forEachIndexed { idx, (rect, f) ->
            val rcx = rect.x + offX
            val pressed = pressedId == "form_$idx"
            val selected = f === form || formationLabel(f) == formationLabel(form)
            val yOff = if (pressed) -2f else 0f
            val tc = if (selected) Color(0.10f, 0.08f, 0.02f, e) else Color(1f, 1f, 1f, 0.90f * e)
            drawCentered(formationLabel(f), rcx + rect.width / 2f, rect.y + yOff + 20f, 0.64f, tc)
        }

        val lcx = leagueCard.x + offX + leagueCard.width / 2f
        val lcy = leagueCard.y + 80f
        val leagueSlug = team.league.lowercase().replace(' ', '_')
        val leagueTex = ScreenArt.get("leagues/$leagueSlug.png")
        if (leagueTex != null) {
            val size = 76f
            game.batch.setColor(1f, 1f, 1f, e)
            game.batch.draw(leagueTex, lcx - size / 2f, lcy - size / 2f, size, size)
            game.batch.setColor(Color.WHITE)
        }
        val code = team.league.uppercase().take(3)
        drawCentered(code, lcx, leagueCard.y + 20f, 0.72f, Color(1f, 1f, 1f, 0.92f * e))
    }

    // ═══════════════════════════════════════════════════════
    // VECTOR EMBLEMS
    // ═══════════════════════════════════════════════════════
    private fun drawClubCrest(cx: Float, cy: Float, r: Float, team: Team, alpha: Float) {
        if (alpha <= 0.004f || r <= 1f) return
        game.shapes.color.set(0f, 0f, 0f, 0.25f * alpha)
        game.shapes.circle(cx, cy - 3f, r + 3f, 44)
        game.shapes.color.set(1f, 1f, 1f, alpha)
        game.shapes.circle(cx, cy, r + 5f, 48)
        val sec = team.secondary
        game.shapes.color.set(sec.r, sec.g, sec.b, alpha)
        game.shapes.circle(cx, cy, r, 48)
        val pri = team.primary
        game.shapes.color.set(pri.r, pri.g, pri.b, alpha)
        game.shapes.circle(cx, cy, r - 8f, 48)
        game.shapes.color.set(1f, 1f, 1f, 0.95f * alpha)
        game.shapes.circle(cx, cy, r - 14f, 48)
        game.shapes.color.set(pri.r * 0.88f, pri.g * 0.88f, pri.b * 0.88f, alpha)
        game.shapes.circle(cx, cy, r - 18f, 48)
        for (i in 0 until 12) {
            val ang = PI * 2.0 * i / 12.0
            val dx = cx + cos(ang).toFloat() * (r - 4f)
            val dy = cy + sin(ang).toFloat() * (r - 4f)
            game.shapes.color.set(1f, 1f, 1f, 0.80f * alpha)
            game.shapes.circle(dx, dy, 2.0f * (r / 46f), 8)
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

        val bw = 32f * scale
        val bh = 14f * scale
        val baseY = cy - 17f * scale

        game.shapes.color.set(suitR, suitG, suitB, alpha)
        roundRect(cx - bw / 2f, baseY, bw, bh, 6f * scale)
        game.shapes.color.set(0.95f, 0.96f, 0.98f, alpha)
        game.shapes.triangle(cx - 5f * scale, baseY + bh, cx + 5f * scale, baseY + bh, cx, baseY + bh - 7.5f * scale)
        val pri = team.primary
        game.shapes.color.set(pri.r, pri.g, pri.b, alpha)
        game.shapes.triangle(cx - 1.7f * scale, baseY + bh - 1f * scale, cx + 1.7f * scale, baseY + bh - 1f * scale, cx, baseY + 2.2f * scale)
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.rect(cx - 3.4f * scale, baseY + bh - 1f * scale, 6.8f * scale, 5.2f * scale)
        val headR = 11f * scale
        val headCy = baseY + bh + headR * 0.72f
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.circle(cx, headCy, headR, 22)
        game.shapes.circle(cx - headR * 0.98f, headCy, 2.2f * scale, 8)
        game.shapes.circle(cx + headR * 0.98f, headCy, 2.2f * scale, 8)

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
        if (hasBeard && style != 1) {
            game.shapes.color.set(hair.r, hair.g, hair.b, 0.80f * alpha)
            game.shapes.arc(cx, headCy - 1.2f * scale, headR * 0.88f, 180f, 180f, 14)
        }
        game.shapes.color.set(hair.r * 0.8f, hair.g * 0.8f, hair.b * 0.8f, 0.85f * alpha)
        game.shapes.rect(cx - 5.8f * scale, headCy + 2.7f * scale, 4.4f * scale, 1.2f * scale)
        game.shapes.rect(cx + 1.4f * scale, headCy + 2.7f * scale, 4.4f * scale, 1.2f * scale)
        if (hasGlasses) {
            game.shapes.color.set(0.05f, 0.05f, 0.08f, alpha)
            game.shapes.circle(cx - 4.2f * scale, headCy + 0.8f * scale, 3.2f * scale, 10)
            game.shapes.circle(cx + 4.2f * scale, headCy + 0.8f * scale, 3.2f * scale, 10)
            game.shapes.rect(cx - 1.5f * scale, headCy + 0.4f * scale, 3f * scale, 1f * scale)
            game.shapes.color.set(skin.r * 0.88f, skin.g * 0.88f, skin.b * 0.88f, alpha)
            game.shapes.circle(cx - 4.2f * scale, headCy + 0.8f * scale, 1.7f * scale, 8)
            game.shapes.circle(cx + 4.2f * scale, headCy + 0.8f * scale, 1.7f * scale, 8)
        } else {
            game.shapes.color.set(0.07f, 0.07f, 0.09f, alpha)
            game.shapes.circle(cx - 3.8f * scale, headCy + 0.8f * scale, 1.3f * scale, 8)
            game.shapes.circle(cx + 3.8f * scale, headCy + 0.8f * scale, 1.3f * scale, 8)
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
        game.shapes.color.set(0f, 0f, 0f, 0.25f * alpha)
        game.shapes.circle(cx, cy - 3f, r + 3f, 44)
        game.shapes.color.set(gold.r, gold.g, gold.b, alpha)
        game.shapes.circle(cx, cy, r, 48)
        game.shapes.color.set(gold.r * 0.55f, gold.g * 0.50f, gold.b * 0.28f, alpha)
        game.shapes.circle(cx, cy, r * 0.94f, 48)
        game.shapes.color.set(0.09f, 0.11f, 0.22f, alpha)
        game.shapes.circle(cx, cy, r * 0.87f, 48)
        game.shapes.color.set(gold.r, gold.g, gold.b, alpha * 0.95f)
        game.shapes.circle(cx, cy, r * 0.80f, 48)
        game.shapes.color.set(0.075f, 0.09f, 0.19f, alpha)
        game.shapes.circle(cx, cy, r * 0.76f, 48)

        for (i in 0 until 10) {
            val ang = PI * 2.0 * i / 10.0 - PI / 2.0
            val dx = cx + cos(ang).toFloat() * r * 0.835f
            val dy = cy + sin(ang).toFloat() * r * 0.835f
            game.shapes.color.set(1f, 1f, 1f, 0.85f * alpha)
            game.shapes.circle(dx, dy, r * 0.045f, 8)
        }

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
            ys[i] = by + 34f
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
            val a = (0.30f + 0.25f * pulse) * e * teamAlpha
            game.shapes.color.set(0.90f, 0.93f, 0.98f, a)
            game.shapes.rectLine(xs[bestJ], ys[bestJ], xs[i], ys[i], 2.6f + pulse * 0.8f)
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
        val textW = measureText(label, 0.66f)
        val padL = if (isCaptain) 32f else 12f
        val badgeW = 38f; val badgeH = 25f
        val cardH = 34f
        val cardW = padL + textW + 8f + badgeW + 6f
        val cardX = cx - cardW / 2f
        val cardY = baseY - cardH - 8f
        val badgeX = cardX + cardW - badgeW - 4f
        val badgeY = cardY + (cardH - badgeH) / 2f
        return CardGeo(
            cardX, cardY, cardW, cardH,
            cardX + padL, cardY + 24.5f,
            badgeX, badgeY, badgeW, badgeH,
            cardX + 15f, cardY + cardH / 2f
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
            val scale = 0.55f + 0.45f * bounce
            val alphaP = eased * teamAlpha
            if (alphaP <= 0.004f) return@forEachIndexed
            val yOff = (1f - eased) * -26f
            val (cx, by) = playerPos(pitch, slot)
            val py = by + yOff
            val isGK = roleOf(slot.role) == "GK" || roleOf(p.position) == "GK"
            val isCap = captain != null && p.name == captain.name && p.number == captain.number

            if (ScreenArt.getPlayerPortrait(p.name, team.name) == null) {
                drawPortrait(cx, py, scale, p, team, alphaP, isGK, isCap, pulse)
            } else if (isCap) {
                val g = Palette.ACCENT_GOLD
                val bodyW = 52f * scale
                game.shapes.color.set(g.r, g.g, g.b, (0.22f + 0.25f * pulse) * alphaP)
                game.shapes.ellipse(cx - bodyW * 0.85f, py - 8f * scale, bodyW * 1.70f, 15f * scale, 20)
            }

            val cardT = local(lt, 0.22f, 1.0f)
            val cardE = easeOutCubic(cardT)
            val cardA = cardE * teamAlpha
            if (cardA > 0.004f) {
                val slide = (1f - cardE) * 6f
                val g = cardGeo(cx, py - slide, p, isCap)
                game.shapes.color.set(0f, 0f, 0f, 0.28f * cardA)
                roundRect(g.x, g.y - 3f, g.w, g.h, 8f)
                if (isCap) {
                    val gold = Palette.ACCENT_GOLD
                    game.shapes.color.set(gold.r, gold.g, gold.b, (0.80f + 0.20f * pulse) * cardA)
                    roundRect(g.x - 2.2f, g.y - 2.2f, g.w + 4.4f, g.h + 4.4f, 10f)
                }
                game.shapes.color.set(1f, 1f, 1f, 0.96f * cardA)
                roundRect(g.x, g.y, g.w, g.h, 8f)
                game.shapes.color.set(0f, 0f, 0f, 0.10f * cardA)
                game.shapes.rect(g.x + 4f, g.y, g.w - 8f, 1.4f)

                val rc = ratingColor(p.effectiveRating)
                game.shapes.color.set(rc.r, rc.g, rc.b, cardA)
                roundRect(g.badgeX, g.badgeY, g.badgeW, g.badgeH, 6.5f)
                game.shapes.color.set(1f, 1f, 1f, 0.25f * cardA)
                game.shapes.rect(g.badgeX + 4f, g.badgeY + g.badgeH - 3f, g.badgeW - 8f, 1.5f)
                game.shapes.color.set(0f, 0f, 0f, 0.10f * cardA)
                game.shapes.rect(g.badgeX - 5f, g.y + 5f, 1.4f, g.h - 10f)

                if (isCap) {
                    val gold = Palette.ACCENT_GOLD
                    game.shapes.color.set(gold.r, gold.g, gold.b, cardA)
                    game.shapes.circle(g.cX, g.cY, 10f, 16)
                }
            }
        }
    }

    private fun drawPlayersArtAndTexts(
        pitch: Rectangle, pairs: List<Pair<FormPos, Player>>,
        team: Team, tt: Float, teamAlpha: Float, captain: Player?
    ) {
        if (teamAlpha <= 0.004f) return
        pairs.forEachIndexed { i, (slot, p) ->
            val lt = local(tt, R_PLAYER_START + i * R_PLAYER_STAGGER, R_PLAYER_DUR)
            if (lt <= 0f) return@forEachIndexed
            val eased = easeOutCubic(lt)
            val bounce = easeOutBack(lt.coerceIn(0f, 1f))
            val scale = 0.55f + 0.45f * bounce
            val alphaP = eased * teamAlpha
            if (alphaP <= 0.004f) return@forEachIndexed
            val yOff = (1f - eased) * -26f
            val (cx, by) = playerPos(pitch, slot)
            val py = by + yOff
            val isCap = captain != null && p.name == captain.name && p.number == captain.number

            val portraitSize = 58f * scale
            game.batch.setColor(1f, 1f, 1f, alphaP)
            ScreenArt.drawPlayerPortrait(
                batch = game.batch,
                x = cx - portraitSize / 2f,
                y = py + 2f * scale,
                width = portraitSize,
                height = portraitSize,
                playerName = p.name,
                teamName = team.name
            )
            game.batch.setColor(Color.WHITE)

            val cardT = local(lt, 0.22f, 1.0f)
            val cardE = easeOutCubic(cardT)
            val cardA = cardE * teamAlpha
            if (cardA <= 0.004f) return@forEachIndexed
            val slide = (1f - cardE) * 6f
            val g = cardGeo(cx, py - slide, p, isCap)
            val label = "${p.number} ${surname(p.name)}"
            drawLeft(label, g.textX, g.textBaselineY, 0.66f, Color(0.06f, 0.07f, 0.11f, cardA))
            val rT = local(lt, 0.30f, 0.75f)
            val shown = (p.effectiveRating * easeOutCubic(rT)).roundToInt()
            val tc = ratingTextColor(p.effectiveRating)
            drawCentered(shown.toString(), g.badgeX + g.badgeW / 2f, g.badgeY + g.badgeH / 2f + 6.5f, 0.56f,
                Color(tc.r, tc.g, tc.b, cardA))
            if (isCap) {
                drawCentered("C", g.cX, g.cY + 5.5f, 0.52f, Color(0.12f, 0.09f, 0.02f, cardA))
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

        val bodyW = 52f * scale
        val bodyH = 27f * scale
        val headR = 17.5f * scale

        game.shapes.color.set(0f, 0f, 0f, 0.25f * alpha)
        game.shapes.ellipse(cx - bodyW * 0.68f, baseY - 6f * scale, bodyW * 1.36f, 12f * scale, 20)

        if (isCaptain) {
            val g = Palette.ACCENT_GOLD
            game.shapes.color.set(g.r, g.g, g.b, (0.22f + 0.25f * pulse) * alpha)
            game.shapes.ellipse(cx - bodyW * 0.85f, baseY - 8f * scale, bodyW * 1.70f, 15f * scale, 20)
        }

        val slW = 9f * scale
        val slY = baseY + bodyH * 0.36f
        val slH = bodyH * 0.48f
        game.shapes.color.set(sleeve.r * 0.92f, sleeve.g * 0.92f, sleeve.b * 0.92f, alpha)
        roundRect(cx - bodyW / 2f - slW + 0.5f, slY, slW, slH, 3f * scale)
        roundRect(cx + bodyW / 2f - 0.5f, slY, slW, slH, 3f * scale)

        game.shapes.color.set(jersey.r, jersey.g, jersey.b, alpha)
        roundRect(cx - bodyW / 2f, baseY, bodyW, bodyH, 9f * scale)
        game.shapes.color.set(0f, 0f, 0f, 0.10f * alpha)
        game.shapes.rect(cx - bodyW / 2f + 4f * scale, baseY, bodyW - 8f * scale, bodyH * 0.22f)
        game.shapes.color.set(1f, 1f, 1f, 0.12f * alpha)
        game.shapes.rect(cx - bodyW / 2f + 5f * scale, baseY + bodyH - 4f * scale, bodyW - 10f * scale, 2.4f * scale)

        game.shapes.color.set(collar.r, collar.g, collar.b, alpha)
        game.shapes.rect(cx - bodyW / 2f - slW + 1f, slY + 1f * scale, slW - 2f, 2.6f * scale)
        game.shapes.rect(cx + bodyW / 2f + 1f, slY + 1f * scale, slW - 2f, 2.6f * scale)
        game.shapes.triangle(cx - 6.5f * scale, baseY + bodyH, cx + 6.5f * scale, baseY + bodyH, cx, baseY + bodyH - 8.5f * scale)

        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.rect(cx - 5f * scale, baseY + bodyH - 2f * scale, 10f * scale, 8.5f * scale)

        val headCy = baseY + bodyH + headR * 0.90f + 2.5f * scale
        game.shapes.color.set(skin.r, skin.g, skin.b, alpha)
        game.shapes.circle(cx, headCy, headR, 24)
        game.shapes.circle(cx - headR * 0.98f, headCy, 3.2f * scale, 8)
        game.shapes.circle(cx + headR * 0.98f, headCy, 3.2f * scale, 8)

        game.shapes.color.set(hair.r, hair.g, hair.b, alpha)
        val hairCy = headCy + headR * 0.30f
        when (style) {
            0 -> game.shapes.arc(cx, hairCy, headR * 0.98f, 0f, 180f, 14)
            1 -> {}
            2 -> game.shapes.arc(cx, hairCy + 1f * scale, headR * 1.12f, 10f, 160f, 16)
            3 -> {
                game.shapes.arc(cx, hairCy, headR * 1.0f, 0f, 180f, 14)
                game.shapes.rect(cx - headR, hairCy - 4f * scale, 4.5f * scale, 12f * scale)
                game.shapes.rect(cx + headR - 4.5f * scale, hairCy - 4f * scale, 4.5f * scale, 12f * scale)
            }
            4 -> game.shapes.arc(cx, hairCy + 1f * scale, headR * 0.96f, 0f, 180f, 14)
            else -> game.shapes.arc(cx, hairCy + 2f * scale, headR * 1.26f, 0f, 180f, 16)
        }

        if (hasBeard && style != 1) {
            game.shapes.color.set(hair.r, hair.g, hair.b, 0.80f * alpha)
            game.shapes.arc(cx, headCy - 1.2f * scale, headR * 0.88f, 180f, 180f, 14)
        }

        game.shapes.color.set(hair.r * 0.8f, hair.g * 0.8f, hair.b * 0.8f, 0.85f * alpha)
        game.shapes.rect(cx - 8f * scale, headCy + 3.4f * scale, 5.8f * scale, 1.4f * scale)
        game.shapes.rect(cx + 2.2f * scale, headCy + 3.4f * scale, 5.8f * scale, 1.4f * scale)

        game.shapes.color.set(0.07f, 0.07f, 0.09f, alpha)
        game.shapes.circle(cx - 5.2f * scale, headCy + 0.8f * scale, 1.6f * scale, 8)
        game.shapes.circle(cx + 5.2f * scale, headCy + 0.8f * scale, 1.6f * scale, 8)

        if (isCaptain) {
            val g = Palette.ACCENT_GOLD
            game.shapes.color.set(g.r, g.g, g.b, alpha)
            game.shapes.rect(cx - bodyW / 2f - slW + 1f, slY + slH * 0.45f, slW - 2f, 3.6f * scale)
        }
    }

    // ═══════════════════════════════════════════════════════
    // KICK OFF / SKIP
    // ═══════════════════════════════════════════════════════
    private fun drawKickoffFills(b: Bounds, rightOffX: Float, theme: Color, teamAlpha: Float) {
        val raw = local(animTime, T_KICKOFF_START, T_KICKOFF_DUR)
        if (raw <= 0.001f) return
        val e = easeOutCubic(raw)
        val a = e
        val pressed = pressedId == "kick" && animTime >= T_TOTAL
        val kr = kickoffRect(b)
        val bx = kr.x + rightOffX
        val bw = kr.width; val bh = kr.height
        val by = kr.y - (1f - e) * 14f - if (pressed) 2f else 0f
        val pulse = 0.5f + 0.5f * sin(animTime * 3.2f)

        for (i in 0 until 3) {
            val grow = 4f + i * 4f
            game.shapes.color.set(
                min(1f, theme.r + 0.25f),
                min(1f, theme.g + 0.35f),
                min(1f, theme.b + 0.20f),
                0.12f * (1f - i / 3f) * (0.6f + 0.4f * pulse) * a
            )
            roundRect(bx - grow, by - grow, bw + grow * 2f, bh + grow * 2f, 16f + grow)
        }
        game.shapes.color.set(0f, 0f, 0f, 0.38f * a)
        roundRect(bx, by - 4f, bw, bh, 14f)

        val rC = (theme.r * 0.55f + 0.12f).coerceIn(0f, 1f)
        val gC = (theme.g * 0.55f + 0.42f).coerceIn(0f, 1f)
        val bC = (theme.b * 0.55f + 0.18f).coerceIn(0f, 1f)
        game.shapes.color.set(rC * 0.75f, gC * 0.75f, bC * 0.75f, a)
        roundRect(bx, by, bw, bh, 14f)

        val upH = bh * 0.55f
        val topY = by + bh - 14f
        val cutY = by + bh - upH
        game.shapes.color.set(rC, gC, bC, a)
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
    }

    private fun drawKickoffTexts(b: Bounds, rightOffX: Float, teamAlpha: Float) {
        val raw = local(animTime, T_KICKOFF_START, T_KICKOFF_DUR)
        if (raw <= 0.001f) return
        val e = easeOutCubic(raw)
        val pressed = pressedId == "kick" && animTime >= T_TOTAL
        val kr = kickoffRect(b)
        val kx = kr.x + rightOffX
        val ky = kr.y - (1f - e) * 14f - if (pressed) 2f else 0f
        drawCentered("KICK OFF", kx + kr.width / 2f, ky + kr.height / 2f + 10f, 0.96f, Color(1f, 1f, 1f, e))
    }

    private fun drawSkipFills(w: Float) {
        if (animTime >= T_TOTAL) return
        val pressed = pressedId == "skip"
        val x = w - 148f; val y = 10f - if (pressed) 2f else 0f
        val bw = 136f; val bh = 40f
        drawGlassPanel(x, y, bw, bh, 11f, 0.07f, 0.09f, 0.14f, 0.90f, 0.32f)
        val prog = (animTime / T_TOTAL).coerceIn(0f, 1f)
        if (prog > 0.01f) {
            val g = Palette.ACCENT_GOLD
            game.shapes.color.set(g.r, g.g, g.b, 0.88f)
            game.shapes.rect(x + 6f, y + 4f, (bw - 12f) * prog, 2.8f)
        }
    }

    private fun drawSkipTexts(w: Float) {
        if (animTime >= T_TOTAL) return
        val pressed = pressedId == "skip"
        val x = w - 148f; val y = 10f - if (pressed) 2f else 0f
        val bw = 136f; val bh = 40f
        drawCentered("SKIP >>", x + bw / 2f, y + bh / 2f + 6.5f, 0.68f, Color(1f, 1f, 1f, 0.95f))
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
