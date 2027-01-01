package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4

object ScreenArt {
    private val cache = HashMap<String, Texture>()
    private val missing = HashSet<String>()

    fun get(fileName: String): Texture? {
        cache[fileName]?.let { return it }
        if (missing.contains(fileName)) return null

        val handle = Gdx.files.internal(fileName)
        if (!handle.exists()) {
            missing.add(fileName)
            return null
        }

        return try {
            Texture(handle).apply {
                setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
                cache[fileName] = this
            }
        } catch (_: Throwable) {
            missing.add(fileName)
            null
        }
    }

    /**
     * Draws a full-bleed background image for a screen if the asset exists in assets/,
     * otherwise clears with fallbackColor.
     */
    fun drawScreenBackground(
        batch: SpriteBatch,
        shapes: ShapeRenderer,
        proj: Matrix4,
        w: Float,
        h: Float,
        fileName: String,
        fallbackColor: Color,
        scrimAlpha: Float = 0.25f
    ) {
        val tex = get(fileName)

        Gdx.gl.glClearColor(fallbackColor.r, fallbackColor.g, fallbackColor.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        if (tex != null) {
            batch.projectionMatrix = proj
            batch.begin()
            batch.draw(tex, 0f, 0f, w, h)
            batch.end()

            if (scrimAlpha > 0f) {
                Gdx.gl.glEnable(GL20.GL_BLEND)
                Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
                shapes.projectionMatrix = proj
                shapes.begin(ShapeRenderer.ShapeType.Filled)
                shapes.color = Color(0f, 0f, 0f, scrimAlpha)
                shapes.rect(0f, 0f, w, h)
                shapes.end()
                Gdx.gl.glDisable(GL20.GL_BLEND)
            }
        }
    }

    /**
     * Draws a card's custom art inside (x, y, w, h) if present; returns true if drawn.
     */
    fun drawCardArt(
        batch: SpriteBatch,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        fileName: String?,
        scrimAlpha: Float = 0.18f
    ): Boolean {
        val name = fileName ?: return false
        val tex = get(name) ?: return false

        batch.draw(tex, x, y, w, h)
        if (scrimAlpha > 0f) {
            val prev = batch.color.cpy()
            batch.setColor(0f, 0f, 0f, scrimAlpha)
            batch.draw(tex, x, y, w, h)
            batch.color.set(prev)
        }
        return true
    }

    fun disposeAll() {
        cache.values.forEach { it.dispose() }
        cache.clear()
        missing.clear()
    }
}
