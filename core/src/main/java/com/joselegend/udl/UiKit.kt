package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport

class ScrollState {
    var offset = 0f
    var maxOffset = 0f
    private var dragging = false
    private var lastY = 0f
    private var velocity = 0f

    fun touchDown(worldY: Float) {
        dragging = true
        lastY = worldY
        velocity = 0f
    }
    fun touchDragged(worldY: Float) {
        if (!dragging) return
        val dy = worldY - lastY
        offset = (offset + dy).coerceIn(0f, maxOffset)
        velocity = dy * 8f
        lastY = worldY
    }
    fun touchUp() { dragging = false }
    fun update(delta: Float) {
        if (!dragging) {
            offset = (offset + velocity * delta).coerceIn(0f, maxOffset)
            velocity *= 0.90f
            if (kotlin.math.abs(velocity) < 3f) velocity = 0f
        }
    }
    fun reset() { offset = 0f; velocity = 0f; dragging = false }
}

object Ui {
    fun toWorld(vp: Viewport, screenX: Int, screenY: Int, out: Vector3): Vector3 {
        out.set(screenX.toFloat(), screenY.toFloat(), 0f)
        vp.unproject(out)
        return out
    }

    fun fillRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, color: Color) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(color)
        shapes.rect(x, y, w, h)
        shapes.end()
    }

    fun strokeRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, color: Color, t: Float = 2f) {
        shapes.begin(ShapeRenderer.ShapeType.Line)
        shapes.setColor(color)
        shapes.rect(x, y, w, h)
        shapes.end()
    }

    // Draw a text button; returns whether it was tapped
    fun button(
        batch: com.badlogic.gdx.graphics.g2d.SpriteBatch,
        shapes: ShapeRenderer,
        font: com.badlogic.gdx.graphics.g2d.BitmapFont,
        layout: com.badlogic.gdx.graphics.g2d.GlyphLayout,
        label: String,
        x: Float, y: Float, w: Float, h: Float,
        bg: Color, fg: Color = Color.BLACK,
        pressed: Boolean = false
    ) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(if (pressed) Color(bg).mul(0.8f) else bg)
        shapes.rect(x, y, w, h)
        shapes.end()

        shapes.begin(ShapeRenderer.ShapeType.Line)
        shapes.setColor(Color(1f, 1f, 1f, 0.6f))
        shapes.rect(x, y, w, h)
        shapes.end()

        val oldScale = font.data.scaleX
        font.color = fg
        font.data.setScale(oldScale)
        layout.setText(font, label)
        font.draw(batch, layout, x + w / 2f - layout.width / 2f, y + h / 2f + layout.height / 2f)
    }

    fun hit(x: Float, y: Float, rect: Rectangle): Boolean = rect.contains(x, y)

    // Draw a single wrapped line of text (truncates with "..")
    fun fit(font: com.badlogic.gdx.graphics.g2d.BitmapFont, text: String, maxWidth: Float): String {
        if (font.layoutWidth(text) <= maxWidth) return text
        var s = text
        while (s.length > 3 && font.layoutWidth("$s..") > maxWidth) s = s.dropLast(1)
        return "$s.."
    }
}

// Extension so we can measure text width without allocating GlyphLayout every call
fun com.badlogic.gdx.graphics.g2d.BitmapFont.layoutWidth(text: String): Float {
    var w = 0f
    for (c in text) w += getData().getGlyph(c.code).xadvance
    return w
}
