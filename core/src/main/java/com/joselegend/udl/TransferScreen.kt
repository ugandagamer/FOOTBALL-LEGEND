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
import kotlin.math.sin
import kotlin.math.sqrt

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

    // ==================== ANIMATION TIMELINE (seconds) ====================
    private var animTime = 0f

    private val T_BANNER_START = 0.00f
    private val T_BANNER_DUR = 0.35f
    private val T_HOME_BANNER_START = 0.05f
    private val T_AWAY_BANNER_START = 0.10f
    private val T_BANNER_SLIDE_DUR = 0.40f
    private val T_INFO_START = 0.30f
    private val T_INFO_DUR = 0.30f
    private val T_VS_START = 0.35f
    private val T_VS_DUR = 0.40f
    private val T_HOME_DOTS_START = 0.55f
    private val T_AWAY_DOTS_START = 0.62f
    private val T_DOT_STAGGER = 0.06f
    private val T_DOT_DUR = 0.35f
    private val T_SUBS_START = 1.05f
    private val T_SUBS_DUR = 0.30f
    private val T_KICKOFF_START = 1.15f
    private val T_KICKOFF_DUR = 0.35f
    private val T_REVEAL_TOTAL = 1.65f

    private val DOT_R = 14f

    override fun show() {
        animTime = 0f
        pressed = null
        downAction = null

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                // Skip animation on any tap during reveal
                if (animTime < T_REVEAL_TOTAL) {
                    animTime = T_REVEAL_TOTAL + 0.05f
                    return true
                }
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

    // ==================== EASING ====================
    private fun easeOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return 1f - (1f - x) * (1f - x) * (1f - x)
    }

    private fun easeOutBack(t: Float): Float {
        val x = t.coerceIn(0f, 1f) - 1f
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }

    private fun local(animTime: Float, start: Float, dur: Float): Float =
        ((animTime - start) / dur).coerceIn(0f, 1f)

    // ==================== HELPERS ====================
    private fun roleColor(role: String): Color = when (role) {
        "GK" -> Color(1f, 0.82f, 0.25f, 1f)
        "CB", "RB", "LB", "LWB", "RWB" -> Color(0.30f, 0.62f, 1f, 1f)
        "CDM", "CM", "CAM", "LM", "RM" -> Color(0.30f, 0.85f, 0.45f, 1f)
        else -> Color(1f, 0.35f, 0.35f, 1f)
    }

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

    private fun dotCenter(px: Float, py: Float, pw: Float, ph: Float, pos: FormPos, mirror: Boolean): Pair<Float, Float> {
        val padX = 26f
        val padY = 32f
        val usableW = pw - padX * 2f
        val usableH = ph - padY * 2f
        val cx = if (mirror) px + pw - padX - pos.x * usableW else px + padX + pos.x * usableW
        val cy = py + padY + pos.y * usableH
        return cx to cy
    }

    // ==================== RENDER ====================
    override fun render(delta: Float) {
        animTime += delta

        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // ---------- DATA ----------
        val hTeam: Team = game.playerTeam ?: Db.allTeams().first()
        val aTeam: Team = game.opponentTeam ?: Db.allTeams().last()
        val hForm: Formation = game.playerFormation
            ?: Db.formations.firstOrNull { it.name == "4-3-3" }
            ?: Db.formations.first()
        val aForm: Formation = Db.formations.firstOrNull { it.name == "4-3-3" } ?: Db.formations.first()

        val hXI = SquadExtras.starters(hTeam, game.playerSquad)
        val hBench = SquadExtras.bench(hTeam, game.playerSquad)
        val aXI = SquadExtras.starters(aTeam, null)
        val aBench = SquadExtras.bench(aTeam, null)
        val hAvg = if (hXI.isNotEmpty()) hXI.map { it.rating }.average().toInt() else 0
        val aAvg = if (aXI.isNotEmpty()) aXI.map { it.rating }.average().toInt() else 0

        val hAssigned = assignToFormation(hForm, hXI)
        val aAssigned = assignToFormation(aForm, aXI)

        val compName = when (game.matchContext) {
            MatchContext.QUICK -> "QUICK MATCH"
            MatchContext.LEAGUE -> game.leagueState?.name?.uppercase() ?: "LEAGUE"
            MatchContext.TOURNAMENT -> game.currentTournament?.name?.uppercase() ?: "TOURNAMENT"
            MatchContext.MASTER_LEAGUE -> game.masterLeague?.userLeagueName?.uppercase() ?: "MASTER LEAGUE"
        }

        // ---------- GEOMETRY ----------
        val topStripH = 30f
        val bannerH = 78f
        val infoStripH = 30f
        val subsH = 46f
        val kickoffH = 54f
        val bottomMargin = 14f
        val gap = 6f
        val marginX = 20f
        val colGap = 14f

        val topStripY = h - topStripH
        val bannerY = topStripY - bannerH
        val infoStripY = bannerY - infoStripH
        val pitchTop = infoStripY
        val subsY = bottomMargin + kickoffH + gap
        val subsTop = subsY + subsH
        val pitchBottom = subsTop + gap
        val pitchH = pitchTop - pitchBottom
        val kickoffY = bottomMargin

        val halfW = (w - marginX * 2f - colGap) / 2f
        val homeX = marginX
        val awayX = marginX + halfW + colGap
        kickoffRect.set(w / 2f - 150f, kickoffY, 300f, kickoffH)

        // ---------- ANIMATION LOCAL VALUES ----------
        val bannerSlideT = easeOutCubic(local(animTime, T_BANNER_START, T_BANNER_DUR))
        val homeBannerT = easeOutCubic(local(animTime, T_HOME_BANNER_START, T_BANNER_SLIDE_DUR))
        val awayBannerT = easeOutCubic(local(animTime, T_AWAY_BANNER_START, T_BANNER_SLIDE_DUR))
        val infoT = easeOutCubic(local(animTime, T_INFO_START, T_INFO_DUR))
        val vsT = easeOutBack(local(animTime, T_VS_START, T_VS_DUR))
        val vsAlpha = local(animTime, T_VS_START, T_VS_DUR)
        val subsT = easeOutCubic(local(animTime, T_SUBS_START, T_SUBS_DUR))
        val kickoffT = easeOutCubic(local(animTime, T_KICKOFF_START, T_KICKOFF_DUR))

        val topStripOffsetY = (1f - bannerSlideT) * 30f
        val bannerOffsetY = (1f - bannerSlideT) * 60f
        val homeBannerOffsetX = (1f - homeBannerT) * -420f
        val awayBannerOffsetX = (1f - awayBannerT) * 420f
        val infoOffsetY = (1f - infoT) * 12f

        // ============================================================
        //                       SHAPES PASS
        // ============================================================
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        // Background gradient
        roundedGradient(
            game.shapes, 0f, 0f, w, h, 0f,
            Color(0.11f, 0.16f, 0.26f, 1f), Color(0.04f, 0.06f, 0.11f, 1f), 18
        )

        // ---- Top strip ----
        game.shapes.setColor(0.02f, 0.03f, 0.06f, 0.95f)
        game.shapes.rect(0f, topStripY + topStripOffsetY, w, topStripH)
        game.shapes.setColor(Palette.ACCENT_GOLD)
        game.shapes.rect(0f, topStripY + topStripOffsetY, w, 1.5f)

        // ---- Banner base ----
        val bY = bannerY + bannerOffsetY
        game.shapes.setColor(0.05f, 0.07f, 0.12f, 0.98f)
        game.shapes.rect(0f, bY, w, bannerH)

        // Banner team color splashes (diagonal-ish bands via offset rects)
        // Home color block on left
        val homeBandW = w * 0.42f
        for (i in 0 until 14) {
            val t = i / 14f
            val c = Color(
                hTeam.primary.r * (1f - t * 0.55f),
                hTeam.primary.g * (1f - t * 0.55f),
                hTeam.primary.b * (1f - t * 0.55f),
                0.85f
            )
            game.shapes.setColor(c)
            game.shapes.rect(i * (homeBandW / 14f), bY, homeBandW / 14f + 1f, bannerH)
        }
        // Away color block on right
        for (i in 0 until 14) {
            val t = 1f - i / 14f
            val c = Color(
                aTeam.primary.r * (1f - t * 0.55f),
                aTeam.primary.g * (1f - t * 0.55f),
                aTeam.primary.b * (1f - t * 0.55f),
                0.85f
            )
            game.shapes.setColor(c)
            game.shapes.rect(w - homeBandW + i * (homeBandW / 14f), bY, homeBandW / 14f + 1f, bannerH)
        }
        // Dark overlay so text is readable over colors
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.35f)
        game.shapes.rect(0f, bY, w, bannerH)
        // Center dark region behind VS
        game.shapes.setColor(0.03f, 0.05f, 0.09f, 0.85f)
        val centerW = 190f
        game.shapes.rect(w / 2f - centerW / 2f, bY, centerW, bannerH)

        // Banner top & bottom hairlines
        game.shapes.setColor(1f, 1f, 1f, 0.08f)
        game.shapes.rect(0f, bY + bannerH - 1f, w, 1f)
        game.shapes.rect(0f, bY, w, 1f)

        // ---- Home badge (short code) ----
        val badgeW = 74f
        val badgeH = 32f
        val homeBadgeX = 24f + homeBannerOffsetX
        val homeBadgeY = bY + (bannerH - badgeH) / 2f
        Ui.roundedRectBordered(game.shapes, homeBadgeX, homeBadgeY, badgeW, badgeH, 8f,
            hTeam.primary.cpy().lerp(Color.BLACK, 0.15f), Color(1f, 1f, 1f, 0.85f), 2f)

        // ---- Away badge ----
        val awayBadgeX = w - 24f - badgeW + awayBannerOffsetX
        val awayBadgeY = homeBadgeY
        Ui.roundedRectBordered(game.shapes, awayBadgeX, awayBadgeY, badgeW, badgeH, 8f,
            aTeam.primary.cpy().lerp(Color.BLACK, 0.15f), Color(1f, 1f, 1f, 0.85f), 2f)

        // ---- VS badge ----
        val vsCx = w / 2f
        val vsCy = bY + bannerH / 2f
        val vsR = 30f * vsT
        if (vsR > 1f) {
            // outer glow
            game.shapes.setColor(0.35f, 0.9f, 0.55f, 0.30f * vsAlpha)
            game.shapes.circle(vsCx, vsCy, vsR + 6f, 32)
            // white ring
            game.shapes.setColor(1f, 1f, 1f, 0.95f * vsAlpha)
            game.shapes.circle(vsCx, vsCy, vsR, 32)
            // dark inner
            game.shapes.setColor(0.05f, 0.08f, 0.14f, 1f * vsAlpha)
            game.shapes.circle(vsCx, vsCy, vsR - 3f, 32)
        }

        // ---- Formation info strip ----
        game.shapes.setColor(0f, 0f, 0f, 0.30f * infoT)
        game.shapes.rect(0f, infoStripY + infoOffsetY, w, infoStripH)
        game.shapes.setColor(1f, 1f, 1f, 0.06f * infoT)
        game.shapes.rect(0f, infoStripY + infoOffsetY, w, 1f)
        game.shapes.rect(0f, infoStripY + infoStripH + infoOffsetY - 1f, w, 1f)

        // ---- Pitches ----
        drawPitch(game.shapes, homeX, pitchBottom, halfW, pitchH)
        drawPitch(game.shapes, awayX, pitchBottom, halfW, pitchH)

        // ---- Player dots (staggered reveal) ----
        drawDotsStaggered(game.shapes, homeX, pitchBottom, halfW, pitchH, hAssigned,
            mirror = false, startBase = T_HOME_DOTS_START)
        drawDotsStaggered(game.shapes, awayX, pitchBottom, halfW, pitchH, aAssigned,
            mirror = true, startBase = T_AWAY_DOTS_START)

        // ---- Subs strips ----
        if (subsT > 0f) {
            val subsAlpha = subsT
            Ui.roundedRectBordered(game.shapes, homeX, subsY, halfW, subsH, 8f,
                Color(0.05f, 0.08f, 0.14f, 0.95f * subsAlpha), Palette.BORDER.cpy().apply { a = subsAlpha }, 1.5f)
            Ui.roundedRectFilled(game.shapes, homeX + 4f, subsY + 8f, 4f, subsH - 16f, 2f,
                hTeam.primary.cpy().apply { a = subsAlpha })

            Ui.roundedRectBordered(game.shapes, awayX, subsY, halfW, subsH, 8f,
                Color(0.05f, 0.08f, 0.14f, 0.95f * subsAlpha), Palette.BORDER.cpy().apply { a = subsAlpha }, 1.5f)
            Ui.roundedRectFilled(game.shapes, awayX + halfW - 8f, subsY + 8f, 4f, subsH - 16f, 2f,
                aTeam.primary.cpy().apply { a = subsAlpha })
        }

        // ---- KICK OFF button + glow pulse ----
        if (kickoffT > 0f) {
            // Pulse glow ring after reveal finishes
            if (animTime > T_KICKOFF_START + T_KICKOFF_DUR) {
                val glowPhase = ((animTime - T_KICKOFF_START) * 1.15f) % 1f
                val glowAlpha = (1f - glowPhase) * 0.35f
                val expand = glowPhase * 16f
                Ui.roundedRectFilled(
                    game.shapes,
                    kickoffRect.x - expand, kickoffRect.y - expand,
                    kickoffRect.width + expand * 2f, kickoffRect.height + expand * 2f,
                    14f + expand * 0.4f,
                    Color(0.35f, 0.95f, 0.55f, glowAlpha)
                )
            }

            val kOff = (1f - kickoffT) * 8f
            val pressedKick = pressed == "kickoff"
            val yOff = if (pressedKick) -3f else 0f
            val topCol = if (pressedKick) Color(0.16f, 0.58f, 0.24f, 1f) else Color(0.24f, 0.78f, 0.36f, 1f)
            val botCol = if (pressedKick) Color(0.10f, 0.44f, 0.18f, 1f) else Color(0.14f, 0.58f, 0.24f, 1f)
            val a = kickoffT
            Ui.shadow(game.shapes, kickoffRect.x, kickoffRect.y + yOff + kOff,
                kickoffRect.width, kickoffRect.height, 14f,
                (if (pressedKick) 0.15f else 0.40f) * a)
            roundedGradient(game.shapes, kickoffRect.x, kickoffRect.y + yOff + kOff,
                kickoffRect.width, kickoffRect.height, 14f,
                topCol.cpy().apply { this.a = a }, botCol.cpy().apply { this.a = a }, 12)
        }

        game.shapes.end()

        // ============================================================
        //                       TEXT PASS
        // ============================================================
        game.batch.projectionMatrix = proj
        game.batch.begin()

        // Top strip text
        drawCentered("PRE-MATCH LINEUP", w / 2f, topStripY + topStripH / 2f + topStripOffsetY,
            1.35f, Color(1f, 1f, 1f, bannerSlideT))
        drawLeft(compName, marginX + 8f, topStripY + topStripH / 2f + topStripOffsetY,
            0.85f, Color(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, bannerSlideT))

        // Banner text — team names
        val hNameX = homeBadgeX + badgeW + 14f
        val hNameMaxW = (w / 2f - centerW / 2f) - hNameX - 8f
        val aNameRightX = awayBadgeX - 14f
        val aNameMaxW = (w / 2f - centerW / 2f) - (w - aNameRightX) - 8f

        drawLeft(
            fitText(hTeam.name.uppercase(), hNameMaxW, 1.55f),
            hNameX, bY + bannerH / 2f + 10f,
            1.55f, Color(1f, 1f, 1f, homeBannerT)
        )
        drawLeft("HOME", hNameX, bY + bannerH / 2f - 20f,
            0.72f, Color(1f, 1f, 1f, 0.75f * homeBannerT))

        drawRight(
            fitText(aTeam.name.uppercase(), aNameMaxW, 1.55f),
            aNameRightX, bY + bannerH / 2f + 10f,
            1.55f, Color(1f, 1f, 1f, awayBannerT)
        )
        drawRight("AWAY", aNameRightX, bY + bannerH / 2f - 20f,
            0.72f, Color(1f, 1f, 1f, 0.75f * awayBannerT))

        // Badge text — short codes
        drawCentered(hTeam.short, homeBadgeX + badgeW / 2f, homeBadgeY + badgeH / 2f,
            1.05f, Color(1f, 1f, 1f, homeBannerT))
        drawCentered(aTeam.short, awayBadgeX + badgeW / 2f, awayBadgeY + badgeH / 2f,
            1.05f, Color(1f, 1f, 1f, awayBannerT))

        // VS text
        if (vsT > 0.05f) {
            drawCentered("VS", vsCx, vsCy, 1.35f * vsT, Color(1f, 1f, 1f, vsAlpha))
        }

        // Info strip text
        drawLeft("${hForm.name}  ·  AVG $hAvg", homeX + 10f, infoStripY + infoStripH / 2f + infoOffsetY,
            0.9f, Color(Palette.TEXT_PRIMARY.r, Palette.TEXT_PRIMARY.g, Palette.TEXT_PRIMARY.b, infoT))
        drawRight("${aForm.name}  ·  AVG $aAvg", awayX + halfW - 10f, infoStripY + infoStripH / 2f + infoOffsetY,
            0.9f, Color(Palette.TEXT_PRIMARY.r, Palette.TEXT_PRIMARY.g, Palette.TEXT_PRIMARY.b, infoT))

        // ---- Player dot text ----
        drawDotsTextStaggered(homeX, pitchBottom, halfW, pitchH, hAssigned,
            mirror = false, startBase = T_HOME_DOTS_START)
        drawDotsTextStaggered(awayX, pitchBottom, halfW, pitchH, aAssigned,
            mirror = true, startBase = T_AWAY_DOTS_START)

        // ---- Subs text ----
        if (subsT > 0f) {
            val a = subsT
            drawLeft("SUBS (${hBench.size})", homeX + 14f, subsY + subsH - 12f,
                0.72f, Color(Palette.TEXT_MUTED.r, Palette.TEXT_MUTED.g, Palette.TEXT_MUTED.b, a))
            drawRight("SUBS (${aBench.size})", awayX + halfW - 14f, subsY + subsH - 12f,
                0.72f, Color(Palette.TEXT_MUTED.r, Palette.TEXT_MUTED.g, Palette.TEXT_MUTED.b, a))

            val hNames = hBench.sortedByDescending { it.rating }.take(6)
                .joinToString("  ·  ") { "${shortName(it.name, 11)} ${it.rating}" }
            val aNames = aBench.sortedByDescending { it.rating }.take(6)
                .joinToString("  ·  ") { "${shortName(it.name, 11)} ${it.rating}" }
            if (hNames.isNotEmpty()) {
                drawLeft(fitText(hNames, halfW - 28f, 0.62f), homeX + 14f, subsY + 16f,
                    0.62f, Color(Palette.TEXT_PRIMARY.r, Palette.TEXT_PRIMARY.g, Palette.TEXT_PRIMARY.b, a))
            }
            if (aNames.isNotEmpty()) {
                drawRight(fitText(aNames, halfW - 28f, 0.62f), awayX + halfW - 14f, subsY + 16f,
                    0.62f, Color(Palette.TEXT_PRIMARY.r, Palette.TEXT_PRIMARY.g, Palette.TEXT_PRIMARY.b, a))
            }
        }

        // ---- KICK OFF text ----
        if (kickoffT > 0f) {
            val kOff = (1f - kickoffT) * 8f
            val pressedKickT = pressed == "kickoff"
            val yOffT = if (pressedKickT) -3f else 0f
            drawCentered("KICK OFF", kickoffRect.x + kickoffRect.width / 2f,
                kickoffRect.y + yOffT + kOff + kickoffRect.height / 2f,
                1.4f, Color(1f, 1f, 1f, kickoffT))
        }

        // ---- Skip hint ----
        if (animTime < T_REVEAL_TOTAL) {
            val hintAlpha = (0.75f * (1f - animTime / T_REVEAL_TOTAL)).coerceIn(0f, 0.75f)
            drawRight("tap to skip", w - 16f, 6f, 0.6f, Color(1f, 1f, 1f, hintAlpha))
        }

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)
        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    // ==================== PITCH ====================
    private fun drawPitch(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float) {
        // Base grass
        shapes.setColor(0.09f, 0.30f, 0.14f, 1f)
        shapes.rect(x, y, w, h)

        // Subtle vertical gradient bands (darker at bottom, lighter at top)
        val bands = 16
        val bh = h / bands
        for (i in 0 until bands) {
            val t = i / (bands - 1f)
            val shade = 0.06f + 0.04f * t
            shapes.setColor(0.08f + shade * 0.4f, 0.28f + shade * 1.2f, 0.12f + shade * 0.5f, 1f)
            shapes.rect(x, y + i * bh, w, bh + 1f)
        }

        // Border
        shapes.setColor(1f, 1f, 1f, 0.45f)
        shapes.rect(x, y, w, 1.5f)
        shapes.rect(x, y + h - 1.5f, w, 1.5f)
        shapes.rect(x, y, 1.5f, h)
        shapes.rect(x + w - 1.5f, y, 1.5f, h)

        // Center line
        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.rect(x + w / 2f - 1f, y, 2f, h)

        // Center circle (ring using pitch color cutout)
        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.circle(x + w / 2f, y + h / 2f, 28f, 32)
        shapes.setColor(0.13f, 0.36f, 0.17f, 1f)
        shapes.circle(x + w / 2f, y + h / 2f, 26f, 32)

        // Penalty boxes
        val boxW = 55f
        val boxH = h * 0.5f
        val boxY = y + (h - boxH) / 2f
        shapes.setColor(1f, 1f, 1f, 0.30f)
        // Left box
        shapes.rect(x, boxY, boxW, 1.5f)
        shapes.rect(x, boxY + boxH - 1.5f, boxW, 1.5f)
        shapes.rect(x + boxW - 1.5f, boxY, 1.5f, boxH)
        // Right box
        shapes.rect(x + w - boxW, boxY, boxW, 1.5f)
        shapes.rect(x + w - boxW, boxY + boxH - 1.5f, boxW, 1.5f)
        shapes.rect(x + w - boxW, boxY, 1.5f, boxH)

        // Goal boxes (smaller)
        val gBoxW = 26f
        val gBoxH = h * 0.24f
        val gBoxY = y + (h - gBoxH) / 2f
        shapes.setColor(1f, 1f, 1f, 0.24f)
        shapes.rect(x, gBoxY, gBoxW, 1.5f)
        shapes.rect(x, gBoxY + gBoxH - 1.5f, gBoxW, 1.5f)
        shapes.rect(x + gBoxW - 1.5f, gBoxY, 1.5f, gBoxH)
        shapes.rect(x + w - gBoxW, gBoxY, gBoxW, 1.5f)
        shapes.rect(x + w - gBoxW, gBoxY + gBoxH - 1.5f, gBoxW, 1.5f)
        shapes.rect(x + w - gBoxW, gBoxY, 1.5f, gBoxH)
    }

    // ==================== DOTS (SHAPES) ====================
    private fun drawDotsStaggered(shapes: ShapeRenderer,
                                  px: Float, py: Float, pw: Float, ph: Float,
                                  assigned: List<Pair<FormPos, Player>>,
                                  mirror: Boolean, startBase: Float) {
        assigned.forEachIndexed { idx, (pos, _) ->
            val startT = startBase + idx * T_DOT_STAGGER
            val localT = ((animTime - startT) / T_DOT_DUR).coerceIn(0f, 1f)
            if (localT <= 0f) return@forEachIndexed
            val scale = easeOutBack(localT)
            val alpha = localT.coerceAtMost(1f)
            val (cx, cy) = dotCenter(px, py, pw, ph, pos, mirror)
            drawPlayerDot(shapes, cx, cy, DOT_R * scale, roleColor(pos.role), alpha)
        }
    }

    private fun drawPlayerDot(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float, posCol: Color, alpha: Float) {
        if (r <= 0.5f || alpha <= 0f) return
        // Drop shadow
        shapes.setColor(0f, 0f, 0f, 0.55f * alpha)
        shapes.circle(cx, cy - r * 0.18f, r + 1.5f, 22)
        // Outer glow (position color)
        shapes.setColor(posCol.r, posCol.g, posCol.b, 0.32f * alpha)
        shapes.circle(cx, cy, r + 3f, 22)
        // White ring
        shapes.setColor(1f, 1f, 1f, 0.92f * alpha)
        shapes.circle(cx, cy, r, 22)
        // Main darkened position color
        shapes.setColor(posCol.r * 0.72f, posCol.g * 0.72f, posCol.b * 0.72f, alpha)
        shapes.circle(cx, cy, r - 2.5f, 22)
        // Glass highlight
        shapes.setColor(1f, 1f, 1f, 0.14f * alpha)
        shapes.circle(cx, cy + r * 0.35f, r * 0.5f, 16)
    }

    // ==================== DOTS (TEXT) ====================
    private fun drawDotsTextStaggered(px: Float, py: Float, pw: Float, ph: Float,
                                      assigned: List<Pair<FormPos, Player>>,
                                      mirror: Boolean, startBase: Float) {
        assigned.forEachIndexed { idx, (pos, player) ->
            val startT = startBase + idx * T_DOT_STAGGER
            val localT = ((animTime - startT) / T_DOT_DUR).coerceIn(0f, 1f)
            if (localT <= 0f) return@forEachIndexed
            val scale = easeOutBack(localT)
            val alpha = localT.coerceAtMost(1f)
            val (cx, cy) = dotCenter(px, py, pw, ph, pos, mirror)
            val r = DOT_R * scale
            // Rating inside dot — white with subtle shadow (draw twice for shadow)
            drawCentered("${player.rating}", cx + 0.7f, cy - 0.7f, 0.78f * scale,
                Color(0f, 0f, 0f, 0.65f * alpha))
            drawCentered("${player.rating}", cx, cy, 0.78f * scale,
                Color(1f, 1f, 1f, alpha))
            // Short name below dot
            drawCentered(shortName(player.name, 14), cx, cy - r - 11f, 0.58f,
                Color(1f, 1f, 1f, alpha))
        }
    }

    // ==================== UI HELPERS ====================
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
