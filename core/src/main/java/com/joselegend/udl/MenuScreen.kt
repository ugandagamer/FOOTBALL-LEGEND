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
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class MenuScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val hitTargets = mutableListOf<HitTarget>()

    private var downX = 0f
    private var downY = 0f
    private var downTarget: HitTarget? = null
    private var touchMoved = false
    private var pressedSpec: CardSpec? = null
    private var pressedContinueLeague = false

    // Ticker cache (refreshed in show())
    private var cachedTransfers: List<TransferRecord> = emptyList()

    private data class HitTarget(
        val rect: Rectangle,
        val action: () -> Unit,
        val spec: CardSpec? = null,
        val isContinueLeague: Boolean = false
    )

    private enum class Emblem { CAREER, BALL, GEAR, SHIELD, CARD, CUP, JERSEY, CROWN, NEWS }

    private data class CardSpec(
        val title: String,
        val footer: String,
        val top: Color,
        val bottom: Color,
        val emblem: Emblem,
        val artFile: String? = null,
        val action: (UdlGame) -> Unit
    )

    private data class LaidOut(
        val spec: CardSpec,
        val x: Float, val y: Float, val w: Float, val h: Float,
        val big: Boolean,
        val emblemCx: Float, val emblemCy: Float, val emblemR: Float,
        val textLeft: Float
    )

    private val careerCard = CardSpec(
        "CAREER", "Your chance to build the best team on the planet",
        Color(1f, 0.63f, 0.25f, 1f), Color(0.93f, 0.2f, 0.16f, 1f), Emblem.CAREER, "career.png"
    ) { it.setScreen(CareerScreen(it)) }

    private val quickCard = CardSpec(
        "QUICK MATCH", "Pick teams and play",
        Color(0.24f, 0.56f, 0.98f, 1f), Color(0.07f, 0.32f, 0.78f, 1f), Emblem.BALL, "quick_match.png"
    ) {
        it.matchContext = MatchContext.QUICK
        it.setScreen(MatchSetupScreen(it))
    }

    private val settingsCard = CardSpec(
        "SETTINGS", "Difficulty, duration, camera",
        Color(0.22f, 0.83f, 0.96f, 1f), Color(0.05f, 0.56f, 0.82f, 1f), Emblem.GEAR, "settings.png"
    ) { it.setScreen(SettingsScreen(it)) }

    private val leagueCard = CardSpec(
        "PLAY LEAGUE", "Premier League, La Liga & more",
        Color(0.25f, 0.68f, 1f, 1f), Color(0.06f, 0.36f, 0.78f, 1f), Emblem.SHIELD, "league.png"
    ) { game ->
        val savedLeague = game.leagueState
        if (savedLeague != null && !savedLeague.isComplete()) {
            game.matchContext = MatchContext.LEAGUE
            game.setScreen(LeagueScreen(game))
        } else {
            game.setScreen(LeagueSelectScreen(game))
        }
    }

    private val transferCard = CardSpec(
        "TRANSFERS", "Improve your squad",
        Color(0.98f, 0.34f, 0.36f, 1f), Color(0.78f, 0.09f, 0.15f, 1f), Emblem.CARD, "transfers.png"
    ) { it.setScreen(TransferScreen(it)) }

    private val tournamentsCard = CardSpec(
        "TOURNAMENTS", "Champions League, World Cup, AFCON",
        Color(0.2f, 0.26f, 0.4f, 1f), Color(0.08f, 0.11f, 0.19f, 1f), Emblem.CUP, "tournaments.png"
    ) { it.setScreen(TournamentsScreen(it)) }

    private val teamCard = CardSpec(
        "TEAM MANAGEMENT", "Squad, formation, subs",
        Color(0.24f, 0.3f, 0.42f, 1f), Color(0.11f, 0.15f, 0.24f, 1f), Emblem.JERSEY, "team_management.png"
    ) { it.setScreen(TeamManagementScreen(it)) }

    private val teamNewsCard = CardSpec(
        "TEAM NEWS", "Every club, squad & formation",
        Color(0.55f, 0.35f, 0.90f, 1f), Color(0.30f, 0.15f, 0.60f, 1f), Emblem.NEWS, "team_news.png"
    ) { it.setScreen(TeamNewsScreen(it)) }

    private val masterCard = CardSpec(
        "MASTER LEAGUE", "Build your dream team",
        Color(0.96f, 0.76f, 0.28f, 1f), Color(0.72f, 0.5f, 0.12f, 1f), Emblem.CROWN, "master_league.png"
    ) { it.setScreen(MasterLeagueScreen(it)) }

    override fun show() {
        val ml = game.masterLeague
        cachedTransfers = if (ml != null) {
            ml.transferLog.takeLast(3).reversed()
        } else {
            loadTransfersFromSave()
        }

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x
                downY = tmp.y
                touchMoved = false
                downTarget = hitTargets.firstOrNull { it.rect.contains(tmp.x, tmp.y) }
                pressedSpec = downTarget?.spec
                pressedContinueLeague = downTarget?.isContinueLeague == true
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) {
                    touchMoved = true
                    pressedSpec = null
                    pressedContinueLeague = false
                    downTarget = null
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (!touchMoved) downTarget?.action?.invoke()
                downTarget = null
                pressedSpec = null
                pressedContinueLeague = false
                return true
            }
        }
    }

    // ==================== TICKER HELPERS ====================

    private fun recentTransfers(): List<TransferRecord> {
        val ml = game.masterLeague
        if (ml != null) return ml.transferLog.takeLast(3).reversed()
        return cachedTransfers
    }

    private fun loadTransfersFromSave(): List<TransferRecord> {
        return try {
            val f = Gdx.files.local("ml_save.json")
            if (!f.exists()) return emptyList()
            val root = JsonReader().parse(f)
            val trArr = root.get("transfers") ?: return emptyList()
            if (!trArr.isArray) return emptyList()
            val all = mutableListOf<TransferRecord>()
            for (tr in trArr) {
                all.add(TransferRecord(
                    tr.getInt("w", 0), tr.getInt("s", 1),
                    tr.getString("p", ""), tr.getString("f", ""), tr.getString("t", ""),
                    tr.getInt("fee", 0)
                ))
            }
            all.takeLast(3).reversed()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun formatFeeShort(fee: Int): String = when {
        fee >= 1_000_000 -> "$" + (fee / 1_000_000) + "M"
        fee >= 1_000 -> "$" + (fee / 1_000) + "K"
        else -> "$" + fee
    }

    override fun render(delta: Float) {
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // Menu background image (falls back to Palette.BG_DARK if menu.png is not uploaded yet)
        ScreenArt.drawScreenBackground(
            batch = game.batch,
            shapes = game.shapes,
            proj = proj,
            w = w,
            h = h,
            fileName = "menu.png",
            fallbackColor = Palette.BG_DARK,
            scrimAlpha = 0.25f
        )

        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        hitTargets.clear()

        val ls = game.leagueState
        val hasSavedLeague = ls != null && !ls.isComplete()

        val margin = 20f
        val gap = 12f
        val topBarH = 78f
        val continueBarH = if (hasSavedLeague) 42f else 0f
        val contentTop = h - topBarH - continueBarH - (if (hasSavedLeague) 14f else 12f)
        val usable = w - margin * 2f
        val row1H = if (hasSavedLeague) 186f else 200f
        val row2H = if (hasSavedLeague) 176f else 190f
        val row3H = if (hasSavedLeague) 130f else 140f
        val bigW = usable * 0.46f
        val smallW = (usable - bigW - gap * 2f) / 2f
        val thirdW = (usable - gap * 2f) / 3f

        val row1Y = contentTop - row1H
        val row2Y = row1Y - gap - row2H
        val row3Y = row2Y - gap - row3H

        val continueRect = Rectangle(margin, h - topBarH - continueBarH - 6f, usable, continueBarH)
        if (hasSavedLeague) {
            hitTargets.add(
                HitTarget(
                    rect = continueRect,
                    action = {
                        game.matchContext = MatchContext.LEAGUE
                        game.setScreen(LeagueScreen(game))
                    },
                    isContinueLeague = true
                )
            )
        }

        val laid = mutableListOf<LaidOut>()

        fun addCard(spec: CardSpec, x: Float, y: Float, cw: Float, ch: Float, big: Boolean) {
            val row3 = !big && ch <= 150f
            val emblemR = if (big) 40f else if (row3) 28f else 30f
            val emblemCx = if (big) x + 92f else if (row3) x + 66f else x + cw / 2f
            val emblemCy = y + (ch - 26f - 34f) / 2f + 26f
            val textLeft = if (big) x + 184f else if (row3) x + 128f else x + 16f
            laid.add(LaidOut(spec, x, y, cw, ch, big, emblemCx, emblemCy, emblemR, textLeft))
            hitTargets.add(HitTarget(Rectangle(x, y, cw, ch), { spec.action(game) }, spec))
        }

        addCard(careerCard, margin, row1Y, bigW, row1H, true)
        addCard(quickCard, margin + bigW + gap, row1Y, smallW, row1H, false)
        addCard(settingsCard, margin + bigW + gap + smallW + gap, row1Y, smallW, row1H, false)
        addCard(leagueCard, margin, row2Y, bigW, row2H, true)
        addCard(transferCard, margin + bigW + gap, row2Y, smallW, row2H, false)
        addCard(tournamentsCard, margin + bigW + gap + smallW + gap, row2Y, smallW, row2H, false)
        addCard(teamCard, margin, row3Y, thirdW, row3H, false)
        addCard(teamNewsCard, margin + thirdW + gap, row3Y, thirdW, row3H, false)
        addCard(masterCard, margin + (thirdW + gap) * 2f, row3Y, thirdW, row3H, false)

        val iconSize = 44f
        val iconY = h - topBarH + (topBarH - iconSize) / 2f
        val iconXs = floatArrayOf(16f, 16f + iconSize + 8f, 16f + (iconSize + 8f) * 2f)
        val freeX = 176f
        val pillY = h - topBarH + 16f
        val freeW = 150f
        val freeH = 46f
        val banW = 150f
        val banH = 46f
        val ban1X = freeX + freeW + 12f
        val ban2X = ban1X + banW + 10f

        val managerW = 200f
        val gemsW = 112f
        val coinsW = 112f
        val pillsY = h - topBarH + 18f
        val pillsH = 42f
        val managerX = w - 16f - managerW
        val coinsX = managerX - 8f - coinsW
        val gemsX = coinsX - 8f - gemsW

        val team = game.playerTeam ?: Db.allTeams().first()
        val career = game.career
        val ml = game.masterLeague
        val titles = career.leagueTitles + career.cupTitles + career.tournamentTitles

        val tickerTransfers = recentTransfers()

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        if (ScreenArt.get("menu.png") == null) {
            roundedGradient(
                game.shapes, 0f, 0f, w, h, 0f,
                Color(0.13f, 0.18f, 0.28f, 1f), Color(0.07f, 0.1f, 0.16f, 1f), 20
            )
        }

        game.shapes.setColor(0.04f, 0.06f, 0.1f, 0.94f)
        game.shapes.rect(0f, h - topBarH, w, topBarH)

        if (hasSavedLeague) {
            val yOff = if (pressedContinueLeague) -2f else 0f
            Ui.shadow(game.shapes, continueRect.x, continueRect.y + yOff, continueRect.width, continueRect.height, 10f, 0.35f)
            roundedGradient(
                game.shapes, continueRect.x, continueRect.y + yOff, continueRect.width, continueRect.height, 10f,
                Color(1f, 0.85f, 0.32f, 1f), Color(0.82f, 0.56f, 0.08f, 1f), 12
            )
        }

        for (x in iconXs) {
            roundedRect(game.shapes, x, iconY, iconSize, iconSize, 8f, Color(0.16f, 0.21f, 0.3f, 1f))
        }
        hitTargets.add(HitTarget(Rectangle(iconXs[1], iconY, iconSize, iconSize), { game.setScreen(SettingsScreen(game)) }))
        hitTargets.add(HitTarget(Rectangle(iconXs[2], iconY, iconSize, iconSize), { game.setScreen(CareerScreen(game)) }))

        val shareCx = iconXs[0] + iconSize / 2f
        val shareCy = iconY + iconSize / 2f
        game.shapes.setColor(0.85f, 0.9f, 0.98f, 1f)
        game.shapes.circle(shareCx - 8f, shareCy, 4.2f, 12)
        game.shapes.circle(shareCx + 8f, shareCy + 9f, 4.2f, 12)
        game.shapes.circle(shareCx + 8f, shareCy - 9f, 4.2f, 12)

        val gearCx = iconXs[1] + iconSize / 2f
        val gearCy = iconY + iconSize / 2f
        game.shapes.setColor(0.85f, 0.9f, 0.98f, 1f)
        game.shapes.circle(gearCx, gearCy, 12f, 20)
        game.shapes.circle(gearCx, gearCy + 13f, 3.5f, 10)
        game.shapes.circle(gearCx, gearCy - 13f, 3.5f, 10)
        game.shapes.circle(gearCx + 13f, gearCy, 3.5f, 10)
        game.shapes.circle(gearCx - 13f, gearCy, 3.5f, 10)
        game.shapes.setColor(0.16f, 0.21f, 0.3f, 1f)
        game.shapes.circle(gearCx, gearCy, 5.5f, 14)

        val infoCx = iconXs[2] + iconSize / 2f
        val infoCy = iconY + iconSize / 2f
        game.shapes.setColor(0.85f, 0.92f, 1f, 1f)
        game.shapes.circle(infoCx, infoCy, 13f, 20)

        roundedGradient(
            game.shapes, freeX, pillY, freeW, freeH, 10f,
            Color(0.24f, 0.86f, 0.96f, 1f), Color(0.05f, 0.56f, 0.72f, 1f), 14
        )
        game.shapes.setColor(1f, 0.86f, 0.28f, 1f)
        game.shapes.circle(freeX + 26f, pillY + freeH / 2f, 12f, 18)
        game.shapes.setColor(0.86f, 0.66f, 0.12f, 1f)
        game.shapes.circle(freeX + 26f, pillY + freeH / 2f, 7f, 14)
        hitTargets.add(HitTarget(Rectangle(freeX, pillY, freeW, freeH), { game.setScreen(CareerScreen(game)) }))

        roundedGradient(
            game.shapes, ban1X, pillY, banW, banH, 10f,
            Color(0.48f, 0.24f, 0.18f, 1f), Color(0.24f, 0.1f, 0.09f, 1f), 12
        )
        val ban1Prog = if (ml != null) (ml.seasonNumber.coerceAtMost(10) / 10f).coerceAtLeast(0.1f) else 0.08f
        roundedRect(game.shapes, ban1X + 8f, pillY + 6f, banW - 16f, 6f, 3f, Color(0f, 0f, 0f, 0.45f))
        roundedRect(game.shapes, ban1X + 8f, pillY + 6f, (banW - 16f) * ban1Prog, 6f, 3f, Color(0.97f, 0.8f, 0.25f, 1f))
        hitTargets.add(HitTarget(Rectangle(ban1X, pillY, banW, banH), { game.setScreen(MasterLeagueScreen(game)) }))

        roundedGradient(
            game.shapes, ban2X, pillY, banW, banH, 10f,
            Color(0.2f, 0.42f, 0.78f, 1f), Color(0.08f, 0.2f, 0.48f, 1f), 12
        )
        val ban2Prog = (titles / 5f).coerceIn(0.08f, 1f)
        roundedRect(game.shapes, ban2X + 8f, pillY + 6f, banW - 16f, 6f, 3f, Color(0f, 0f, 0f, 0.45f))
        roundedRect(game.shapes, ban2X + 8f, pillY + 6f, (banW - 16f) * ban2Prog, 6f, 3f, Color(0.4f, 0.95f, 0.5f, 1f))
        hitTargets.add(
            HitTarget(
                Rectangle(ban2X, pillY, banW, banH),
                {
                    if (hasSavedLeague) {
                        game.matchContext = MatchContext.LEAGUE
                        game.setScreen(LeagueScreen(game))
                    } else {
                        game.setScreen(TournamentsScreen(game))
                    }
                }
            )
        )

        roundedGradient(
            game.shapes, gemsX, pillsY, gemsW, pillsH, 10f,
            Color(0.18f, 0.62f, 0.98f, 1f), Color(0.05f, 0.34f, 0.7f, 1f), 12
        )
        drawDiamond(game.shapes, gemsX + 24f, pillsY + pillsH / 2f, 12f, Color(0.65f, 0.9f, 1f, 1f))
        drawDiamond(game.shapes, gemsX + 24f, pillsY + pillsH / 2f, 6f, Color(0.35f, 0.7f, 0.95f, 1f))

        roundedGradient(
            game.shapes, coinsX, pillsY, coinsW, pillsH, 10f,
            Color(1f, 0.85f, 0.3f, 1f), Color(0.82f, 0.58f, 0.08f, 1f), 12
        )
        game.shapes.setColor(1f, 0.93f, 0.55f, 1f)
        game.shapes.circle(coinsX + 24f, pillsY + pillsH / 2f, 12f, 18)
        game.shapes.setColor(0.82f, 0.58f, 0.08f, 1f)
        game.shapes.circle(coinsX + 24f, pillsY + pillsH / 2f, 6.5f, 14)

        val badgeCx = managerX + 24f
        val badgeCy = h - topBarH + topBarH / 2f
        val hasBadgePng = ScreenArt.getTeamBadge(team.name, team.short) != null
        if (!hasBadgePng) {
            drawShieldBadge(game.shapes, badgeCx, badgeCy, 20f, team.primary)
        }
        for (i in 0 until 5) {
            game.shapes.setColor(1f, 0.86f, 0.2f, 1f)
            drawStar(game.shapes, managerX + 56f + i * 15f, h - 59f, 6.5f, 2.9f)
        }

        val cardArtDrawn = BooleanArray(laid.size)
        for ((idx, c) in laid.withIndex()) {
            Ui.shadow(game.shapes, c.x, c.y, c.w, c.h, 12f, 0.38f)
            val hasArt = c.spec.artFile?.let { ScreenArt.get(it) != null } == true
            cardArtDrawn[idx] = hasArt
            if (!hasArt) {
                roundedGradient(game.shapes, c.x, c.y, c.w, c.h, 12f, c.spec.top, c.spec.bottom, 28)
            }
        }
        game.shapes.end()

        // Draw card images and uploaded club badge PNGs
        game.batch.projectionMatrix = proj
        game.batch.begin()
        for ((idx, c) in laid.withIndex()) {
            if (cardArtDrawn[idx]) {
                ScreenArt.drawCardArt(game.batch, c.x, c.y, c.w, c.h, c.spec.artFile, scrimAlpha = 0.14f)
            }
        }
        val drewBadgePng = ScreenArt.drawTeamBadge(
            batch = game.batch,
            teamName = team.name,
            cx = badgeCx,
            cy = badgeCy,
            r = 20f,
            shortCode = team.short
        )
        game.batch.end()

        // Header bands, footers, emblems, pressed overlay & ticker
        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)
        for ((idx, c) in laid.withIndex()) {
            topRoundedBand(game.shapes, c.x, c.y + c.h - 34f, c.w, 34f, 12f, Color(0f, 0f, 0f, 0.42f), 8)
            bottomRoundedBand(game.shapes, c.x, c.y, c.w, 26f, 12f, Color(0.96f, 0.97f, 0.98f, 0.95f), 8)
            if (!cardArtDrawn[idx]) {
                drawEmblem(game.shapes, c.spec.emblem, c.emblemCx, c.emblemCy, c.emblemR)
            }
        }

        pressedSpec?.let { spec ->
            laid.firstOrNull { it.spec === spec }?.let { c ->
                roundedRect(game.shapes, c.x, c.y, c.w, c.h, 12f, Color(0f, 0f, 0f, 0.22f))
            }
        }

        val careerLayout = laid.firstOrNull { it.spec === careerCard }
        if (careerLayout != null) {
            val baseY = careerLayout.y + careerLayout.h - 34f
            val starCy = baseY - 52f
            for (i in 0 until 5) {
                game.shapes.setColor(1f, 0.86f, 0.2f, 1f)
                drawStar(game.shapes, careerLayout.textLeft + 10f + i * 22f, starCy, 8f, 3.6f)
            }
        }

        if (tickerTransfers.isNotEmpty()) {
            val tX = margin
            val tY = 32f
            val tW = w - margin * 2f
            val tH = 40f

            Ui.shadow(game.shapes, tX, tY, tW, tH, 10f, 0.32f)
            Ui.roundedRectBordered(game.shapes, tX, tY, tW, tH, 10f,
                Palette.SURFACE, Palette.BORDER, 1.5f)
            Ui.roundedRectFilled(game.shapes, tX + 4f, tY + 6f, 4f, tH - 12f, 2f,
                Color(1f, 0.55f, 0.15f, 1f))

            val items = tickerTransfers.take(3)
            val usableW = tW - 20f
            val gapW = 10f
            val itemW = (usableW - gapW * (items.size - 1)) / items.size

            items.forEachIndexed { i, tr ->
                val itemX = tX + 10f + i * (itemW + gapW)
                val isLoan = tr.playerName.contains("(LOAN)")
                val dotCol = if (isLoan) Color(0.35f, 0.62f, 1f, 1f) else Color(1f, 0.55f, 0.15f, 1f)
                game.shapes.color = dotCol
                game.shapes.circle(itemX + 6f, tY + tH / 2f, 5f, 12)

                if (i < items.size - 1) {
                    game.shapes.color = Color(1f, 1f, 1f, 0.15f)
                    game.shapes.rect(itemX + itemW + gapW / 2f - 1f, tY + 8f, 2f, tH - 16f)
                }
            }
        }

        roundedRect(game.shapes, margin, 6f, w - margin * 2f, 22f, 6f, Color(0f, 0f, 0f, 0.55f))

        game.shapes.end()

        game.shapes.projectionMatrix = proj
        game.shapes.begin(ShapeRenderer.ShapeType.Line)

        if (hasSavedLeague) {
            val yOff = if (pressedContinueLeague) -2f else 0f
            roundedRectOutline(
                game.shapes, continueRect.x, continueRect.y + yOff, continueRect.width, continueRect.height,
                10f, Color(1f, 0.95f, 0.72f, 0.9f)
            )
        }
        for (c in laid) {
            val outlineColor = if (c.spec === pressedSpec) Color(1f, 0.95f, 0.7f, 1f) else Color(1f, 1f, 1f, 0.85f)
            roundedRectOutline(game.shapes, c.x, c.y, c.w, c.h, 12f, outlineColor)
        }
        game.shapes.setColor(0.85f, 0.9f, 0.98f, 1f)
        game.shapes.line(shareCx - 8f, shareCy, shareCx + 8f, shareCy + 9f)
        game.shapes.line(shareCx - 8f, shareCy, shareCx + 8f, shareCy - 9f)

        game.shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()

        if (hasSavedLeague && ls != null) {
            val yOff = if (pressedContinueLeague) -2f else 0f
            val label = "CONTINUE ${ls.name.uppercase()}  ·  ROUND ${ls.currentRound + 1}/${ls.fixtures.size}"
            drawTextCentered(
                fitText(label, continueRect.width - 36f, 0.95f),
                continueRect.x + continueRect.width / 2f,
                continueRect.y + yOff + continueRect.height / 2f,
                0.95f,
                Color(0.08f, 0.06f, 0.02f, 1f)
            )
        }

        drawTextCentered("i", infoCx, infoCy, 1.4f, Color(0.06f, 0.1f, 0.16f, 1f))

        val freeTextCx = freeX + 40f + (freeW - 48f) / 2f
        drawTextCentered("FREE", freeTextCx, pillY + freeH - 13f, 0.72f, Color.WHITE)
        drawTextCentered("COINS", freeTextCx, pillY + 15f, 1f, Color.WHITE)

        drawTextCentered("MASTER LEAGUE", ban1X + banW / 2f, pillY + banH - 17f, 0.72f, Color.WHITE)
        drawTextCentered(
            if (ml != null) "SEASON ${ml.seasonNumber}" else "START",
            ban1X + banW / 2f, pillY + 17f, 0.62f, Color(1f, 0.9f, 0.6f, 1f)
        )
        drawTextCentered("TOURNAMENTS", ban2X + banW / 2f, pillY + banH - 17f, 0.72f, Color.WHITE)
        drawTextCentered(
            if (hasSavedLeague && ls != null) "R${ls.currentRound + 1}/${ls.fixtures.size}" else "TITLES $titles",
            ban2X + banW / 2f, pillY + 17f, 0.62f, Color(0.75f, 0.95f, 0.85f, 1f)
        )

        val gems = 54 + titles * 15
        val coins = 57 + career.goalsFor * 12 + career.wins * 40
        drawTextRight("$gems", gemsX + gemsW - 12f, pillsY + pillsH / 2f, 1.05f, Color.WHITE)
        drawTextRight("$coins", coinsX + coinsW - 12f, pillsY + pillsH / 2f, 1.05f, Color.WHITE)

        drawFitted("MANAGER", managerX + 56f, h - 24f, 0.72f, Color(0.8f, 0.86f, 0.92f, 1f), managerW - 60f)
        drawFitted(team.name, managerX + 56f, h - 42f, 0.9f, Color.WHITE, managerW - 60f)
        if (!drewBadgePng) {
            drawTextCentered(team.short, badgeCx, badgeCy, 0.72f, Color.WHITE)
        }

        for (c in laid) {
            val row3 = !c.big && c.h <= 150f
            val titleScale = when {
                c.big -> 1.6f
                row3 -> 1.25f
                else -> 1.35f
            }
            val headerCenterY = c.y + c.h - 17f

            val cardTitle = if (c.spec === leagueCard && hasSavedLeague) "CONTINUE LEAGUE" else c.spec.title
            val title = fitText(cardTitle, c.w - 62f, titleScale)
            game.font.data.setScale(titleScale)
            game.font.color = Color.WHITE
            layout.setText(game.font, title)
            game.font.draw(game.batch, layout, c.x + 14f, headerCenterY + layout.height / 2f)

            val chevScale = if (c.big) 1.5f else 1.2f
            drawTextRight(">>", c.x + c.w - 12f, headerCenterY, chevScale, Color(1f, 1f, 1f, 0.95f))

            val foot = fitText(c.spec.footer, c.w - 16f, 0.78f)
            drawTextCentered(foot, c.x + c.w / 2f, c.y + 13f, 0.78f, Color(0.12f, 0.13f, 0.16f, 1f))

            val maxW = c.w - (c.textLeft - c.x) - 16f
            val baseY = c.y + c.h - 34f

            when {
                c.spec === careerCard -> {
                    drawFitted(team.name, c.textLeft, baseY - 26f, 1.35f, Color.WHITE, maxW)
                    drawFitted("MATCHES ${career.matches}  ·  WINS ${career.wins}", c.textLeft, baseY - 78f, 0.95f, Color(0.96f, 0.98f, 1f, 1f), maxW)
                    drawFitted("GOALS ${career.goalsFor}  ·  AGAINST ${career.goalsAgainst}", c.textLeft, baseY - 100f, 0.95f, Color(0.96f, 0.98f, 1f, 1f), maxW)
                    drawFitted("TITLES WON $titles", c.textLeft, baseY - 122f, 0.95f, Color(1f, 0.96f, 0.78f, 1f), maxW)
                }
                c.spec === leagueCard -> {
                    drawFitted(ls?.name ?: "PICK A LEAGUE", c.textLeft, baseY - 26f, 1.35f, Color.WHITE, maxW)
                    val roundText = if (ls != null) "ROUND ${ls.currentRound + 1} / ${ls.fixtures.size}" else "FULL 20-TEAM LEAGUES"
                    drawFitted(roundText, c.textLeft, baseY - 58f, 0.95f, Color(0.96f, 0.98f, 1f, 1f), maxW)
                    val teamsText = if (ls != null) "TEAMS ${ls.teams.size}  ·  PLAYED ${ls.currentRound}" else "PL · LA LIGA · SERIE A · BUNDESLIGA"
                    drawFitted(teamsText, c.textLeft, baseY - 80f, 0.9f, Color(0.9f, 0.96f, 1f, 1f), maxW)
                }
                c.spec === teamCard -> {
                    drawFitted(team.name, c.textLeft, baseY - 24f, 1.1f, Color.WHITE, maxW)
                    drawFitted("SQUAD ${team.players.size}  ·  OVR ${team.overall}", c.textLeft, baseY - 48f, 0.85f, Color(0.9f, 0.95f, 1f, 1f), maxW)
                }
                c.spec === teamNewsCard -> {
                    drawFitted("ALL CLUBS", c.textLeft, baseY - 24f, 1.05f, Color.WHITE, maxW)
                    drawFitted("FULL CLUB PROFILES", c.textLeft, baseY - 48f, 0.82f, Color(1f, 0.96f, 0.8f, 1f), maxW)
                }
                c.spec === masterCard -> {
                    if (ml != null) {
                        drawFitted("SEASON ${ml.seasonNumber}", c.textLeft, baseY - 24f, 1.05f, Color.WHITE, maxW)
                        drawFitted("BUDGET \$${"%,d".format(ml.budget)}", c.textLeft, baseY - 48f, 0.85f, Color(1f, 0.96f, 0.8f, 1f), maxW)
                    } else {
                        drawFitted("START A CAREER", c.textLeft, baseY - 24f, 1.05f, Color.WHITE, maxW)
                        drawFitted("PICK YOUR CLUB", c.textLeft, baseY - 48f, 0.85f, Color(1f, 0.96f, 0.8f, 1f), maxW)
                    }
                }
            }
        }

        if (tickerTransfers.isNotEmpty()) {
            val tX = margin
            val tY = 32f
            val tW = w - margin * 2f
            val tH = 40f
            val items = tickerTransfers.take(3)
            val usableW = tW - 20f
            val gapW = 10f
            val itemW = (usableW - gapW * (items.size - 1)) / items.size

            items.forEachIndexed { i, tr ->
                val itemX = tX + 10f + i * (itemW + gapW)
                val isLoan = tr.playerName.contains("(LOAN)")
                val dotCol = if (isLoan) Color(0.35f, 0.62f, 1f, 1f) else Color(1f, 0.55f, 0.15f, 1f)
                val cleanName = if (isLoan) tr.playerName.replace(" (LOAN)", "") else tr.playerName

                val feeStr = if (isLoan) "LOAN" else formatFeeShort(tr.fee)
                val feeCol = if (isLoan) dotCol else Palette.ACCENT_GOLD

                val nameW = (itemW - 16f - 70f).coerceAtLeast(60f)
                drawFitted(cleanName, itemX + 16f, tY + 28f, 0.85f, Palette.TEXT_PRIMARY, nameW)
                drawTextRight(feeStr, itemX + itemW - 4f, tY + 28f, 0.78f, feeCol)

                drawFitted("${tr.fromTeam} → ${tr.toTeam}", itemX + 16f, tY + 10f, 0.62f, Palette.TEXT_MUTED, itemW - 16f)
            }
        }

        val ok = Db.datasetStatus.startsWith("OK")
        val diagColor = if (ok) Color(0.55f, 0.95f, 0.55f, 1f) else Color(1f, 0.72f, 0.35f, 1f)
        val diag = fitText("CSV: " + Db.datasetStatus, w - margin * 2f - 16f, 0.52f)
        game.font.data.setScale(0.52f)
        game.font.color = diagColor
        layout.setText(game.font, diag)
        game.font.draw(game.batch, layout, margin + 8f, 12f)

        game.font.data.setScale(1f)
        game.font.color.set(Color.WHITE)

        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h)
        shapes.rect(x, y + rr, rr, h - rr * 2f)
        shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16)
        shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16)
        shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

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

    private fun topRoundedBand(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        r: Float, color: Color, steps: Int
    ) {
        val rr = r.coerceAtMost(min(w, h))
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val distTop = (y + h) - sc
            var inset = 0f
            if (distTop < rr) {
                val d = rr - distTop
                inset = rr - sqrt(max(0f, rr * rr - d * d))
            }
            shapes.setColor(color)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun bottomRoundedBand(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        r: Float, color: Color, steps: Int
    ) {
        val rr = r.coerceAtMost(min(w, h))
        val sh = h / steps
        for (i in 0 until steps) {
            val ys = y + i * sh
            val sc = ys + sh / 2f
            val distBottom = sc - y
            var inset = 0f
            if (distBottom < rr) {
                val d = rr - distBottom
                inset = rr - sqrt(max(0f, rr * rr - d * d))
            }
            shapes.setColor(color)
            shapes.rect(x + inset, ys - 0.5f, w - inset * 2f, sh + 1f)
        }
    }

    private fun roundedRectOutline(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color
    ) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.line(x + rr, y, x + w - rr, y)
        shapes.line(x + rr, y + h, x + w - rr, y + h)
        shapes.line(x, y + rr, x, y + h - rr)
        shapes.line(x + w, y + rr, x + w, y + h - rr)
        shapes.arc(x + rr, y + rr, rr, 180f, 90f, 8)
        shapes.arc(x + w - rr, y + rr, rr, 270f, 90f, 8)
        shapes.arc(x + w - rr, y + h - rr, rr, 0f, 90f, 8)
        shapes.arc(x + rr, y + h - rr, rr, 90f, 90f, 8)
    }

    private fun drawStar(shapes: ShapeRenderer, cx: Float, cy: Float, rOuter: Float, rInner: Float) {
        val pts = FloatArray(20)
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) rOuter else rInner
            val a = (-90.0 + i * 36.0) * PI / 180.0
            pts[i * 2] = cx + (rad * cos(a)).toFloat()
            pts[i * 2 + 1] = cy + (rad * sin(a)).toFloat()
        }
        for (i in 0 until 10) {
            val j = (i + 1) % 10
            shapes.triangle(cx, cy, pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1])
        }
    }

    private fun drawDiamond(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float, color: Color) {
        shapes.setColor(color)
        val top = cy + r
        val bottom = cy - r
        val left = cx - r * 0.8f
        val right = cx + r * 0.8f
        shapes.triangle(cx, cy, left, cy, cx, top)
        shapes.triangle(cx, cy, cx, top, right, cy)
        shapes.triangle(cx, cy, right, cy, cx, bottom)
        shapes.triangle(cx, cy, cx, bottom, left, cy)
    }

    private fun drawShieldBadge(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float, primary: Color) {
        val w = r * 0.86f
        shapes.setColor(0.96f, 0.8f, 0.3f, 1f)
        shapes.rect(cx - w, cy - r * 0.1f, w * 2f, r * 0.9f)
        shapes.triangle(cx - w, cy - r * 0.1f, cx + w, cy - r * 0.1f, cx, cy - r * 1.05f)
        val dark = Color(
            (primary.r * 0.55f).coerceIn(0f, 1f),
            (primary.g * 0.55f).coerceIn(0f, 1f),
            (primary.b * 0.55f).coerceIn(0f, 1f), 1f
        )
        shapes.setColor(dark)
        val iw = w * 0.74f
        shapes.rect(cx - iw, cy - r * 0.02f, iw * 2f, r * 0.72f)
        shapes.triangle(cx - iw, cy - r * 0.02f, cx + iw, cy - r * 0.02f, cx, cy - r * 0.82f)
    }

    private fun drawTrophy(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float, withStar: Boolean) {
        shapes.setColor(0.97f, 0.8f, 0.28f, 1f)
        shapes.rect(cx - r * 0.62f, cy + r * 0.12f, r * 1.24f, r * 0.48f)
        shapes.triangle(cx - r * 0.62f, cy + r * 0.12f, cx + r * 0.62f, cy + r * 0.12f, cx, cy - r * 0.5f)
        shapes.circle(cx - r * 0.82f, cy + r * 0.34f, r * 0.24f, 12)
        shapes.circle(cx + r * 0.82f, cy + r * 0.34f, r * 0.24f, 12)
        shapes.rect(cx - r * 0.09f, cy - r * 0.86f, r * 0.18f, r * 0.4f)
        shapes.rect(cx - r * 0.42f, cy - r * 1.02f, r * 0.84f, r * 0.18f)
        if (withStar) {
            shapes.setColor(1f, 1f, 1f, 0.95f)
            drawStar(shapes, cx, cy + r * 0.32f, r * 0.3f, r * 0.13f)
        }
    }

    private fun drawEmblem(shapes: ShapeRenderer, emblem: Emblem, cx: Float, cy: Float, r: Float) {
        when (emblem) {
            Emblem.CAREER -> drawTrophy(shapes, cx, cy, r, true)
            Emblem.CUP -> drawTrophy(shapes, cx, cy, r, false)
            Emblem.BALL -> {
                shapes.setColor(0.97f, 0.97f, 0.98f, 1f)
                shapes.circle(cx, cy, r, 24)
                shapes.setColor(0.1f, 0.11f, 0.14f, 1f)
                shapes.circle(cx, cy, r * 0.34f, 12)
                val pr = r * 0.16f
                for (i in 0 until 5) {
                    val a = (i * 72.0 + 36.0) * PI / 180.0
                    shapes.circle(
                        cx + (r * 0.68f * cos(a)).toFloat(),
                        cy + (r * 0.68f * sin(a)).toFloat(), pr, 8
                    )
                }
            }
            Emblem.GEAR -> {
                shapes.setColor(0.92f, 0.95f, 1f, 1f)
                shapes.circle(cx, cy, r * 0.92f, 24)
                for (i in 0 until 8) {
                    val a = i * PI / 4.0
                    shapes.circle(
                        cx + (r * 0.86f * cos(a)).toFloat(),
                        cy + (r * 0.86f * sin(a)).toFloat(), r * 0.22f, 10
                    )
                }
                shapes.setColor(0.08f, 0.6f, 0.8f, 1f)
                shapes.circle(cx, cy, r * 0.4f, 16)
            }
            Emblem.SHIELD -> {
                val w = r * 0.86f
                shapes.setColor(0.96f, 0.8f, 0.3f, 1f)
                shapes.rect(cx - w, cy - r * 0.1f, w * 2f, r * 0.9f)
                shapes.triangle(cx - w, cy - r * 0.1f, cx + w, cy - r * 0.1f, cx, cy - r * 1.05f)
                shapes.setColor(0.1f, 0.22f, 0.4f, 1f)
                val iw = w * 0.72f
                shapes.rect(cx - iw, cy - r * 0.02f, iw * 2f, r * 0.72f)
                shapes.triangle(cx - iw, cy - r * 0.02f, cx + iw, cy - r * 0.02f, cx, cy - r * 0.82f)
                shapes.setColor(0.96f, 0.8f, 0.3f, 1f)
                drawStar(shapes, cx, cy + r * 0.28f, r * 0.3f, r * 0.13f)
            }
            Emblem.CARD -> {
                val cw = r * 0.78f
                val chh = r * 1.05f
                roundedRect(shapes, cx - cw, cy - chh, cw * 2f, chh * 2f, r * 0.2f, Color(0.98f, 0.8f, 0.3f, 1f))
                roundedRect(shapes, cx - cw * 0.86f, cy - chh * 0.88f,
                    cw * 1.72f, chh * 1.76f, r * 0.14f, Color(0.16f, 0.22f, 0.3f, 1f))
                shapes.setColor(0.85f, 0.65f, 0.48f, 1f)
                shapes.circle(cx, cy + chh * 0.2f, r * 0.34f, 16)
                shapes.setColor(0.85f, 0.65f, 0.48f, 1f)
                roundedRect(shapes, cx - r * 0.5f, cy - chh * 0.72f, r * 1.0f, r * 0.6f, r * 0.2f, Color(0.85f, 0.65f, 0.48f, 1f))
            }
            Emblem.JERSEY -> {
                shapes.setColor(0.9f, 0.94f, 1f, 1f)
                shapes.rect(cx - r * 0.5f, cy - r * 0.85f, r * 1.0f, r * 1.35f)
                shapes.triangle(cx - r * 0.5f, cy + r * 0.5f, cx - r * 1.0f, cy + r * 0.15f, cx - r * 0.5f, cy - r * 0.1f)
                shapes.triangle(cx + r * 0.5f, cy + r * 0.5f, cx + r * 1.0f, cy + r * 0.15f, cx + r * 0.5f, cy - r * 0.1f)
                shapes.setColor(0.2f, 0.3f, 0.45f, 1f)
                shapes.circle(cx, cy + r * 0.42f, r * 0.16f, 10)
                shapes.rect(cx - r * 0.18f, cy - r * 0.3f, r * 0.36f, r * 0.4f)
            }
            Emblem.CROWN -> {
                shapes.setColor(0.98f, 0.82f, 0.25f, 1f)
                shapes.rect(cx - r * 0.8f, cy - r * 0.6f, r * 1.6f, r * 0.4f)
                shapes.triangle(cx - r * 0.8f, cy - r * 0.2f, cx - r * 0.55f, cy + r * 0.6f, cx - r * 0.2f, cy - r * 0.2f)
                shapes.triangle(cx - r * 0.3f, cy - r * 0.2f, cx, cy + r * 0.85f, cx + r * 0.3f, cy - r * 0.2f)
                shapes.triangle(cx + r * 0.2f, cy - r * 0.2f, cx + r * 0.55f, cy + r * 0.6f, cx + r * 0.8f, cy - r * 0.2f)
                shapes.setColor(0.9f, 0.25f, 0.25f, 1f)
                shapes.circle(cx, cy - r * 0.4f, r * 0.1f, 8)
                shapes.circle(cx - r * 0.5f, cy - r * 0.4f, r * 0.08f, 8)
                shapes.circle(cx + r * 0.5f, cy - r * 0.4f, r * 0.08f, 8)
            }
            Emblem.NEWS -> {
                val nw = r * 0.95f
                val nh = r * 0.80f
                roundedRect(shapes, cx - nw, cy - nh, nw * 2f, nh * 2f, r * 0.15f, Color(0.95f, 0.95f, 1f, 1f))
                shapes.setColor(0.15f, 0.15f, 0.25f, 1f)
                roundedRect(shapes, cx - nw * 0.7f, cy + nh * 0.35f, nw * 1.4f, nh * 0.22f, r * 0.05f, Color(0.15f, 0.15f, 0.25f, 1f))
                shapes.rect(cx - nw * 0.7f, cy + nh * 0.05f, nw * 1.4f, nh * 0.07f)
                shapes.rect(cx - nw * 0.7f, cy - nh * 0.12f, nw * 1.2f, nh * 0.07f)
                shapes.rect(cx - nw * 0.7f, cy - nh * 0.29f, nw * 1.0f, nh * 0.07f)
                roundedRect(shapes, cx - nw * 0.7f, cy - nh * 0.65f, nw * 0.5f, nh * 0.28f, r * 0.04f, Color(0.3f, 0.6f, 0.9f, 1f))
            }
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

    private fun drawTextCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawTextRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    private fun drawFitted(str: String, x: Float, centerY: Float, scale: Float, color: Color, maxW: Float) {
        val fitted = fitText(str, maxW, scale)
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, fitted)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
        game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
