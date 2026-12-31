package com.example.smashcity

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class Building(val x: Float, val y: Float, val w: Float, val h: Float, val color: Int) {
    var alive = true
}

class Chunk(var x: Float, var y: Float, var vx: Float, var vy: Float,
            val size: Float, val color: Int, var life: Float)

class GameView(context: Context) : SurfaceView(context), Runnable, SurfaceHolder.Callback {

    private var thread: Thread? = null
    @Volatile private var running = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val worldW = 3000f
    private val worldH = 3000f

    private var carX = 1500f
    private var carY = 1500f
    private var carAngle = 0f
    private var speed = 0f

    private val buildings = ArrayList<Building>()
    private val chunks = ArrayList<Chunk>()
    private var score = 0
    private var shake = 0f

    private var joyActive = false
    private var joyBaseX = 0f
    private var joyBaseY = 0f
    private var joyX = 0f
    private var joyY = 0f
    private var joyId = -1
    private var braking = false
    private var brakeId = -1

    init {
        holder.addCallback(this)
        makeCity()
    }

    private fun makeCity() {
        buildings.clear()
        val colors = intArrayOf(
            Color.parseColor("#ff2e97"), Color.parseColor("#00f5d4"),
            Color.parseColor("#9b5de5"), Color.parseColor("#fee440"),
            Color.parseColor("#f15bb5")
        )
        val block = 300f
        var gx = 0
        while (gx * block < worldW) {
            var gy = 0
            while (gy * block < worldH) {
                val cx = gx * block + 40f
                val cy = gy * block + 40f
                val nearStart = abs(cx - 1500f) < 260f && abs(cy - 1500f) < 260f
                if (!nearStart && Random.nextFloat() < 0.7f) {
                    val w = Random.nextInt(100, 200).toFloat()
                    val h = Random.nextInt(100, 200).toFloat()
                    buildings.add(Building(cx, cy, w, h, colors[Random.nextInt(colors.size)]))
                }
                gy++
            }
            gx++
        }
    }

    private fun explode(b: Building, hitSpeed: Float) {
        b.alive = false
        score += 100
        shake = 24f
        val step = 22f
        var px = b.x
        while (px < b.x + b.w) {
            var py = b.y
            while (py < b.y + b.h) {
                val dx = (px + step / 2) - carX
                val dy = (py + step / 2) - carY
                val d = max(hypot(dx, dy), 1f)
                val power = 6f + abs(hitSpeed) * 0.9f
                chunks.add(Chunk(
                    px, py,
                    dx / d * power * Random.nextFloat() + (Random.nextFloat() - 0.5f) * 6f,
                    dy / d * power * Random.nextFloat() + (Random.nextFloat() - 0.5f) * 6f,
                    step * (0.5f + Random.nextFloat() * 0.6f),
                    b.color,
                    3f + Random.nextFloat() * 3f
                ))
                py += step
            }
            px += step
        }
        if (chunks.size > 900) {
            chunks.subList(0, chunks.size - 900).clear()
        }
    }

