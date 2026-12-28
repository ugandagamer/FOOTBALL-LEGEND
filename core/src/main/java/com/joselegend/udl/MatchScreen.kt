package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.Material
import com.badlogic.gdx.graphics.g3d.Model
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.g3d.ModelInstance
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class Entity(
    val team: Int,
    var x: Float, var y: Float,
    var faceX: Float, var faceY: Float,
    val role: String,
    val baseX: Float, val baseY: Float,
    val number: Int, val name: String,
    val rating: Int = 75
) {
    val isGK: Boolean = role == "GK"
    val radius: Float = if (isGK) 26f else 22f
    var animPhase: Float = (number * 1.7f)
    var moveBlend: Float = 0f
    var modelInstance: ModelInstance? = null
    var shadowInstance: ModelInstance? = null
}

/** Shared 3D resources: built once, reused across matches. */
object Match3D {
    lateinit var modelBatch: ModelBatch
    lateinit var environment: Environment
    lateinit var pitchModel: Model
    lateinit var stadiumModel: Model
    lateinit var playerModel: Model
    lateinit var ballModel: Model
    lateinit var shadowModel: Model
    lateinit var pointerModel: Model
    var initialized = false

    fun ensureInit() {
        if (initialized) return
        initialized = true

        modelBatch = ModelBatch()
        environment = Environment()
        environment.set(ColorAttribute.createAmbient(Color(0.42f, 0.42f, 0.42f, 1f)))
        val sun = DirectionalLight()
        sun.set(Color(1f, 1f, 1f, 1f))
        sun.direction.set(-0.45f, -1f, -0.55f).nor()
        environment.add(sun)

        pitchModel = buildPitchModel()
        stadiumModel = buildStadiumModel()
        playerModel = buildPlayerModel()
        ballModel = buildBallModel()
        shadowModel = buildShadowModel()
        pointerModel = buildPointerModel()
    }

    private const val ATTRS = Usage.Position or Usage.Normal

    private fun buildPitchModel(): Model {
        val matGrassDark = Material("grass_dark", ColorAttribute.createDiffuse(Color(0.07f, 0.30f, 0.09f, 1f)))
        val matGrassLight = Material("grass_light", ColorAttribute.createDiffuse(Color(0.14f, 0.46f, 0.16f, 1f)))
        val matGrassMid = Material("grass_mid", ColorAttribute.createDiffuse(Color(0.11f, 0.39f, 0.13f, 1f)))
        val matLine = Material("line", ColorAttribute.createDiffuse(Color(0.95f, 0.97f, 0.95f, 1f)))
        val matGoal = Material("goal", ColorAttribute.createDiffuse(Color.WHITE))
        val matNet = Material("net", ColorAttribute.createDiffuse(Color.WHITE), BlendingAttribute(0.35f))

        val mb = ModelBuilder()
        mb.begin()

        // Base grass
        val baseNode = mb.node("base")
        baseNode.translation.set(0f, -0.10f, 0f)
        val basePb = mb.part("base_part", GL20.GL_TRIANGLES, ATTRS, matGrassDark)
        basePb.box(105f, 0.20f, 68f)

        // Stripes
        val stripes = 14
        val sw = 105f / stripes
        for (i in 0 until stripes) {
            val cx = -52.5f + sw * i + sw / 2f
            val mat = if (i % 2 == 0) matGrassLight else matGrassMid
            val n = mb.node("stripe_$i")
            n.translation.set(cx, 0.02f, 0f)
            val pb = mb.part("stripe_part_$i", GL20.GL_TRIANGLES, ATTRS, mat)
            pb.box(sw, 0.04f, 68f)
        }

        // Lines (all white parts in one mesh part)
        val linesNode = mb.node("lines")
        linesNode.translation.set(0f, 0f, 0f)
        val lb = mb.part("lines_part", GL20.GL_TRIANGLES, ATTRS, matLine)

        fun lineBox(w: Float, h: Float, d: Float, x: Float, y: Float, z: Float) {
            lb.setVertexTransform(Matrix4().translate(x, y, z))
            lb.box(w, h, d)
        }

        // Boundary
        lineBox(105f, 0.04f, 0.18f, 0f, 0.05f, -34f)
        lineBox(105f, 0.04f, 0.18f, 0f, 0.05f, 34f)
        lineBox(0.18f, 0.04f, 68f, -52.5f, 0.05f, 0f)
        lineBox(0.18f, 0.04f, 68f, 52.5f, 0.05f, 0f)
        // Halfway
        lineBox(0.18f, 0.04f, 68f, 0f, 0.05f, 0f)
        // Center circle
        val circleR = 9.15f
        val segs = 40
        for (i in 0 until segs) {
            val a = i * (MathUtils.PI2 / segs)
            val px = cos(a) * circleR
            val pz = sin(a) * circleR
            val deg = a * MathUtils.radiansToDegrees + 90f
            lb.setVertexTransform(Matrix4().translate(px, 0.05f, pz).rotate(Vector3.Y, deg))
            lb.box(1.55f, 0.04f, 0.18f)
        }
        // Center spot
        lineBox(0.55f, 0.04f, 0.55f, 0f, 0.05f, 0f)

        // Penalty boxes
        val penW = 16.5f
        val penH = 40.3f
        for (side in listOf(-1f, 1f)) {
            val goalLineX = side * 52.5f
            val frontX = side * (52.5f - penW)
            lineBox(0.18f, 0.04f, penH, frontX, 0.05f, 0f)
            val midX = (goalLineX + frontX) / 2f
            lineBox(penW, 0.04f, 0.18f, midX, 0.05f, -penH / 2f)
            lineBox(penW, 0.04f, 0.18f, midX, 0.05f, penH / 2f)
            lineBox(0.45f, 0.04f, 0.45f, side * (52.5f - 11f), 0.05f, 0f)
        }

        // Goal areas
        val gaW = 5.5f
        val gaH = 18.32f
        for (side in listOf(-1f, 1f)) {
            val goalLineX = side * 52.5f
            val frontX = side * (52.5f - gaW)
            lineBox(0.18f, 0.04f, gaH, frontX, 0.05f, 0f)
            val midX = (goalLineX + frontX) / 2f
            lineBox(gaW, 0.04f, 0.18f, midX, 0.05f, -gaH / 2f)
            lineBox(gaW, 0.04f, 0.18f, midX, 0.05f, gaH / 2f)
        }

        // Goals frame
        val goalsNode = mb.node("goals")
        goalsNode.translation.set(0f, 0f, 0f)
        val gb = mb.part("goal_frame_part", GL20.GL_TRIANGLES, ATTRS, matGoal)
        val postH = 2.44f
        val goalHalfW = 3.66f
        for (side in listOf(-1f, 1f)) {
            val gx = side * 52.5f
            val backX = gx + side * 1.6f
            gb.setVertexTransform(Matrix4().translate(gx, postH / 2f, -goalHalfW)); gb.box(0.14f, postH, 0.14f)
            gb.setVertexTransform(Matrix4().translate(gx, postH / 2f, goalHalfW)); gb.box(0.14f, postH, 0.14f)
            gb.setVertexTransform(Matrix4().translate(gx, postH, 0f)); gb.box(0.14f, 0.14f, goalHalfW * 2f)
            gb.setVertexTransform(Matrix4().translate(backX, postH / 2f, -goalHalfW)); gb.box(0.10f, postH, 0.10f)
            gb.setVertexTransform(Matrix4().translate(backX, postH / 2f, goalHalfW)); gb.box(0.10f, postH, 0.10f)
            gb.setVertexTransform(Matrix4().translate(backX, 0.07f, 0f)); gb.box(0.10f, 0.10f, goalHalfW * 2f)
        }

        // Nets
        val nb = mb.part("goal_net_part", GL20.GL_TRIANGLES, ATTRS, matNet)
        for (side in listOf(-1f, 1f)) {
            val gx = side * 52.5f
            val backX = gx + side * 1.6f
            val midX = (gx + backX) / 2f
            nb.setVertexTransform(Matrix4().translate(backX, postH / 2f, 0f)); nb.box(0.04f, postH, goalHalfW * 2f)
            nb.setVertexTransform(Matrix4().translate(midX, postH, 0f)); nb.box(1.6f, 0.04f, goalHalfW * 2f)
            nb.setVertexTransform(Matrix4().translate(midX, postH / 2f, -goalHalfW)); nb.box(1.6f, postH, 0.04f)
            nb.setVertexTransform(Matrix4().translate(midX, postH / 2f, goalHalfW)); nb.box(1.6f, postH, 0.04f)
        }

        return mb.end()
    }

