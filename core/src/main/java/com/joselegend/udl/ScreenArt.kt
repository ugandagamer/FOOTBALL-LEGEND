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

    fun slugify(name: String): String =
        name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')

    /**
     * Checks badges/<slug>.png first (e.g. badges/chelsea.png), then badges/<short>.png
     * if provided. Returns null when not uploaded yet so callers can draw the shield fallback.
     */
    fun getTeamBadge(teamName: String, shortCode: String? = null): Texture? {
        val slug = slugify(teamName)
        if (slug.isNotEmpty()) {
            get("badges/$slug.png")?.let { return it }
        }
        val shortSlug = shortCode?.let(::slugify).orEmpty()
        if (shortSlug.isNotEmpty()) {
            get("badges/$shortSlug.png")?.let { return it }
        }
        return null
    }

    /**
     * Draws a team badge PNG centered at (cx, cy) with radius r.
     * Returns true if drawn; false if missing so your ShapeRenderer shield fallback can run.
     */
    fun drawTeamBadge(
        batch: SpriteBatch,
        teamName: String,
        cx: Float,
        cy: Float,
        r: Float,
        shortCode: String? = null
    ): Boolean {
        val tex = getTeamBadge(teamName, shortCode) ?: return false
        val size = r * 2f
        batch.draw(tex, cx - r, cy - r, size, size)
        return true
    }

    /**
     * Checks team-scoped portrait paths first (when teamName is supplied), then
     * shared portrait/face/player asset folders.
     */
    fun getPlayerPortrait(playerName: String, teamName: String? = null): Texture? {
        val playerSlug = slugify(playerName)
        if (playerSlug.isEmpty()) return null

        val teamSlug = teamName?.let(::slugify).orEmpty()
        if (teamSlug.isNotEmpty()) {
            get("portraits/${teamSlug}_$playerSlug.png")?.let { return it }
            get("portraits/$teamSlug/$playerSlug.png")?.let { return it }
        }

        val candidates = listOf(
            "portraits/$playerSlug.png",
            "faces/$playerSlug.png",
            "players/$playerSlug.png"
        )
        for (path in candidates) {
            get(path)?.let { return it }
        }
        return null
    }

    fun drawPlayerPortrait(
        batch: SpriteBatch,
        playerName: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        teamName: String? = null
    ): Boolean {
        val tex = getPlayerPortrait(playerName, teamName) ?: return false
        batch.draw(tex, x, y, w, h)
        return true
    }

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
