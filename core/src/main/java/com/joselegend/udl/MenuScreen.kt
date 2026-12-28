package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.math.abs

data class MenuTile(val title: String, val subtitle: String, val color: Color, val action: (UdlGame) -> Unit)

class MenuScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val scroll = ScrollState()
    private val tileRects = mutableListOf<Rectangle>()
    private var downX = 0f
    private var downY = 0f
    private var downTile: MenuTile? = null
    private val touchSlop = 12f

    private val tiles: List<MenuTile> = listOf(
        MenuTile("QUICK MATCH", "Pick teams and play 11v11", Color(0.15f, 0.45f, 0.75f, 1f)) { it.setScreen(MatchSetupScreen(it)) },
        MenuTile("TOURNAMENTS", "Champions League, World Cup, AFCON", Color(0.15f, 0.6f, 0.3f, 1f)) { it.setScreen(TournamentsScreen(it)) },
        MenuTile("MY TEAM", "Formation and squad", Color(0.55f, 0.25f, 0.75f, 1f)) { it.setScreen(MatchSetupScreen(it)) },
        MenuTile("TRANSFER MARKET", "Buy and sell players", Color(0.85f, 0.65f, 0.1f, 1f)) { it.setScreen(TransferScreen(it)) },
        MenuTile("SETTINGS", "Difficulty, duration, camera", Color(0.35f, 0.35f, 0.4f, 1f)) { it.setScreen(SettingsScreen(it)) },
        MenuTile("CAREER", "Build your legacy", Color(0.86f, 0.22f, 0.22f, 1f)) { it.setScreen(TournamentsScreen(it)) }
    )

    override fun show() {
        scroll.reset()
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                downX = tmp.x; downY = tmp.y
                scroll.touchDown(tmp.y)
                downTile = tiles.getOrNull(tileRects.indexOfFirst { it.contains(tmp.x, tmp.y) })
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                scroll.touchDragged(tmp.y)
                if (abs(tmp.y - downY) > touchSlop || abs(tmp.x - downX) > touchSlop) downTile = null
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                scroll.touchUp()
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (downTile != null && abs(tmp.x - downX) <= touchSlop && abs(tmp.y - downY) <= touchSlop) {
                    downTile!!.action(game)
                }
                downTile = null
                return true
            }
        }
    }

    override fun render(delta: Float) {
        scroll.update(delta)
        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight

        game.shapes.projectionMatrix = proj
        game.shapes.begin(com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.05f, 0.10f, 0.15f, 1f)
        game.shapes.rect(0f, 0f, w, h)
        game.shapes.setColor(0.08f, 0.15f, 0.22f, 1f)
        game.shapes.rect(0f, h * 0.55f, w, h * 0.45f)
        game.shapes.end()

        val barH = 70f
        game.shapes.begin(com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType.Filled)
        game.shapes.setColor(0.02f, 0.05f, 0.08f, 0.9f)
        game.shapes.rect(0f, h - barH, w, barH)
        game.shapes.end()

        val cols = 3
        val margin = 24f
        val gap = 18f
        val tileW = (w - margin * 2 - gap * (cols - 1)) / cols
        val tileH = 160f
        val rows = (tiles.size + cols - 1) / cols
        val contentH = rows * tileH + (rows - 1) * gap + margin * 2 + 40f
        val viewH = h - barH - 20f
        scroll.maxOffset = maxOf(0f, contentH - viewH)

        tileRects.clear()
        val scrollOffset = scroll.offset

        tiles.forEachIndexed { i, tile ->
            val row = i / cols
            val col = i % cols
            val x = margin + col * (tileW + gap)
            val y = h - barH - 20f - tileH - row * (tileH + gap) + scrollOffset
            tileRects.add(Rectangle(x, y, tileW, tileH))
            if (y + tileH < 0f || y > h - barH) return@forEachIndexed

            game.shapes.begin(com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(tile.color)
            game.shapes.rect(x, y, tileW, tileH)
            game.shapes.setColor(tile.color.r * 0.7f, tile.color.g * 0.7f, tile.color.b * 0.7f, 1f)
            game.shapes.rect(x, y, tileW, tileH * 0.5f)
            game.shapes.end()

            game.shapes.begin(com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType.Line)
            game.shapes.setColor(1f, 1f, 1f, 0.25f)
            game.shapes.rect(x, y, tileW, tileH)
            game.shapes.end()
        }

        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(2.2f)
        layout.setText(game.font, "UDL")
        game.font.draw(game.batch, layout, margin, h - barH / 2f + layout.height / 2f)
        game.font.data.setScale(1f)
        game.font.color = Color(0.8f, 0.8f, 0.8f, 1f)
        layout.setText(game.font, "Uganda Dream League")
        game.font.draw(game.batch, layout, margin + 130f, h - barH / 2f + layout.height / 2f - 12f)

        tiles.forEachIndexed { i, tile ->
            val rect = tileRects[i]
            if (rect.y + rect.height < 0f || rect.y > h - barH) return@forEachIndexed
            game.font.color = Color.WHITE
            game.font.data.setScale(1.6f)
            layout.setText(game.font, tile.title)
            game.font.draw(game.batch, layout, rect.x + 16f, rect.y + rect.height - 32f)
            game.font.color = Color(1f, 1f, 1f, 0.85f)
            game.font.data.setScale(1f)
            layout.setText(game.font, Ui.fit(game.font, tile.subtitle, rect.width - 32f))
            game.font.draw(game.batch, layout, rect.x + 16f, rect.y + 42f)
            game.font.color = Color(1f, 1f, 1f, 0.6f)
            game.font.data.setScale(1.4f)
            layout.setText(game.font, ">>")
            game.font.draw(game.batch, layout, rect.x + rect.width - layout.width - 16f, rect.y + rect.height - 32f)
        }
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}

class TransferScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val backRect = Rectangle(60f, 40f, 180f, 60f)

    override fun show() {
        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                Ui.toWorld(viewport, screenX, screenY, tmp)
                if (backRect.contains(tmp.x, tmp.y)) game.setScreen(MenuScreen(game))
                return true
            }
        }
    }

    override fun render(delta: Float) {
        Gdx.gl.glClearColor(0.05f, 0.08f, 0.12f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        game.camera.update()
        val proj = game.camera.combined
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        game.batch.projectionMatrix = proj
        game.batch.begin()
        game.font.color = Color.WHITE
        game.font.data.setScale(2f)
        layout.setText(game.font, "TRANSFER MARKET")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 60f)
        game.font.data.setScale(1.2f)
        game.font.color = Color(0.7f, 0.7f, 0.7f, 1f)
        layout.setText(game.font, "Coming soon")
        game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f)
        Ui.button(game.batch, game.shapes, game.font, layout, "BACK",
            backRect.x, backRect.y, backRect.width, backRect.height,
            Color(0.3f, 0.3f, 0.4f, 1f))
        game.batch.end()
    }

    override fun resize(width: Int, height: Int) { viewport.update(width, height, true) }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