    private fun buildStadiumModel(): Model {
        val matStand = Material("stand", ColorAttribute.createDiffuse(Color(0.12f, 0.14f, 0.18f, 1f)))
        val matRoof = Material("roof", ColorAttribute.createDiffuse(Color(0.05f, 0.06f, 0.09f, 1f)))
        val matTunnel = Material("tunnel", ColorAttribute.createDiffuse(Color(0.02f, 0.02f, 0.03f, 1f)))
        val crowdCols = listOf(
            Color(0.85f, 0.20f, 0.20f, 1f), Color(0.90f, 0.85f, 0.75f, 1f),
            Color(0.20f, 0.40f, 0.85f, 1f), Color(0.90f, 0.80f, 0.20f, 1f),
            Color(0.20f, 0.70f, 0.30f, 1f), Color(0.25f, 0.25f, 0.30f, 1f)
        )
        val crowdMats = crowdCols.mapIndexed { i, c -> Material("crowd_$i", ColorAttribute.createDiffuse(c)) }

        val mb = ModelBuilder()
        mb.begin()

        // Stands
        val standsNode = mb.node("stands")
        standsNode.translation.set(0f, 0f, 0f)
        val sb = mb.part("stand_parts", GL20.GL_TRIANGLES, ATTRS, matStand)

        val tierZ = listOf(-38f, -43f, -48f, -53f)
        val tierY = listOf(2f, 4.5f, 7f, 9.5f)
        for (i in tierZ.indices) {
            sb.setVertexTransform(Matrix4().translate(0f, tierY[i] / 2f, tierZ[i]))
            sb.box(130f, tierY[i], 5.0f)
        }
        // Back wall
        sb.setVertexTransform(Matrix4().translate(0f, 8f, -58f)); sb.box(140f, 16f, 4f)
        // Side walls behind goals
        sb.setVertexTransform(Matrix4().translate(-62f, 6f, -10f)); sb.box(4f, 12f, 60f)
        sb.setVertexTransform(Matrix4().translate(62f, 6f, -10f)); sb.box(4f, 12f, 60f)

        // Tunnel
        val tunnelNode = mb.node("tunnel_node")
        tunnelNode.translation.set(0f, 0f, 0f)
        val tb = mb.part("tunnel_part", GL20.GL_TRIANGLES, ATTRS, matTunnel)
        tb.setVertexTransform(Matrix4().translate(0f, 3f, -36.8f)); tb.box(8f, 6f, 4f)

        // Roof
        val roofNode = mb.node("roof_node")
        roofNode.translation.set(0f, 0f, 0f)
        val rb = mb.part("roof_part", GL20.GL_TRIANGLES, ATTRS, matRoof)
        rb.setVertexTransform(Matrix4().translate(0f, 15.5f, -48f)); rb.box(140f, 1.0f, 28f)

        // Ad boards
        val matAd1 = Material("ad1", ColorAttribute.createDiffuse(Color(0.92f, 0.94f, 0.96f, 1f)))
        val matAd2 = Material("ad2", ColorAttribute.createDiffuse(Color(0.10f, 0.55f, 0.25f, 1f)))
        val matAd3 = Material("ad3", ColorAttribute.createDiffuse(Color(0.12f, 0.35f, 0.75f, 1f)))
        val adsNode = mb.node("ads")
        adsNode.translation.set(0f, 0f, 0f)
        val ad1b = mb.part("ad1_part", GL20.GL_TRIANGLES, ATTRS, matAd1)
        ad1b.setVertexTransform(Matrix4().translate(0f, 0.75f, -35.2f)); ad1b.box(105f, 1.1f, 0.25f)
        val ad2b = mb.part("ad2_part", GL20.GL_TRIANGLES, ATTRS, matAd2)
        ad2b.setVertexTransform(Matrix4().translate(-26f, 0.78f, -35.05f)); ad2b.box(30f, 0.9f, 0.12f)
        ad2b.setVertexTransform(Matrix4().translate(28f, 0.78f, -35.05f)); ad2b.box(28f, 0.9f, 0.12f)
        val ad3b = mb.part("ad3_part", GL20.GL_TRIANGLES, ATTRS, matAd3)
        ad3b.setVertexTransform(Matrix4().translate(0f, 0.78f, -35.05f)); ad3b.box(20f, 0.9f, 0.12f)

        // Crowd
        val crowdNode = mb.node("crowd")
        crowdNode.translation.set(0f, 0f, 0f)
        val crowdBuilders = crowdMats.map { mat ->
            mb.part("crowd_${mat.id}", GL20.GL_TRIANGLES, ATTRS, mat)
        }

        var rnd = 12345
        fun nextRand(): Int {
            rnd = (rnd * 1103515245 + 12345) and 0x7fffffff
            return rnd
        }

        for (t in tierZ.indices) {
            val baseZ = tierZ[t]
            val baseY = tierY[t] + 0.8f
            for (row in 0 until 2) {
                var x = -62f
                while (x <= 62f) {
                    val zJitter = ((nextRand() % 100) / 100f - 0.5f) * 1.6f
                    val zPos = baseZ - 1.0f + row * 2.2f + zJitter
                    val builder = crowdBuilders[nextRand() % crowdBuilders.size]
                    builder.setVertexTransform(Matrix4().translate(x, baseY, zPos))
                    builder.box(1.2f, 1.2f, 1.2f)
                    x += 2.4f
                }
            }
        }

        return mb.end()
    }

