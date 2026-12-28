package com.joselegend.udl

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.glutils.ShapeRenderer

object Ui {
    fun card(
        g: UdlGame,
        x: Float, y: Float, w: Float, h: Float,
        bg: Color, border: Color,
        title: String, subtitle: String,
        accent: Color = Color.WHITE
    ) {
        g.shapes.projectionMatrix = g.hudCamera.combined
        g.shapes.begin(ShapeRenderer.ShapeType.Filled)
        g.shapes.setColor(0f, 0f, 0f, 0.45f)
        g.shapes.rect(x + 4f, y - 4f, w, h)
        g.shapes.setColor(bg)
        g.shapes.rect(x, y, w, h)
        g.shapes.setColor(accent)
        g.shapes.rect(x, y + h - 46f, w, 46f)
        g.shapes.end()

        g.shapes.begin(ShapeRenderer.ShapeType.Line)
        g.shapes.setColor(border)
        g.shapes.rect(x, y, w, h)
        g.shapes.end()

        g.batch.projectionMatrix = g.hudCamera.combined
        g.batch.begin()
        g.font.color = Color.WHITE
        g.font.data.setScale(1.55f)
        g.layout.setText(g.font, title)
        g.font.draw(g.batch, g.layout, x + 16f, y + h - 14f)

        g.font.color = Color(0.92f, 0.95f, 1f, 1f)
        g.font.data.setScale(1.1f)
        g.layout.setText(g.font, subtitle)
        g.font.draw(g.batch, g.layout, x + 16f, y + h - 70f)
        g.batch.end()
    }

    fun button(
        g: UdlGame,
        x: Float, y: Float, w: Float, h: Float,
        label: String,
        bg: Color = Color(0.15f, 0.45f, 0.85f, 1f),
        textColor: Color = Color.WHITE,
        scale: Float = 1.35f
    ) {
        g.shapes.projectionMatrix = g.hudCamera.combined
        g.shapes.begin(ShapeRenderer.ShapeType.Filled)
        g.shapes.setColor(0f, 0f, 0f, 0.4f)
        g.shapes.rect(x + 3f, y - 3f, w, h)
        g.shapes.setColor(bg)
        g.shapes.rect(x, y, w, h)
        g.shapes.end()

        g.batch.projectionMatrix = g.hudCamera.combined
        g.batch.begin()
        g.font.color = textColor
        g.font.data.setScale(scale)
        g.layout.setText(g.font, label)
        g.font.draw(g.batch, g.layout, x + w / 2f - g.layout.width / 2f, y + h / 2f + g.layout.height / 2f)
        g.batch.end()
    }

    fun crest(g: UdlGame, cx: Float, cy: Float, r: Float, team: TeamInfo) {
        g.shapes.projectionMatrix = g.hudCamera.combined
        g.shapes.begin(ShapeRenderer.ShapeType.Filled)
        g.shapes.setColor(team.primary)
        g.shapes.circle(cx, cy, r, 20)
        g.shapes.setColor(team.secondary)
        g.shapes.circle(cx, cy, r * 0.62f, 16)
        g.shapes.setColor(Color.WHITE)
        g.shapes.rectLine(cx - r, cy, cx + r, cy, 3f)
        g.shapes.end()

        g.batch.projectionMatrix = g.hudCamera.combined
        g.batch.begin()
        g.font.color = if (team.primary.r + team.primary.g + team.primary.b > 1.8f) Color.BLACK else Color.WHITE
        g.font.data.setScale(0.85f)
        g.layout.setText(g.font, team.shortName.take(3))
        g.font.draw(g.batch, g.layout, cx - g.layout.width / 2f, cy + g.layout.height / 2f)
        g.batch.end()
    }

    fun stars(g: UdlGame, x: Float, y: Float, count: Int) {
        g.batch.projectionMatrix = g.hudCamera.combined
        g.batch.begin()
        g.font.color = Color(1f, 0.85f, 0.1f, 1f)
        g.font.data.setScale(1.0f)
        g.font.draw(g.batch, "*".repeat(count.coerceIn(1, 5)), x, y)
        g.batch.end()
    }

    fun label(
        g: UdlGame,
        text: String,
        x: Float, y: Float,
        scale: Float = 1.0f,
        color: Color = Color.WHITE,
        centerX: Boolean = false
    ) {
        g.batch.projectionMatrix = g.hudCamera.combined
        g.batch.begin()
        g.font.color = color
        g.font.data.setScale(scale)
        g.layout.setText(g.font, text)
        val dx = if (centerX) x - g.layout.width / 2f else x
        g.font.draw(g.batch, g.layout, dx, y)
        g.batch.end()
    }
}