    private fun update(dt: Float) {
        // steering and driving from the joystick
        if (joyActive) {
            val dx = joyX - joyBaseX
            val dy = joyY - joyBaseY
            val dist = hypot(dx, dy)
            if (dist > 20f) {
                val target = atan2(dy, dx)
                var diff = target - carAngle
                while (diff > Math.PI) diff -= (2 * Math.PI).toFloat()
                while (diff < -Math.PI) diff += (2 * Math.PI).toFloat()
                carAngle += diff * min(1f, 5f * dt)
                val push = min(dist / 120f, 1f)
                speed += push * 520f * dt
            }
        }
        if (braking) speed *= (1f - 4f * dt) else speed *= (1f - 0.8f * dt)
        speed = max(-150f, min(speed, 520f))

        val oldX = carX
        val oldY = carY
        carX += cos(carAngle) * speed * dt
        carY += sin(carAngle) * speed * dt
        carX = max(20f, min(worldW - 20f, carX))
        carY = max(20f, min(worldH - 20f, carY))

        // car hits buildings
        for (b in buildings) {
            if (!b.alive) continue
            if (carX > b.x - 14f && carX < b.x + b.w + 14f &&
                carY > b.y - 14f && carY < b.y + b.h + 14f) {
                if (abs(speed) > 220f) {
                    explode(b, speed)
                    speed *= 0.65f
                } else {
                    carX = oldX
                    carY = oldY
                    speed = -speed * 0.3f
                }
            }
        }

        // chunk physics
        val it = chunks.iterator()
        while (it.hasNext()) {
            val c = it.next()
            c.x += c.vx * dt * 60f
            c.y += c.vy * dt * 60f
            c.vx *= (1f - 1.6f * dt)
            c.vy *= (1f - 1.6f * dt)
            c.life -= dt
            if (c.life <= 0f) { it.remove(); continue }
            val d = hypot(c.x - carX, c.y - carY)
            if (d < 26f) {
                val nx = (c.x - carX) / max(d, 1f)
                val ny = (c.y - carY) / max(d, 1f)
                c.vx += nx * 4f
                c.vy += ny * 4f
                speed *= (1f - 0.4f * dt)
            }
        }
        if (shake > 0f) shake = max(0f, shake - 60f * dt)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawColor(Color.parseColor("#0a0b16"))
        val sw = canvas.width.toFloat()
        val sh = canvas.height.toFloat()
        val camX = carX - sw / 2 + (Random.nextFloat() - 0.5f) * shake
        val camY = carY - sh / 2 + (Random.nextFloat() - 0.5f) * shake

        canvas.save()
        canvas.translate(-camX, -camY)

        // road grid
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.parseColor("#1c2040")
        var gx = 0f
        while (gx <= worldW) { canvas.drawLine(gx, 0f, gx, worldH, paint); gx += 300f }
        var gy = 0f
        while (gy <= worldH) { canvas.drawLine(0f, gy, worldW, gy, paint); gy += 300f }

        // buildings with neon edge
        for (b in buildings) {
            if (!b.alive) continue
            if (b.x + b.w < camX || b.x > camX + sw || b.y + b.h < camY || b.y > camY + sh) continue
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#14172b")
            canvas.drawRect(b.x, b.y, b.x + b.w, b.y + b.h, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = b.color
            canvas.drawRect(b.x, b.y, b.x + b.w, b.y + b.h, paint)
        }

        // chunks
        paint.style = Paint.Style.FILL
        for (c in chunks) {
            paint.color = c.color
            paint.alpha = (min(c.life, 1f) * 255).toInt()
            canvas.drawRect(c.x, c.y, c.x + c.size, c.y + c.size, paint)
        }
        paint.alpha = 255

        // car
        canvas.save()
        canvas.rotate(Math.toDegrees(carAngle.toDouble()).toFloat(), carX, carY)
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#00f5d4")
        canvas.drawRect(carX - 26f, carY - 13f, carX + 26f, carY + 13f, paint)
        paint.color = Color.WHITE
        canvas.drawRect(carX + 6f, carY - 9f, carX + 18f, carY + 9f, paint)
        canvas.restore()

        canvas.restore()

        // joystick
        if (joyActive) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.parseColor("#00f5d4")
            canvas.drawCircle(joyBaseX, joyBaseY, 110f, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(joyX, joyY, 44f, paint)
        }

        // brake button
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        paint.color = if (braking) Color.parseColor("#ff2e97") else Color.parseColor("#8a2b5e")
        canvas.drawCircle(sw - 150f, sh - 150f, 90f, paint)
        paint.style = Paint.Style.FILL
        paint.textSize = 36f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("BRAKE", sw - 150f, sh - 138f, paint)

        // score
        paint.color = Color.WHITE
        paint.textSize = 44f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Score " + score, 40f, 70f, paint)
    }

    override fun run() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = min((now - last) / 1_000_000_000f, 0.05f)
            last = now
            if (holder.surface.isValid) {
                update(dt)
                val canvas = holder.lockCanvas()
                if (canvas != null) {
                    draw(canvas)
                    holder.unlockCanvasAndPost(canvas)
                }
            }
            Thread.sleep(8)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val action = e.actionMasked
        val idx = e.actionIndex
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(idx)
                val y = e.getY(idx)
                if (x > width / 2f) {
                    braking = true
                    brakeId = e.getPointerId(idx)
                } else {
                    joyActive = true
                    joyId = e.getPointerId(idx)
                    joyBaseX = x; joyBaseY = y
                    joyX = x; joyY = y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    if (e.getPointerId(i) == joyId) {
                        joyX = e.getX(i); joyY = e.getY(i)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP,
            MotionEvent.ACTION_CANCEL -> {
                val id = e.getPointerId(idx)
                if (id == joyId) { joyActive = false; joyId = -1 }
                if (id == brakeId) { braking = false; brakeId = -1 }
            }
        }
        return true
    }

    fun resume() {
        running = true
        thread = Thread(this)
        thread?.start()
    }

    fun pause() {
        running = false
        thread?.join()
    }

    override fun surfaceCreated(h: SurfaceHolder) {}
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
    override fun surfaceDestroyed(h: SurfaceHolder) {}
}