    private fun buildPlayerModel(): Model {
        val matJersey = Material("jersey", ColorAttribute.createDiffuse(Color.WHITE))
        val matShorts = Material("shorts", ColorAttribute.createDiffuse(Color.WHITE))
        val matSkin = Material("skin", ColorAttribute.createDiffuse(Color(0.78f, 0.58f, 0.42f, 1f)))
        val matHair = Material("hair", ColorAttribute.createDiffuse(Color(0.08f, 0.05f, 0.03f, 1f)))
        val matBoots = Material("boots", ColorAttribute.createDiffuse(Color(0.05f, 0.05f, 0.06f, 1f)))

        val mb = ModelBuilder()
        mb.begin()

        // Torso
        val torsoNode = mb.node("torso")
        torsoNode.translation.set(0f, 1.32f, 0f)
        val torsoPb = mb.part("torso_part", GL20.GL_TRIANGLES, ATTRS, matJersey)
        torsoPb.box(0.56f, 0.68f, 0.34f)

        // Shorts
        val shortsNode = mb.node("shorts")
        shortsNode.translation.set(0f, 0.92f, 0f)
        val shortsPb = mb.part("shorts_part", GL20.GL_TRIANGLES, ATTRS, matShorts)
        shortsPb.box(0.52f, 0.34f, 0.30f)

        // Head
        val headNode = mb.node("head")
        headNode.translation.set(0f, 1.94f, 0f)
        val headPb = mb.part("head_part", GL20.GL_TRIANGLES, ATTRS, matSkin)
        headPb.sphere(0.30f, 0.32f, 0.30f, 14, 14)

        // Hair
        val hairNode = mb.node("hair")
        hairNode.translation.set(0f, 2.08f, -0.03f)
        val hairPb = mb.part("hair_part", GL20.GL_TRIANGLES, ATTRS, matHair)
        hairPb.sphere(0.32f, 0.18f, 0.32f, 12, 10)

        // Left leg (pivot at hip)
        val lLegNode = mb.node("leftLeg")
        lLegNode.translation.set(-0.16f, 0.86f, 0f)
        val lLegPb = mb.part("leftLeg_part", GL20.GL_TRIANGLES, ATTRS, matSkin)
        lLegPb.setVertexTransform(Matrix4().translate(0f, -0.41f, 0f))
        lLegPb.box(0.15f, 0.82f, 0.18f)
        val lBootPb = mb.part("leftBoot_part", GL20.GL_TRIANGLES, ATTRS, matBoots)
        lBootPb.setVertexTransform(Matrix4().translate(0f, -0.86f, 0.07f))
        lBootPb.box(0.18f, 0.14f, 0.30f)

        // Right leg
        val rLegNode = mb.node("rightLeg")
        rLegNode.translation.set(0.16f, 0.86f, 0f)
        val rLegPb = mb.part("rightLeg_part", GL20.GL_TRIANGLES, ATTRS, matSkin)
        rLegPb.setVertexTransform(Matrix4().translate(0f, -0.41f, 0f))
        rLegPb.box(0.15f, 0.82f, 0.18f)
        val rBootPb = mb.part("rightBoot_part", GL20.GL_TRIANGLES, ATTRS, matBoots)
        rBootPb.setVertexTransform(Matrix4().translate(0f, -0.86f, 0.07f))
        rBootPb.box(0.18f, 0.14f, 0.30f)

        // Left arm (pivot at shoulder)
        val lArmNode = mb.node("leftArm")
        lArmNode.translation.set(-0.38f, 1.58f, 0f)
        val lArmPb = mb.part("leftArm_part", GL20.GL_TRIANGLES, ATTRS, matJersey)
        lArmPb.setVertexTransform(Matrix4().translate(0f, -0.13f, 0f))
        lArmPb.box(0.14f, 0.26f, 0.16f)
        val lForePb = mb.part("leftForearm_part", GL20.GL_TRIANGLES, ATTRS, matSkin)
        lForePb.setVertexTransform(Matrix4().translate(0f, -0.42f, 0f))
        lForePb.box(0.12f, 0.30f, 0.14f)

        // Right arm
        val rArmNode = mb.node("rightArm")
        rArmNode.translation.set(0.38f, 1.58f, 0f)
        val rArmPb = mb.part("rightArm_part", GL20.GL_TRIANGLES, ATTRS, matJersey)
        rArmPb.setVertexTransform(Matrix4().translate(0f, -0.13f, 0f))
        rArmPb.box(0.14f, 0.26f, 0.16f)
        val rForePb = mb.part("rightForearm_part", GL20.GL_TRIANGLES, ATTRS, matSkin)
        rForePb.setVertexTransform(Matrix4().translate(0f, -0.42f, 0f))
        rForePb.box(0.12f, 0.30f, 0.14f)

        return mb.end()
    }

    private fun buildBallModel(): Model {
        val matWhite = Material("ball_white", ColorAttribute.createDiffuse(Color.WHITE))
        val matBlack = Material("ball_black", ColorAttribute.createDiffuse(Color(0.06f, 0.06f, 0.08f, 1f)))
        val mb = ModelBuilder()
        mb.begin()
        val ballNode = mb.node("ball")
        ballNode.translation.set(0f, 0f, 0f)
        val whitePb = mb.part("ball_white_part", GL20.GL_TRIANGLES, ATTRS, matWhite)
        whitePb.sphere(0.72f, 0.72f, 0.72f, 16, 16)
        val blackPb = mb.part("ball_black_part", GL20.GL_TRIANGLES, ATTRS, matBlack)
        val dirs = listOf(
            Vector3(1f, 0f, 0f), Vector3(-1f, 0f, 0f),
            Vector3(0f, 1f, 0f), Vector3(0f, -1f, 0f),
            Vector3(0f, 0f, 1f), Vector3(0f, 0f, -1f)
        )
        for (d in dirs) {
            blackPb.setVertexTransform(Matrix4().translate(d.x * 0.28f, d.y * 0.28f, d.z * 0.28f))
            blackPb.box(0.16f, 0.16f, 0.16f)
        }
        return mb.end()
    }

    private fun buildShadowModel(): Model {
        val mat = Material("shadow", ColorAttribute.createDiffuse(Color(0.03f, 0.15f, 0.05f, 1f)))
        val mb = ModelBuilder()
        mb.begin()
        val node = mb.node("shadow")
        node.translation.set(0f, 0f, 0f)
        val pb = mb.part("shadow_part", GL20.GL_TRIANGLES, ATTRS, mat)
        pb.sphere(1.5f, 0.04f, 1.5f, 16, 8)
        return mb.end()
    }

    private fun buildPointerModel(): Model {
        val mat = Material("pointer", ColorAttribute.createDiffuse(Color(0.15f, 0.90f, 0.35f, 1f)))
        val mb = ModelBuilder()
        mb.begin()
        val node = mb.node("pointer")
        node.translation.set(0f, 0f, 0f)
        val pb = mb.part("pointer_part", GL20.GL_TRIANGLES, ATTRS, mat)
        pb.sphere(0.45f, 0.55f, 0.45f, 12, 12)
        return mb.end()
    }
}

class MatchScreen(private val game: UdlGame) : Screen {
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val p3 = Vector3()

    private val cam3d = PerspectiveCamera(
        48f,
        Gdx.graphics.width.toFloat().coerceAtLeast(1280f),
        Gdx.graphics.height.toFloat().coerceAtLeast(720f)
    ).apply {
        near = 0.5f
        far = 260f
        position.set(0f, 19f, 39f)
        lookAt(0f, 1.8f, -4f)
        update()
    }

    // 2D gameplay world (kept for physics & HUD)
    private var fieldLeft = 40f
    private var fieldRight = 1240f
    private var fieldBottom = 40f
    private var fieldTop = 680f
    private var centerX = 640f
    private var centerY = 360f
    private var goalTop = 460f
    private var goalBottom = 260f
    private var fieldW = 1200f
    private var fieldH = 640f

    private val entities = mutableListOf<Entity>()
    private var ballX = 640f
    private var ballY = 360f
    private var ballVX = 0f
    private var ballVY = 0f
    private var ballZ = 0f
    private var ballVZ = 0f
    private val ballR = 14f

    // Joystick (bottom-left)
    private var joyPointer = -1
    private var joyCenterX = 210f
    private var joyCenterY = 175f
    private val joyOuterR = 110f
    private val joyKnobR = 44f
    private var joyVectorX = 0f
    private var joyVectorY = 0f
    private var joyActive = false

