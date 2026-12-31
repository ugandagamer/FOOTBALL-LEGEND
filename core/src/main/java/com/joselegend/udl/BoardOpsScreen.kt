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

class BoardOpsScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()

    private val backRect = Rectangle()
    private val tabRects = mutableListOf<Pair<Rectangle, Int>>()

    // Betting controls
    private val poolToggleRect = Rectangle()
    private val stakeMinusRect = Rectangle()
    private val stakePlusRect = Rectangle()
    private val pickRects = mutableListOf<Pair<Rectangle, BetOutcome>>()
    private val placeBetRect = Rectangle()

    // Club stakes rows
    private val stakeBuyRects = mutableListOf<Pair<Rectangle, Team>>()

    // Match-fix rows
    private val fixCycleRects = mutableListOf<Pair<Rectangle, String>>()

    // Best 11 controls
    private val formationCycleRect = Rectangle()
    private val applyBest11Rect = Rectangle()

    private var tab = 0 // 0: BETTING, 1: STAKES, 2: MATCH FIX, 3: BEST 11
    private var selectedPool = BetPool.MANAGER_WALLET
    private var selectedPick = BetOutcome.HOME_WIN
    private var stakeAmount = 250_000L
    private var formationIdx = 0
    private val formations = listOf("4-3-3", "4-4-2", "4-2-3-1", "3-5-2")
    private var best11Preview: List<Player> = emptyList()

    private var banner = ""
    private var bannerTimer = 0f
    private var downX = 0f
    private var downY = 0f
    private var touchMoved = false
    private var downAction: (() -> Unit)? = null

    private val margin = 20f
    private val headerH = 70f
    private val tabNames = listOf("BETTING", "STAKES", "MATCH FIX", "BEST 11")

    private fun setBanner(msg: String) {
        banner = msg
        bannerTimer = 3.2f
    }

    private fun rivalTeams(ml: MasterLeagueState): List<Team> {
        val out = mutableListOf<Team>()
        for ((_, ls) in ml.allLeagues) {
            for (t in ls.teams) {
                if (t.name != ml.playerTeam.name) out.add(t)
            }
        }
        return out.sortedByDescending { it.overall }.take(24)
    }

    private fun upcomingMatchKeys(ml: MasterLeagueState): List<Triple<String, Team, Team>> {
        val rivals = rivalTeams(ml)
        if (rivals.size < 2) return emptyList()
        val week = ml.currentWeek
        return listOf(
            Triple("W${week}_MY", ml.playerTeam, rivals[0]),
            Triple("W${week}_M2", rivals[1], rivals.getOrElse(2) { rivals[0] }),
            Triple("W${week}_M3", rivals.getOrElse(3) { rivals[0] }, rivals.getOrElse(4) { rivals[1] })
        )
    }

    override fun show() {
        val ml = game.masterLeague ?: run {
            game.setScreen(MasterLeagueScreen(game))
            return
        }
        MasterLeagueLoopHooks.onSessionLoaded(ml)
        val restoredFormation = BestElevenCommitter.restoreOrder(game, ml)
        if (restoredFormation != null) {
            val idx = formations.indexOf(restoredFormation)
            if (idx >= 0) formationIdx = idx
            best11Preview = ml.playerTeam.players.take(11)
        } else {
            best11Preview = ManagerBoardOps.autoPickBestEleven(ml.playerTeam.players, formations[formationIdx])
        }
        scroll.reset()

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                downX = tmp.x; downY = tmp.y; touchMoved = false; downAction = null
                scroll.touchDown(tmp.y)

                if (backRect.contains(tmp.x, tmp.y)) {
                    downAction = {
                        MasterLeagueLoopHooks.onSaveAll(ml)
                        game.setScreen(MasterLeagueScreen(game))
                    }
                    return true
                }

                tabRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { (_, idx) ->
                    downAction = { tab = idx; scroll.reset() }
                    return true
                }

                when (tab) {
                    0 -> {
                        if (poolToggleRect.contains(tmp.x, tmp.y)) {
                            downAction = {
                                selectedPool = if (selectedPool == BetPool.MANAGER_WALLET) BetPool.CLUB_BALANCE else BetPool.MANAGER_WALLET
                            }
                            return true
                        }
                        if (stakeMinusRect.contains(tmp.x, tmp.y)) {
                            downAction = { stakeAmount = (stakeAmount - 100_000L).coerceAtLeast(50_000L) }
                            return true
                        }
                        if (stakePlusRect.contains(tmp.x, tmp.y)) {
                            downAction = { stakeAmount = (stakeAmount + 250_000L).coerceAtMost(50_000_000L) }
                            return true
                        }
                        pickRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { (_, p) ->
                            downAction = { selectedPick = p }
                            return true
                        }
                        if (placeBetRect.contains(tmp.x, tmp.y)) {
                            downAction = {
                                val first = upcomingMatchKeys(ml).firstOrNull()
                                if (first == null) {
                                    setBanner("No fixture available")
                                } else {
                                    val (key, home, away) = first
                                    val res = ManagerBoardOps.placeBet(ml, key, selectedPool, selectedPick, stakeAmount, home.overall, away.overall)
                                    res.onSuccess {
                                        BoardOpsPersistence.save(ml)
                                        setBanner("Placed ${it.id} (${it.odds}x) on ${selectedPick.name}")
                                    }.onFailure {
                                        setBanner(it.message ?: "Bet failed")
                                    }
                                }
                            }
                            return true
                        }
                    }
                    1 -> {
                        stakeBuyRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { (_, team) ->
                            downAction = {
                                val useClub = selectedPool == BetPool.CLUB_BALANCE
                                val res = ManagerBoardOps.buyClubStake(ml, team, 10, useClubBudget = useClub)
                                res.onSuccess {
                                    BoardOpsPersistence.save(ml)
                                    setBanner("Bought +10% in ${team.name} (${it.ownershipPct}% total)")
                                }.onFailure {
                                    setBanner(it.message ?: "Stake purchase failed")
                                }
                            }
                            return true
                        }
                    }
                    2 -> {
                        fixCycleRects.firstOrNull { it.first.contains(tmp.x, tmp.y) }?.let { (_, key) ->
                            downAction = {
                                val st = ManagerBoardOps.stateFor(ml)
                                val cur = st.matchFixes[key] ?: FixDirective.NONE
                                val dirs = FixDirective.entries
                                val next = dirs[(dirs.indexOf(cur) + 1) % dirs.size]
                                ManagerBoardOps.setMatchFix(ml, key, next)
                                BoardOpsPersistence.save(ml)
                                setBanner("$key -> ${next.label} (Heat ${st.heatLevel}%)")
                            }
                            return true
                        }
                    }
                    3 -> {
                        if (formationCycleRect.contains(tmp.x, tmp.y)) {
                            downAction = {
                                formationIdx = (formationIdx + 1) % formations.size
                                best11Preview = ManagerBoardOps.autoPickBestEleven(ml.playerTeam.players, formations[formationIdx])
                            }
                            return true
                        }
                        if (applyBest11Rect.contains(tmp.x, tmp.y)) {
                            downAction = {
                                val chosenFormation = formations[formationIdx]
                                val committed = BestElevenCommitter.commit(game, ml, chosenFormation, saveToDisk = true)
                                best11Preview = committed.startingEleven
                                setBanner("Committed Best 11 ($chosenFormation) & saved")
                            }
                            return true
                        }
                    }
                }
                return true
            }

            override fun touchDragged(sx: Int, sy: Int, ptr: Int): Boolean {
                Ui.toWorld(viewport, sx, sy, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.x - downX) > 10f || abs(tmp.y - downY) > 10f) touchMoved = true
                return true
            }

            override fun touchUp(sx: Int, sy: Int, ptr: Int, btn: Int): Boolean {
                scroll.touchUp()
                if (!touchMoved) downAction?.invoke()
                downAction = null
                return true
            }
        }
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        if (bannerTimer > 0f) {
            bannerTimer = max(0f, bannerTimer - delta)
            if (bannerTimer == 0f) banner = ""
        }

        val ml = game.masterLeague ?: return
        val st = ManagerBoardOps.stateFor(ml)
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        tabRects.clear(); pickRects.clear(); stakeBuyRects.clear(); fixCycleRects.clear()
        backRect.set(16f, h - headerH + 8f, 56f, 54f)

        val tabsY = h - headerH - 54f
        val tabGap = 8f
        val tabW = (w - margin * 2f - tabGap * (tabNames.size - 1)) / tabNames.size
        tabNames.forEachIndexed { i, _ ->
            tabRects.add(Rectangle(margin + i * (tabW + tabGap), tabsY, tabW, 42f) to i)
        }

        val contentTop = tabsY - 16f
        val contentBottom = 24f

        Gdx.gl.glClearColor(Palette.BG_DARK.r, Palette.BG_DARK.g, Palette.BG_DARK.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        game.shapes.projectionMatrix = game.camera.combined
        game.shapes.begin(ShapeRenderer.ShapeType.Filled)

        game.shapes.color = Color(0.03f, 0.05f, 0.09f, 0.96f)
        game.shapes.rect(0f, h - headerH, w, headerH)
        Ui.roundedRectBordered(game.shapes, backRect.x, backRect.y, backRect.width, backRect.height, 10f, Palette.SURFACE, Palette.BORDER, 2f)

        tabRects.forEach { (r, idx) ->
            Ui.roundedRectBordered(game.shapes, r.x, r.y, r.width, r.height, 10f,
                if (idx == tab) Color(0.24f, 0.60f, 0.98f, 1f) else Palette.SURFACE, Palette.BORDER, 1.5f)
        }

        when (tab) {
            0 -> {
                poolToggleRect.set(margin, contentTop - 52f, 320f, 46f)
                stakeMinusRect.set(margin + 340f, contentTop - 52f, 76f, 46f)
                stakePlusRect.set(margin + 640f, contentTop - 52f, 76f, 46f)
                Ui.roundedRectBordered(game.shapes, poolToggleRect.x, poolToggleRect.y, 320f, 46f, 8f, Color(0.18f, 0.28f, 0.44f, 1f), Palette.ACCENT_GOLD, 1.5f)
                Ui.roundedRectBordered(game.shapes, stakeMinusRect.x, stakeMinusRect.y, 76f, 46f, 8f, Palette.SURFACE, Palette.BORDER, 1.5f)
                Ui.roundedRectBordered(game.shapes, stakePlusRect.x, stakePlusRect.y, 76f, 46f, 8f, Palette.SURFACE, Palette.BORDER, 1.5f)

                val picks = listOf(BetOutcome.HOME_WIN, BetOutcome.DRAW, BetOutcome.AWAY_WIN)
                val pw = (w - margin * 2f - 24f) / 3f
                picks.forEachIndexed { i, p ->
                    val r = Rectangle(margin + i * (pw + 12f), contentTop - 118f, pw, 48f)
                    pickRects.add(r to p)
                    Ui.roundedRectBordered(game.shapes, r.x, r.y, r.width, r.height, 8f,
                        if (selectedPick == p) Color(0.24f, 0.76f, 0.34f, 1f) else Palette.SURFACE, Palette.BORDER, 1.5f)
                }
                placeBetRect.set(margin, contentTop - 186f, w - margin * 2f, 54f)
                Ui.roundedRectBordered(game.shapes, placeBetRect.x, placeBetRect.y, placeBetRect.width, 54f, 10f, Palette.ACCENT_GOLD, Palette.BORDER, 1.5f)
            }
            1 -> {
                rivalTeams(ml).forEachIndexed { i, team ->
                    val y = contentTop - 62f - i * 62f + scroll.offset
                    if (y + 56f < contentBottom || y > contentTop) return@forEachIndexed
                    Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 56f, 10f, Palette.SURFACE, Palette.BORDER, 1.2f)
                    val btn = Rectangle(w - margin - 170f, y + 8f, 156f, 40f)
                    stakeBuyRects.add(btn to team)
                    Ui.roundedRectBordered(game.shapes, btn.x, btn.y, btn.width, btn.height, 8f, Color(0.24f, 0.60f, 0.98f, 1f), Palette.BORDER, 1.2f)
                }
            }
            2 -> {
                upcomingMatchKeys(ml).forEachIndexed { i, (key, _, _) ->
                    val y = contentTop - 74f - i * 74f + scroll.offset
                    Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 64f, 10f, Palette.SURFACE, Palette.BORDER, 1.2f)
                    val btn = Rectangle(w - margin - 210f, y + 12f, 196f, 40f)
                    fixCycleRects.add(btn to key)
                    Ui.roundedRectBordered(game.shapes, btn.x, btn.y, btn.width, btn.height, 8f, Color(0.55f, 0.20f, 0.20f, 1f), Palette.ACCENT_GOLD, 1.2f)
                }
            }
            3 -> {
                formationCycleRect.set(margin, contentTop - 52f, 240f, 46f)
                applyBest11Rect.set(margin + 256f, contentTop - 52f, 260f, 46f)
                Ui.roundedRectBordered(game.shapes, formationCycleRect.x, formationCycleRect.y, 240f, 46f, 8f, Color(0.18f, 0.28f, 0.44f, 1f), Palette.ACCENT_GOLD, 1.5f)
                Ui.roundedRectBordered(game.shapes, applyBest11Rect.x, applyBest11Rect.y, 260f, 46f, 8f, Color(0.24f, 0.76f, 0.34f, 1f), Palette.BORDER, 1.5f)
                best11Preview.forEachIndexed { i, _ ->
                    val y = contentTop - 114f - i * 44f
                    Ui.roundedRectBordered(game.shapes, margin, y, w - margin * 2f, 38f, 8f, Palette.SURFACE, Palette.BORDER, 1f)
                }
            }
        }
        game.shapes.end()

        game.batch.projectionMatrix = game.camera.combined
        game.batch.begin()

        drawCentered("<", backRect.x + 28f, backRect.y + 27f, 1.3f, Palette.TEXT_PRIMARY)
        drawLeft("BOARD OPS · WALLET $${"%,d".format(st.managerWallet)} · CLUB $${"%,d".format(ml.budget)} · HEAT ${st.heatLevel}%",
            90f, h - headerH / 2f, 0.92f, Palette.ACCENT_GOLD)
        tabRects.forEachIndexed { i, (r, _) ->
            drawCentered(tabNames[i], r.x + r.width / 2f, r.y + r.height / 2f, 0.85f, Palette.TEXT_PRIMARY)
        }

        when (tab) {
            0 -> {
                drawCentered(if (selectedPool == BetPool.MANAGER_WALLET) "POOL: MANAGER WALLET" else "POOL: CLUB BALANCE",
                    poolToggleRect.x + 160f, poolToggleRect.y + 23f, 0.85f, Palette.ACCENT_GOLD)
                drawCentered("-", stakeMinusRect.x + 38f, stakeMinusRect.y + 23f, 1.2f, Palette.TEXT_PRIMARY)
                drawCentered("$${"%,d".format(stakeAmount)}", margin + 528f, stakeMinusRect.y + 23f, 0.95f, Palette.TEXT_PRIMARY)
                drawCentered("+", stakePlusRect.x + 38f, stakePlusRect.y + 23f, 1.2f, Palette.TEXT_PRIMARY)
                pickRects.forEach { (r, p) -> drawCentered(p.name, r.x + r.width / 2f, r.y + r.height / 2f, 0.9f, Palette.TEXT_PRIMARY) }
                drawCentered("PLACE BET ON NEXT FIXTURE", placeBetRect.x + placeBetRect.width / 2f, placeBetRect.y + 27f, 1.0f, Color.BLACK)
                st.slips.takeLast(5).reversed().forEachIndexed { i, s ->
                    drawLeft("${s.id} · ${s.pool.name} · ${s.pick.name} · $${"%,d".format(s.stake)} @ ${s.odds}x · ${if (s.settled) (if (s.won) "WON" else "LOST") else "OPEN"}",
                        margin, contentTop - 230f - i * 32f, 0.82f, Palette.TEXT_MUTED)
                }
            }
            1 -> {
                rivalTeams(ml).forEachIndexed { i, team ->
                    val y = contentTop - 62f - i * 62f + scroll.offset
                    if (y + 56f < contentBottom || y > contentTop) return@forEachIndexed
                    val pct = st.stakes[team.name]?.ownershipPct ?: 0
                    val valEst = ManagerBoardOps.clubValuation(team)
                    drawLeft("${team.name} (${team.overall} OVR) · Val $${"%,d".format(valEst)} · Stake $pct%",
                        margin + 16f, y + 28f, 0.88f, Palette.TEXT_PRIMARY)
                    drawCentered("BUY +10%", w - margin - 92f, y + 28f, 0.85f, Palette.TEXT_PRIMARY)
                }
            }
            2 -> {
                upcomingMatchKeys(ml).forEachIndexed { i, (key, home, away) ->
                    val y = contentTop - 74f - i * 74f + scroll.offset
                    val dir = st.matchFixes[key] ?: FixDirective.NONE
                    drawLeft("$key: ${home.name} vs ${away.name}", margin + 16f, y + 32f, 0.95f, Palette.TEXT_PRIMARY)
                    drawCentered(dir.label.uppercase(), w - margin - 112f, y + 32f, 0.85f, Palette.ACCENT_GOLD)
                }
            }
            3 -> {
                drawCentered("FORMATION: ${formations[formationIdx]}", formationCycleRect.x + 120f, formationCycleRect.y + 23f, 0.9f, Palette.ACCENT_GOLD)
                drawCentered("COMMIT BEST 11", applyBest11Rect.x + 130f, applyBest11Rect.y + 23f, 0.9f, Palette.TEXT_PRIMARY)
                best11Preview.forEachIndexed { i, p ->
                    val y = contentTop - 114f - i * 44f
                    drawLeft("${i + 1}. ${p.name} (${p.position}) · ${p.effectiveRating} OVR", margin + 14f, y + 19f, 0.86f, Palette.TEXT_PRIMARY)
                }
            }
        }

        if (banner.isNotBlank()) {
            drawCentered(banner, w / 2f, contentBottom + 10f, 0.9f, Palette.ACCENT_GOLD)
        }
        game.batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun drawCentered(s: String, cx: Float, cy: Float, scale: Float, c: Color) {
        game.font.data.setScale(scale); game.font.color.set(c); layout.setText(game.font, s)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, cy + layout.height / 2f); game.font.data.setScale(1f)
    }

    private fun drawLeft(s: String, x: Float, cy: Float, scale: Float, c: Color) {
        game.font.data.setScale(scale); game.font.color.set(c); layout.setText(game.font, s)
        game.font.draw(game.batch, layout, x, cy + layout.height / 2f); game.font.data.setScale(1f)
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