    // Action buttons (bottom-right)
    private var btnAPointer = -1
    private var btnBPointer = -1
    private var btnCPointer = -1
    private var shootCharging = false
    private var shootCharge = 0f

    private var btnAX = 1140f; private var btnAY = 130f; private val btnAR = 78f
    private var btnBX = 960f; private var btnBY = 150f; private val btnBR = 62f
    private var btnCX = 1090f; private var btnCY = 300f; private val btnCR = 62f

    // Top HUD
    private val pauseRect = Rectangle()
    private val boostRect = Rectangle()
    private var speedBoost = false
    private var paused = false
    private val pauseResumeRect = Rectangle()
    private val pauseExitRect = Rectangle()

    private var manualIndex = -1
    private var manualTimer = 0f

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var totalSeconds = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false

    // Camera follow state
    private var camFollowX = 0f
    private var camFollowZ = 0f

    // Stats
    private val goals = mutableListOf<GoalEvent>()
    private var homeShots = 0
    private var awayShots = 0
    private var homePossessionTime = 0f
    private var awayPossessionTime = 0f
    private var lastKickerName = ""
    private var lastKickerTeam = 0

    private val playerSpeed = 420f
    private val aiSpeed = 340f
    private val kickPower = 720f
    private val passPower = 540f
    private val friction = 0.985f
    private val kickThreshold = 150f
    private val ballControlRange = 85f
    private val dribbleSpeed = 160f

    // 3D instances
    private lateinit var pitchInstance: ModelInstance
    private lateinit var stadiumInstance: ModelInstance
    private lateinit var ballInstance: ModelInstance
    private lateinit var ballShadowInstance: ModelInstance
    private lateinit var pointerInstance: ModelInstance

    private val homeTeam: Team get() = game.playerTeam ?: Db.allTeams().first()
    private val awayTeam: Team get() = game.opponentTeam ?: Db.allTeams().last()
    private val homeColor: Color get() = homeTeam.primary
    private val awayColor: Color get() = awayTeam.primary
    private val homeShorts = Color.WHITE
    private val awayShorts = Color(0.08f, 0.1f, 0.15f, 1f)
    private val homeSkin = Color(0.78f, 0.58f, 0.42f, 1f)
    private val awaySkin = Color(0.55f, 0.4f, 0.28f, 1f)

    private fun copyInstanceMaterials(mi: ModelInstance) {
        for (i in 0 until mi.materials.size) {
            mi.materials.set(i, Material(mi.materials.get(i)))
        }
    }

    private fun init3DInstances() {
        pitchInstance = ModelInstance(Match3D.pitchModel)
        stadiumInstance = ModelInstance(Match3D.stadiumModel)
        ballInstance = ModelInstance(Match3D.ballModel)
        copyInstanceMaterials(ballInstance)
        ballInstance.getMaterial("ball_white")?.set(ColorAttribute.createDiffuse(game.settings.ballColor))
        ballShadowInstance = ModelInstance(Match3D.shadowModel)
        pointerInstance = ModelInstance(Match3D.pointerModel)
    }

    private fun recomputeField() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 40f
        fieldLeft = margin; fieldRight = w - margin
        fieldBottom = margin; fieldTop = h - margin
        fieldW = fieldRight - fieldLeft; fieldH = fieldTop - fieldBottom
        centerX = w / 2f; centerY = h / 2f
        goalTop = centerY + 100f; goalBottom = centerY - 100f

        joyCenterX = 210f
        joyCenterY = 175f

        btnAX = w - 125f; btnAY = 130f
        btnBX = w - 295f; btnBY = 148f
        btnCX = w - 165f; btnCY = 295f

        pauseRect.set(20f, h - 64f, 48f, 44f)
        boostRect.set(w - 74f, h - 64f, 54f, 44f)
    }

    private fun worldTo3D(wx2d: Float, wy2d: Float, out: Vector3) {
        val nx = ((wx2d - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val ny = ((wy2d - fieldBottom) / fieldH).coerceIn(0f, 1f)
        out.set(-52.5f + nx * 105f, 0f, 34f - ny * 68f)
    }

    private fun slotCompatible(slotRole: String, playerPos: String): Boolean {
        if (slotRole == playerPos) return true
        val groups = listOf(
            setOf("GK"),
            setOf("CB", "RB", "LB", "LWB", "RWB"),
            setOf("CDM", "CM", "CAM", "LM", "RM"),
            setOf("LW", "RW", "ST", "CF")
        )
        return groups.any { slotRole in it && playerPos in it }
    }

    private fun arrangeForFormation(formation: Formation, starters: List<Player>): List<Player> {
        val available = starters.toMutableList()
        val ordered = mutableListOf<Player>()
        for (slot in formation.positions) {
            val idx = available.indexOfFirst { slotCompatible(slot.role, it.position) }
            val pick = if (idx >= 0) available.removeAt(idx) else available.removeAt(0)
            ordered.add(pick)
        }
        return ordered
    }

    private fun setupEntities() {
        Match3D.ensureInit()
        entities.clear()
        val homeFormation = game.playerFormation ?: Db.formations.first()
        val awayFormation = Db.formations.first()

        val homeStarters = SquadExtras.starters(homeTeam, game.playerSquad)
        val awayStarters = SquadExtras.starters(awayTeam, null)

        val homeOrdered = arrangeForFormation(homeFormation, homeStarters)
        val awayOrdered = arrangeForFormation(awayFormation, awayStarters)

        fun createEntity(
            team: Int, role: String, baseX: Float, baseY: Float, p: Player
        ): Entity {
            val e = Entity(team, 0f, 0f, if (team == 0) 1f else -1f, 0f, role, baseX, baseY, p.number, p.name, p.rating)
            val mi = ModelInstance(Match3D.playerModel)
            copyInstanceMaterials(mi)
            val jerseyCol = if (role == "GK") {
                if (team == 0) Color(0.95f, 0.80f, 0.15f, 1f) else Color(0.10f, 0.80f, 0.30f, 1f)
            } else {
                if (team == 0) homeColor else awayColor
            }
            val shortsCol = if (team == 0) homeShorts else awayShorts
            val skinCol = if (team == 0) homeSkin else awaySkin
            mi.getMaterial("jersey")?.set(ColorAttribute.createDiffuse(jerseyCol))
            mi.getMaterial("shorts")?.set(ColorAttribute.createDiffuse(shortsCol))
            mi.getMaterial("skin")?.set(ColorAttribute.createDiffuse(skinCol))
            mi.getMaterial("hair")?.set(ColorAttribute.createDiffuse(Color(0.08f, 0.05f, 0.03f, 1f)))
            mi.getMaterial("boots")?.set(ColorAttribute.createDiffuse(Color(0.05f, 0.05f, 0.06f, 1f)))
            e.modelInstance = mi
            e.shadowInstance = ModelInstance(Match3D.shadowModel)
            return e
        }

        homeFormation.positions.forEachIndexed { i, pos ->
            val p = homeOrdered.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(createEntity(0, pos.role, pos.x, pos.y, p))
        }
        awayFormation.positions.forEachIndexed { i, pos ->
            val p = awayOrdered.getOrNull(i) ?: Player("P${i + 1}", pos.role, 70, i + 1)
            entities.add(createEntity(1, pos.role, pos.x, pos.y, p))
        }
    }

    private fun resetPositions() {
        entities.forEach { e ->
            if (e.team == 0) {
                e.x = fieldLeft + e.baseX * fieldW
                e.y = fieldBottom + e.baseY * fieldH
                e.faceX = 1f; e.faceY = 0f
            } else {
                e.x = fieldRight - e.baseX * fieldW
                e.y = fieldBottom + (1f - e.baseY) * fieldH
                e.faceX = -1f; e.faceY = 0f
            }
        }
        ballX = centerX; ballY = centerY
        ballVX = 0f; ballVY = 0f
        ballZ = 0f; ballVZ = 0f
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        manualIndex = -1; manualTimer = 0f
    }

    override fun show() {
        totalSeconds = game.settings.matchSeconds.toFloat()
        timeLeft = totalSeconds
        playerScore = 0; opponentScore = 0
        gameOver = false; paused = false; resetTimer = 0f
        shootCharging = false; shootCharge = 0f
        btnAPointer = -1; btnBPointer = -1; btnCPointer = -1
        manualIndex = -1; manualTimer = 0f
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        goals.clear()
        homeShots = 0; awayShots = 0
        homePossessionTime = 0f; awayPossessionTime = 0f
        lastKickerName = ""; lastKickerTeam = 0
        initialized = false
        speedBoost = false
        camFollowX = 0f; camFollowZ = 0f

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                val wx = tmp.x; val wy = tmp.y

                if (paused) {
                    if (pauseResumeRect.contains(wx, wy)) { paused = false; return true }
                    if (pauseExitRect.contains(wx, wy)) { game.setScreen(MenuScreen(game)); return true }
                    return true
                }
                if (gameOver) { endMatch(); return true }

                if (pauseRect.contains(wx, wy)) { paused = true; return true }
                if (boostRect.contains(wx, wy)) { speedBoost = !speedBoost; return true }

                if (inCircle(wx, wy, btnAX, btnAY, btnAR)) {
                    shootCharging = true; shootCharge = 0f; btnAPointer = pointer
                    return true
                }
                if (inCircle(wx, wy, btnBX, btnBY, btnBR)) {
                    btnBPointer = pointer; doLowPass(); return true
                }
                if (inCircle(wx, wy, btnCX, btnCY, btnCR)) {
                    btnCPointer = pointer; doLoftedKick(); return true
                }

                if (wx < viewport.worldWidth * 0.48f) {
                    joyPointer = pointer
                    joyActive = true
                    joyCenterX = wx.coerceIn(100f, 360f)
                    joyCenterY = wy.coerceIn(120f, 320f)
                    joyVectorX = 0f; joyVectorY = 0f
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (pointer == joyPointer && joyActive) {
                    val dx = tmp.x - joyCenterX
                    val dy = tmp.y - joyCenterY
                    val d = sqrt(dx * dx + dy * dy)
                    if (d > 1f) {
                        val clamped = min(d, joyOuterR)
                        joyVectorX = (dx / d) * (clamped / joyOuterR)
                        joyVectorY = (dy / d) * (clamped / joyOuterR)
                    }
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer == btnAPointer && shootCharging) {
                    doHardKick(shootCharge)
                    shootCharging = false; btnAPointer = -1; shootCharge = 0f
                }
                if (pointer == joyPointer) {
                    joyActive = false; joyPointer = -1
                    joyVectorX = 0f; joyVectorY = 0f
                }
                if (pointer == btnBPointer) btnBPointer = -1
                if (pointer == btnCPointer) btnCPointer = -1
                return true
            }
        }
    }

    private fun inCircle(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = x - cx; val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    private fun endMatch() {
        val homePoss = if (homePossessionTime + awayPossessionTime > 0f)
            homePossessionTime / (homePossessionTime + awayPossessionTime)
        else 0.5f
        val result = MatchResult(
            homeTeam = homeTeam,
            awayTeam = awayTeam,
            homeScore = playerScore,
            awayScore = opponentScore,
            goals = goals.toList(),
            homeShots = homeShots,
            awayShots = awayShots,
            homePossession = homePoss
        )
        game.lastResult = result
        game.career.recordMatch(playerScore, opponentScore)
        for (g in goals) {
            if (g.team == 0) {
                homeTeam.players.firstOrNull { it.name == g.scorer }?.let {
                    it.form = (it.form + 1).coerceAtMost(3)
                }
            }
        }
        game.setScreen(ResultsScreen(game))
    }

    private fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2; val dy = y1 - y2; return dx * dx + dy * dy
    }
    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float = sqrt(dist2(x1, y1, x2, y2))

    private fun nearestToBall(team: Int): Entity? {
        var best: Entity? = null; var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != team) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < bestD) { bestD = d; best = e }
        }
        return best
    }

    private fun nearestAIToBall(team: Int, exclude: Entity?): Entity? {
        var best: Entity? = null; var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != team || e === exclude) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < bestD) { bestD = d; best = e }
        }
        return best
    }

    private fun controlledEntity(): Entity? {
        if (manualTimer > 0f && manualIndex in entities.indices) return entities[manualIndex]
        return nearestToBall(0)
    }

    private fun moveToward(e: Entity, tx: Float, ty: Float, speed: Float, delta: Float) {
        val dx = tx - e.x; val dy = ty - e.y
        val d = sqrt(dx * dx + dy * dy)
        if (d > 5f) {
            val step = min(speed * delta, d)
            e.x += dx / d * step; e.y += dy / d * step
            e.faceX = dx / d; e.faceY = dy / d
            e.animPhase += delta * 12f
            e.moveBlend = (e.moveBlend + delta * 10f).coerceAtMost(1f)
        }
    }

    private fun moveByVector(e: Entity, vx: Float, vy: Float, speed: Float, delta: Float) {
        val len = sqrt(vx * vx + vy * vy)
        if (len > 0.05f) {
            val step = speed * delta * min(1f, len)
            e.x += (vx / len) * step
            e.y += (vy / len) * step
            e.faceX = vx / len
            e.faceY = vy / len
            e.animPhase += delta * 13f
            e.moveBlend = (e.moveBlend + delta * 10f).coerceAtMost(1f)
        }
    }

    private fun clampEntity(e: Entity) {
        e.x = e.x.coerceIn(fieldLeft + e.radius, fieldRight - e.radius)
        e.y = e.y.coerceIn(fieldBottom + e.radius, fieldTop - e.radius)
    }

    private fun updateFormationAI(e: Entity, delta: Float) {
        val speed = aiSpeed * game.settings.difficulty.aiSpeedMul
        if (e.isGK) {
            val gkX = if (e.team == 0) fieldLeft + 50f else fieldRight - 50f
            val gkY = centerY + (ballY - centerY) * 0.4f
            moveToward(e, gkX, gkY, speed * 1.1f, delta)
            return
        }
        var targetX: Float; var targetY: Float
        if (e.team == 0) {
            targetX = fieldLeft + e.baseX * fieldW; targetY = fieldBottom + e.baseY * fieldH
        } else {
            targetX = fieldRight - e.baseX * fieldW; targetY = fieldBottom + (1f - e.baseY) * fieldH
        }
        targetX += (ballX - centerX) * 0.3f
        targetY += (ballY - centerY) * 0.3f
        moveToward(e, targetX, targetY, speed, delta)
    }

    private fun doHardKick(charge: Float) {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val goalX = fieldRight; val goalY = centerY
        val dx = goalX - controlled.x; val dy = goalY - controlled.y
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val effectiveCharge = if (charge < 0.15f) 0.45f else charge
        val power = kickPower * (0.65f + effectiveCharge * 0.85f)
        ballVX = dx / d * power
        ballVY = dy / d * power
        ballVZ = 90f + effectiveCharge * 90f
        homeShots++
        lastKickerName = controlled.name
        lastKickerTeam = 0
        manualTimer = 0f
    }

    private fun doLowPass() {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val fx = controlled.faceX; val fy = controlled.faceY
        val fLen = max(sqrt(fx * fx + fy * fy), 0.01f)
        val ux = fx / fLen; val uy = fy / fLen
        var best: Entity? = null; var bestScore = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != 0 || e === controlled) continue
            val dx = e.x - controlled.x; val dy = e.y - controlled.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 40f || d > 620f) continue
            val dot = (dx * ux + dy * uy) / d
            if (dot < 0.15f) continue
            val score = d / (dot + 0.25f)
            if (score < bestScore) { bestScore = score; best = e }
        }
        if (best != null) {
            val dx = best.x - controlled.x; val dy = best.y - controlled.y
            val d = max(sqrt(dx * dx + dy * dy), 1f)
            ballVX = dx / d * passPower; ballVY = dy / d * passPower
        } else {
            ballVX = ux * passPower * 0.85f; ballVY = uy * passPower * 0.85f
        }
        ballVZ = 0f; ballZ = 0f
        lastKickerName = controlled.name
        lastKickerTeam = 0
        manualTimer = 0f
    }

    private fun doLoftedKick() {
        val controlled = controlledEntity() ?: return
        if (dist(controlled.x, controlled.y, ballX, ballY) > ballControlRange) return
        val fx = controlled.faceX; val fy = controlled.faceY
        val fLen = max(sqrt(fx * fx + fy * fy), 0.01f)
        val ux = fx / fLen; val uy = fy / fLen

        var target: Entity? = null
        var bestScore = -Float.MAX_VALUE
        for (e in entities) {
            if (e.team != 0 || e === controlled) continue
            val dx = e.x - controlled.x; val dy = e.y - controlled.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 80f || d > 700f) continue
            val dot = (dx * ux + dy * uy) / d
            if (dot < 0.0f) continue
            val forwardBonus = dx * 0.5f
            val score = dot * 400f + forwardBonus - d * 0.3f
            if (score > bestScore) { bestScore = score; target = e }
        }
        val tx = target?.x ?: (controlled.x + ux * 420f)
        val ty = target?.y ?: (controlled.y + uy * 420f)
        val dx = tx - controlled.x; val dy = ty - controlled.y
        val d = max(sqrt(dx * dx + dy * dy), 1f)
        val power = passPower * 1.15f
        ballVX = dx / d * power; ballVY = dy / d * power
        ballVZ = 220f
        lastKickerName = controlled.name
        lastKickerTeam = 0
        manualTimer = 0f
    }

    private fun update(delta: Float) {
        if (paused) return
        if (shootCharging) shootCharge = (shootCharge + delta * 1.3f).coerceAtMost(1f)
        if (manualTimer > 0f) manualTimer -= delta

        if (gameOver) return
        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) resetPositions()
            return
        }
        timeLeft -= delta
        if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }

        // decay move animation blend
        for (e in entities) {
            e.moveBlend = (e.moveBlend - delta * 5f).coerceAtLeast(0f)
        }

        val homeNear = nearestToBall(0)
        val awayNear = nearestToBall(1)
        if (homeNear != null && awayNear != null) {
            val hd = dist2(homeNear.x, homeNear.y, ballX, ballY)
            val ad = dist2(awayNear.x, awayNear.y, ballX, ballY)
            if (hd < ad) homePossessionTime += delta else awayPossessionTime += delta
        }

        val controlled = controlledEntity()
        val boostMul = if (speedBoost) 1.18f else 1.0f
        val aiSpeedMul = game.settings.difficulty.aiSpeedMul * boostMul

        for (e in entities) {
            when {
                e === controlled && joyActive -> {
                    moveByVector(e, joyVectorX, joyVectorY, playerSpeed * boostMul, delta)
                }
                e === controlled -> moveToward(e, ballX, ballY, playerSpeed * 0.75f * boostMul, delta)
                e === homeNear -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul, delta)
                e === awayNear -> moveToward(e, ballX, ballY, aiSpeed * aiSpeedMul * 1.05f, delta)
                else -> updateFormationAI(e, delta)
            }
            clampEntity(e)
        }

        ballX += ballVX * delta
        ballY += ballVY * delta
        ballVX *= friction
        ballVY *= friction
        if (ballVX * ballVX + ballVY * ballVY < 100f) { ballVX = 0f; ballVY = 0f }

        if (ballZ > 0f || ballVZ > 0f) {
            ballZ += ballVZ * delta
            ballVZ -= 520f * delta
            if (ballZ <= 0f) { ballZ = 0f; ballVZ = 0f }
        }

        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.8f }
        if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.8f }

        val inGoalMouth = ballY in goalBottom..goalTop
        if (ballX - ballR < fieldLeft && !inGoalMouth) { ballX = fieldLeft + ballR; ballVX = -ballVX * 0.8f }
        if (ballX + ballR > fieldRight && !inGoalMouth) { ballX = fieldRight - ballR; ballVX = -ballVX * 0.8f }

        val elapsed = totalSeconds - timeLeft
        val minute = (elapsed * 90f / totalSeconds).toInt().coerceIn(1, 90)

        if (ballX + ballR >= fieldRight && inGoalMouth) {
            playerScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Player" }, 0, minute))
            ballX = fieldRight + ballR; ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f
            resetTimer = 1f
            return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Opponent" }, 1, minute))
            ballX = fieldLeft - ballR; ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f
            resetTimer = 1f
            return
        }

        for (e in entities) {
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f && ballZ < 38f) {
                val overlap = e.radius + ballR - d
                val nx = (ballX - e.x) / d; val ny = (ballY - e.y) / d
                ballX += nx * overlap; ballY += ny * overlap
                val currentSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
                if (currentSpeed < 100f) { ballVX = nx * dribbleSpeed; ballVY = ny * dribbleSpeed }
                lastKickerName = e.name
                lastKickerTeam = e.team
            }
        }

        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed < kickThreshold && ballZ < 20f) {
            val aiHomeNearest = nearestAIToBall(0, controlled)
            if (aiHomeNearest != null && dist(aiHomeNearest.x, aiHomeNearest.y, ballX, ballY) < aiHomeNearest.radius + ballR) {
                val dx = fieldRight - aiHomeNearest.x; val dy = centerY - aiHomeNearest.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                ballVX = dx / d * kickPower * 0.85f; ballVY = dy / d * kickPower * 0.85f
                homeShots++; lastKickerName = aiHomeNearest.name; lastKickerTeam = 0
            }
            if (awayNear != null && dist(awayNear.x, awayNear.y, ballX, ballY) < awayNear.radius + ballR) {
                val dx = fieldLeft - awayNear.x; val dy = centerY - awayNear.y
                val d = max(sqrt(dx * dx + dy * dy), 1f)
                val power = kickPower * game.settings.difficulty.aiKickMul * 0.85f
                ballVX = dx / d * power; ballVY = dy / d * power
                awayShots++; lastKickerName = awayNear.name; lastKickerTeam = 1
            }
        }
    }

    // ==================== 2D HUD ====================

    private fun drawHudShapes(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)

        val barH = 44f
        val barY = h - barH - 14f
        val barW = 420f
        val barX = w / 2f - barW / 2f

        // Pause button
        roundedRect(shapes, pauseRect.x, pauseRect.y, pauseRect.width, pauseRect.height, 8f, Color(0.12f, 0.18f, 0.28f, 0.92f))
        shapes.setColor(0.9f, 0.95f, 1f, 1f)
        shapes.rect(pauseRect.x + 14f, pauseRect.y + 11f, 6f, 22f)
        shapes.rect(pauseRect.x + 26f, pauseRect.y + 11f, 6f, 22f)

        // Boost R+
        val boostCol = if (speedBoost) Color(0.2f, 0.75f, 0.35f, 0.95f) else Color(0.12f, 0.18f, 0.28f, 0.92f)
        roundedRect(shapes, boostRect.x, boostRect.y, boostRect.width, boostRect.height, 8f, boostCol)

        // Scoreboard
        roundedRect(shapes, barX, barY, barW, barH, 10f, Color(0.08f, 0.12f, 0.2f, 0.95f))
        roundedRect(shapes, barX + 8f, barY + 6f, 32f, 32f, 6f, homeColor)
        roundedRect(shapes, barX + barW - 40f, barY + 6f, 32f, 32f, 6f, awayColor)
        roundedRect(shapes, barX + 150f, barY + 6f, 120f, 32f, 8f, Color(0.95f, 0.97f, 1f, 0.96f))
        roundedRect(shapes, barX + barW + 10f, barY, 96f, barH, 10f, Color(0.08f, 0.12f, 0.2f, 0.95f))

        // Joystick
        shapes.setColor(1f, 1f, 1f, 0.14f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR, 40)
        shapes.setColor(1f, 1f, 1f, 0.22f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR - 4f, 40)
        shapes.setColor(0.15f, 0.2f, 0.28f, 0.35f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR - 8f, 40)

        shapes.setColor(1f, 1f, 1f, 0.55f)
        shapes.triangle(joyCenterX - 7f, joyCenterY + joyOuterR * 0.68f, joyCenterX + 7f, joyCenterY + joyOuterR * 0.68f, joyCenterX, joyCenterY + joyOuterR * 0.82f)
        shapes.triangle(joyCenterX - 7f, joyCenterY - joyOuterR * 0.68f, joyCenterX + 7f, joyCenterY - joyOuterR * 0.68f, joyCenterX, joyCenterY - joyOuterR * 0.82f)
        shapes.triangle(joyCenterX - joyOuterR * 0.68f, joyCenterY + 7f, joyCenterX - joyOuterR * 0.68f, joyCenterY - 7f, joyCenterX - joyOuterR * 0.82f, joyCenterY)
        shapes.triangle(joyCenterX + joyOuterR * 0.68f, joyCenterY + 7f, joyCenterX + joyOuterR * 0.68f, joyCenterY - 7f, joyCenterX + joyOuterR * 0.82f, joyCenterY)

        val kx = joyCenterX + joyVectorX * (joyOuterR - joyKnobR * 0.6f)
        val ky = joyCenterY + joyVectorY * (joyOuterR - joyKnobR * 0.6f)
        shapes.setColor(1f, 1f, 1f, 0.28f)
        shapes.circle(kx, ky, joyKnobR, 32)
        shapes.setColor(0.82f, 0.86f, 0.9f, 0.55f)
        shapes.circle(kx, ky, joyKnobR - 5f, 32)

        // Action buttons
        shapes.setColor(1f, 1f, 1f, 0.18f); shapes.circle(btnAX, btnAY, btnAR, 36)
        shapes.setColor(0.9f, 0.92f, 0.95f, 0.32f); shapes.circle(btnAX, btnAY, btnAR - 5f, 36)

        shapes.setColor(1f, 1f, 1f, 0.18f); shapes.circle(btnBX, btnBY, btnBR, 32)
        shapes.setColor(0.9f, 0.92f, 0.95f, 0.32f); shapes.circle(btnBX, btnBY, btnBR - 5f, 32)

        shapes.setColor(1f, 1f, 1f, 0.18f); shapes.circle(btnCX, btnCY, btnCR, 32)
        shapes.setColor(0.9f, 0.92f, 0.95f, 0.32f); shapes.circle(btnCX, btnCY, btnCR - 5f, 32)

        if (shootCharging) {
            val barW2 = 140f
            val barH2 = 12f
            val bx = btnAX - barW2 / 2f
            val by = btnAY + btnAR + 12f
            roundedRect(shapes, bx, by, barW2, barH2, 6f, Color(0.1f, 0.12f, 0.16f, 0.9f))
            val r = 0.25f + 0.75f * shootCharge
            val g = 0.9f - 0.7f * shootCharge
            roundedRect(shapes, bx, by, barW2 * shootCharge, barH2, 6f, Color(r, g, 0.2f, 1f))
        }

        // Mini radar
        val radarW = 170f
        val radarH = 92f
        val radarX = w / 2f - radarW / 2f
        val radarY = 58f
        roundedRect(shapes, radarX, radarY, radarW, radarH, 6f, Color(0.06f, 0.12f, 0.08f, 0.82f))
        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.rect(radarX + 8f, radarY + 8f, radarW - 16f, radarH - 16f)
        shapes.rect(radarX + radarW / 2f - 1f, radarY + 8f, 2f, radarH - 16f)

        for (e in entities) {
            val nx = ((e.x - fieldLeft) / fieldW).coerceIn(0f, 1f)
            val ny = ((e.y - fieldBottom) / fieldH).coerceIn(0f, 1f)
            val dx = radarX + 12f + nx * (radarW - 24f)
            val dy = radarY + 12f + ny * (radarH - 24f)
            shapes.setColor(if (e.team == 0) Color(0.95f, 0.3f, 0.3f, 1f) else Color(0.35f, 0.75f, 1f, 1f))
            shapes.circle(dx, dy, 2.6f, 8)
        }
        val bnx = ((ballX - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val bny = ((ballY - fieldBottom) / fieldH).coerceIn(0f, 1f)
        shapes.setColor(1f, 1f, 0.3f, 1f)
        shapes.circle(radarX + 12f + bnx * (radarW - 24f), radarY + 12f + bny * (radarH - 24f), 3.2f, 10)

        // Attacking banner
        val attacking = controlledEntity()?.let { it.x > centerX - 80f } ?: true
        val bannerW = 170f
        val bannerH = 26f
        val bannerX = w / 2f - bannerW / 2f
        val bannerY = radarY - 32f
        roundedRect(shapes, bannerX, bannerY, bannerW, bannerH, 6f,
            if (attacking) Color(0.12f, 0.18f, 0.3f, 0.9f) else Color(0.25f, 0.12f, 0.14f, 0.9f))
        shapes.setColor(0.92f, 0.22f, 0.22f, 1f)
        shapes.triangle(bannerX + 12f, bannerY + 7f, bannerX + 22f, bannerY + 13f, bannerX + 22f, bannerY + 3f)
        shapes.triangle(bannerX + 22f, bannerY + 19f, bannerX + 32f, bannerY + 13f, bannerX + 32f, bannerY + 3f)
        shapes.triangle(bannerX + bannerW - 12f, bannerY + 7f, bannerX + bannerW - 22f, bannerY + 13f, bannerX + bannerW - 22f, bannerY + 3f)
        shapes.triangle(bannerX + bannerW - 22f, bannerY + 19f, bannerX + bannerW - 32f, bannerY + 13f, bannerX + bannerW - 32f, bannerY + 3f)

        shapes.end()
    }

    private fun drawHudText(w: Float, h: Float) {
        val barH = 44f
        val barY = h - barH - 14f
        val barW = 420f
        val barX = w / 2f - barW / 2f

        drawCentered("R+", boostRect.x + boostRect.width / 2f, boostRect.y + boostRect.height / 2f, 0.95f, Color.WHITE)

        drawCentered(homeTeam.short, barX + 24f, barY + barH / 2f, 0.72f, Color.WHITE)
        drawCentered(awayTeam.short, barX + barW - 24f, barY + barH / 2f, 0.72f, Color.WHITE)
        drawCentered("$playerScore - $opponentScore", barX + 210f, barY + barH / 2f, 1.45f, Color(0.08f, 0.1f, 0.15f, 1f))

        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)
        drawCentered(timeText, barX + barW + 58f, barY + barH / 2f, 1.15f, Color.WHITE)

        drawCentered("HARD KICK", btnAX, btnAY + 22f, 0.62f, Color(0.95f, 0.98f, 1f, 0.95f))
        drawCentered("A", btnAX, btnAY - 10f, 1.7f, Color(0.9f, 0.94f, 1f, 0.95f))

        drawCentered("LOW KICK", btnBX, btnBY + 18f, 0.58f, Color(0.95f, 0.98f, 1f, 0.95f))
        drawCentered("B", btnBX, btnBY - 9f, 1.45f, Color(0.9f, 0.94f, 1f, 0.95f))

        drawCentered("LOFTED KICK", btnCX, btnCY + 18f, 0.52f, Color(0.95f, 0.98f, 1f, 0.95f))
        drawCentered("C", btnCX, btnCY - 9f, 1.45f, Color(0.9f, 0.94f, 1f, 0.95f))

        val attacking = controlledEntity()?.let { it.x > centerX - 80f } ?: true
        val bannerY = 58f - 32f
        drawCentered(if (attacking) "ATTACKING" else "DEFENDING", w / 2f, bannerY + 13f, 0.85f, Color.WHITE)
    }

    // ==================== MAIN RENDER ====================

    override fun render(delta: Float) {
        recomputeField()
        if (!initialized) {
            Match3D.ensureInit()
            init3DInstances()
            setupEntities()
            resetPositions()
            initialized = true
        }
        update(delta)

        val w = viewport.worldWidth
        val h = viewport.worldHeight

        // ---- 3D camera follow ----
        worldTo3D(ballX, ballY, p3)
        val targetX = (p3.x * 0.55f).coerceIn(-22f, 22f)
        val targetZ = (p3.z * 0.25f).coerceIn(-10f, 10f)
        val smooth = min(1f, delta * 3.5f)
        camFollowX += (targetX - camFollowX) * smooth
        camFollowZ += (targetZ - camFollowZ) * smooth

        cam3d.position.set(camFollowX, 19f, 39f + camFollowZ)
        cam3d.lookAt(camFollowX * 0.9f, 1.8f, -4f + camFollowZ * 0.5f)
        cam3d.update()

        // ---- Clear + 3D ----
        Gdx.gl.glClearColor(0.03f, 0.05f, 0.10f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST)
        Gdx.gl.glDepthFunc(GL20.GL_LEQUAL)

        val mb = Match3D.modelBatch
        val env = Match3D.environment
        mb.begin(cam3d)

        mb.render(pitchInstance, env)
        mb.render(stadiumInstance, env)

        // Shadows before players
        for (e in entities) {
            val sh = e.shadowInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            sh.transform.setToTranslation(p3.x, 0.03f, p3.z)
            sh.calculateTransforms()
            mb.render(sh, env)
        }
        worldTo3D(ballX, ballY, p3)
        ballShadowInstance.transform.setToTranslation(p3.x, 0.025f, p3.z).scale(0.55f, 1f, 0.55f)
        ballShadowInstance.calculateTransforms()
        mb.render(ballShadowInstance, env)

        // Players
        for (e in entities) {
            val mi = e.modelInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            val angleDeg = MathUtils.atan2(e.faceX, -e.faceY) * MathUtils.radiansToDegrees
            mi.transform.setToTranslation(p3.x, 0.02f, p3.z)
            mi.transform.rotate(Vector3.Y, angleDeg)
            val swing = sin(e.animPhase) * 34f * e.moveBlend
            mi.getNode("leftLeg")?.rotation?.setFromAxis(Vector3.X, swing)
            mi.getNode("rightLeg")?.rotation?.setFromAxis(Vector3.X, -swing)
            mi.getNode("leftArm")?.rotation?.setFromAxis(Vector3.X, -swing * 0.8f)
            mi.getNode("rightArm")?.rotation?.setFromAxis(Vector3.X, swing * 0.8f)
            mi.calculateTransforms()
            mb.render(mi, env)
        }

        // Ball
        worldTo3D(ballX, ballY, p3)
        val ballHeight3D = 0.36f + ballZ * 0.012f
        ballInstance.transform.setToTranslation(p3.x, ballHeight3D, p3.z)
        ballInstance.calculateTransforms()
        mb.render(ballInstance, env)

        // Green marker above controlled player
        val ctrl = controlledEntity()
        if (ctrl != null && !gameOver) {
            worldTo3D(ctrl.x, ctrl.y, p3)
            pointerInstance.transform.setToTranslation(p3.x, 3.0f, p3.z)
            pointerInstance.calculateTransforms()
            mb.render(pointerInstance, env)
        }

        mb.end()
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)

        // ---- 2D HUD ----
        game.camera.update()
        val proj = game.camera.combined

        drawHudShapes(game.shapes, proj, w, h)

        game.batch.projectionMatrix = proj
        game.batch.begin()
        drawHudText(w, h)

        if (resetTimer > 0f) {
            drawCentered("GOAL!", w / 2f, h / 2f + 40f, 3.2f, Color(1f, 0.9f, 0.2f, 1f))
        }

        if (paused) {
            pauseResumeRect.set(w / 2f - 160f, h / 2f + 10f, 320f, 56f)
            pauseExitRect.set(w / 2f - 160f, h / 2f - 70f, 320f, 56f)
        }

        game.batch.end()

        if (paused) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.72f)
            game.shapes.rect(0f, 0f, w, h)
            roundedRect(game.shapes, pauseResumeRect.x, pauseResumeRect.y, pauseResumeRect.width, pauseResumeRect.height, 12f, Color(0.2f, 0.7f, 0.3f, 1f))
            roundedRect(game.shapes, pauseExitRect.x, pauseExitRect.y, pauseExitRect.width, pauseExitRect.height, 12f, Color(0.55f, 0.2f, 0.2f, 1f))
            game.shapes.end()

            game.batch.begin()
            drawCentered("PAUSED", w / 2f, h / 2f + 130f, 2.6f, Color.WHITE)
            drawCentered("RESUME", pauseResumeRect.x + pauseResumeRect.width / 2f, pauseResumeRect.y + pauseResumeRect.height / 2f, 1.3f, Color.WHITE)
            drawCentered("EXIT TO MENU", pauseExitRect.x + pauseExitRect.width / 2f, pauseExitRect.y + pauseExitRect.height / 2f, 1.2f, Color.WHITE)
            game.batch.end()
        }

        if (gameOver) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.78f)
            game.shapes.rect(0f, 0f, w, h)
            game.shapes.end()

            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(3.2f)
            val result = when {
                playerScore > opponentScore -> "YOU WIN!"
                playerScore < opponentScore -> "YOU LOSE"
                else -> "DRAW"
            }
            layout.setText(game.font, result)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 110f)
            game.font.data.setScale(2.2f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 30f)
            game.font.data.setScale(1.6f)
            layout.setText(game.font, "TAP TO CONTINUE")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f - 90f)
            game.batch.end()
        }
    }

    // ==================== HELPERS ====================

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

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        cam3d.viewportWidth = width.toFloat()
        cam3d.viewportHeight = height.toFloat()
        cam3d.update()
        recomputeField()
    }
    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
