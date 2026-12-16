package com.fire17.genie

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

                                                                                             
internal class Level {
    private var v = 0f
    fun sample(smoothing: Float): Float {
        val raw = VoiceService.level
        val k = smoothing.coerceIn(0.01f, 1f)
        v += (raw - v) * k
        return v
    }
}

   
                                                                                             
                                                                                                 
                                                                                         
   
class EdgeGlowView(ctx: Context, var th: Th) : View(ctx) {
    private val lv = Level()
    var reveal = 0f                                                         
    var master = 0f                              
    var listening = false
                                                                                           
    var fade = 1f
                                                                                                                         
    var conv = 0f
    private var builtConv = -1f
    private var builtDriftT = -1f
    private var baseRing = IntArray(0); private var baseStops: FloatArray? = null
    private var baseBloom = IntArray(0)
    private var bw = 0f; private var bh2 = 0f
                                                                           
    var t0 = SystemClock.uptimeMillis()
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bloom = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corner = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val rect = RectF()
    private val m = Matrix()
    private var sweep: SweepGradient? = null
    private var row = FloatArray(0)
    private var built = ""

    fun rebuild() { built = "" }

    private fun build(w: Float, h: Float) {
        val e = th.sec("edge")
        val cols = e.colors("colors", intArrayOf(0xFF6A5FC0.toInt(), 0xFF3D86E8.toInt(), 0xFFE0628C.toInt(), 0xFF6A5FC0.toInt()))
        val ring = if (cols.first() != cols.last()) cols + cols.first() else cols
                                                                                                               
        val stops = e.floats("stops", cols.size)
        if (stops != null && cols.first() == cols.last()) { baseRing = cols; baseStops = stops }
        else { baseRing = ring; baseStops = null }
        baseBloom = e.colors("bloomColors", cols)
        bw = w; bh2 = h; builtConv = -1f
        applyConv(e)
        glow.strokeWidth = e.dp("widthDp", 22f)
        val blur = e.dp("blurDp", 18f)
        glow.maskFilter = if (blur > 0.5f) BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) else null
        core.strokeWidth = max(1f, glow.strokeWidth * 0.18f)
        val bh = e.dp("bottomBloomDp", 150f)
        val d = e.sec("dots")
        val sp = d.dp("spacingDp", 4.5f)
        dots.strokeWidth = d.dp("radiusDp", 0.9f) * 2
        val n = (w / sp).toInt() + 1
        row = FloatArray(n * 2) { if (it % 2 == 0) (it / 2) * sp + sp / 2 else 0f }
        built = "${w}x$h"
    }

                                                                                   
    private fun sampleRing(cs: IntArray, u: Float): Int {
        val n = cs.size; val x = ((u % 1f) + 1f) % 1f * n
        val i = x.toInt() % n; val f = x - x.toInt()
        return blend(cs[i], cs[(i + 1) % n], f)
    }

    private fun sampleRow(cs: IntArray, u: Float): Int {
        if (cs.size == 1) return cs[0]
        val x = u.coerceIn(0f, 1f) * (cs.size - 1); val i = min(cs.size - 2, x.toInt())
        return blend(cs[i], cs[i + 1], x - i)
    }

    private fun blend(a: Int, b: Int, f: Float): Int = Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * f).toInt(), (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt())

                                                                                                           
    private fun applyConv(e: Th, now: Float = 0f) {
        val k = conv.coerceIn(0f, 1f)
                                                                                                                  
                                                                                                             
        val drift = e.floats("stopDrift", baseStops?.size ?: -1)
        val dt = if (drift != null) now else 0f
        if (k == builtConv && dt == builtDriftT) return
        builtConv = k; builtDriftT = dt
        val cv = e.sec("converge")
        val cr = cv.colors("colors", IntArray(0)); val cb = cv.colors("bloomColors", IntArray(0))
        val n = baseRing.size
        val ring = IntArray(n) { i ->
            if (k <= 0f || cr.isEmpty()) baseRing[i]
            else blend(baseRing[i], sampleRing(cr, baseStops?.get(i) ?: (i / (n - 1f))), k)
        }
        val st = baseStops
        val pos = if (drift != null && st != null) {
            val p = FloatArray(st.size) { i -> if (i == 0 || i == st.size - 1) st[i] else (st[i] + drift[i] * dt).coerceIn(0.0005f, 0.9995f) }
            for (i in 1 until p.size) if (p[i] < p[i - 1]) p[i] = p[i - 1]                    
            p
        } else st
        sweep = SweepGradient(bw / 2, bh2 / 2, ring, pos)
        glow.shader = sweep; core.shader = sweep
        val bl = IntArray(baseBloom.size) { i ->
            if (k <= 0f || cb.isEmpty()) baseBloom[i] else blend(baseBloom[i], sampleRow(cb, i / max(1f, baseBloom.size - 1f)), k)
        }
        val bh = e.dp("bottomBloomDp", 150f)
        bloom.shader = ComposeShader(
            LinearGradient(0f, 0f, bw, 0f, bl, null, Shader.TileMode.CLAMP),
            LinearGradient(0f, bh2, 0f, bh2 - bh, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP),
            PorterDuff.Mode.DST_IN,
        )
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        if (built != "${w}x$h") build(w, h)
        val e = th.sec("edge")
        applyConv(e, (SystemClock.uptimeMillis() - t0) / 1000f)
        val now = (SystemClock.uptimeMillis() - t0) / 1000f
        val lvl = if (listening) lv.sample(0.3f) else 0f
        val inten = if (listening) e.f("listeningIntensity", 1f) else e.f("idleIntensity", 0.6f)
        val breathMs = max(200f, e.f("breathMs", 1800f))
        val breath = if (listening) 1f + e.f("breathDepth", 0.22f) * sin(2 * PI.toFloat() * now * 1000f / breathMs) else 1f
        val a = (inten * breath * (1f + e.f("audioGain", 1.4f) * lvl) * master * fade).coerceIn(0f, 1f)
        if (a <= 0f) { if (isAttachedToWindow && master > 0f && fade > 0f) postInvalidateOnAnimation(); return }

        val sc = c.saveLayer(0f, 0f, w, h, null)
        m.setRotate(e.f("spinPerSec", 0.06f) * now * 360f, w / 2, h / 2)
        sweep?.setLocalMatrix(m)
        val inset = glow.strokeWidth * e.f("insetFrac", 0.15f)                                                 
        rect.set(inset, inset, w - inset, h - inset)
        val r = e.dp("cornerRadiusDp", 44f)
        glow.alpha = (255 * a).toInt()
        c.drawRoundRect(rect, r, r, glow)
        core.alpha = (255 * e.f("coreAlpha", 150f / 255f) * a).toInt().coerceIn(0, 255)
        c.drawRoundRect(rect, r, r, core)
        bloom.alpha = (255 * a * e.f("bloomStrength", 0.55f)).toInt().coerceIn(0, 255)
        c.drawRect(0f, h - e.dp("bottomBloomDp", 150f), w, h, bloom)
                                                                                                            
                                                                                                        
        val cs = e.j.optJSONArray("corners")
        if (cs != null) for (i in 0 until cs.length()) {
            val o = cs.optJSONObject(i) ?: continue
            val t = Th(o, th.density)
            val rx = t.dp("radiusXDp", 80f); val ry = t.dp("radiusYDp", 200f)
            if (rx <= 1f || ry <= 1f) continue
            val cx = if (t.s("side", "left") == "right") w else 0f
            val col = t.color("color", Color.MAGENTA).let { c0 ->
                val cc = e.sec("converge").j.optJSONArray("corners")?.optString(i)
                val tgt = try { if (cc.isNullOrEmpty()) null else Color.parseColor(cc) } catch (_: Throwable) { null }
                if (tgt != null && conv > 0f) blend(c0, tgt, conv.coerceIn(0f, 1f)) else c0
            }
            corner.shader = RadialGradient(0f, 0f, 1f, intArrayOf(col, (col and 0x00FFFFFF) or (0x60 shl 24), col and 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            corner.alpha = (255 * a * t.f("strength", 0.6f)).toInt().coerceIn(0, 255)
            c.save(); c.translate(cx, h); c.scale(rx, ry)
            c.drawCircle(0f, 0f, 1f, corner)
            c.restore()
        }

        val d = e.sec("dots")
        val dh = d.dp("heightDp", 120f)
        val sp = d.dp("spacingDp", 4.5f)
        val da = d.f("alpha", 0.32f) * a * (0.7f + lvl)
        if (da > 0.01f && row.isNotEmpty()) {
            var y = h - sp / 2; var i = 0
            while (y > h - dh) {
                val k = 1f - (h - y) / dh
                dots.alpha = (255 * da * k * k).toInt().coerceIn(0, 255)
                c.save(); c.translate(if (i % 2 == 0) 0f else sp / 2, y); c.drawPoints(row, dots); c.restore()
                y -= sp; i++
            }
        }

                                                                                             
        val head = e.f("sweepHeadFrac", 0.25f).coerceIn(0.02f, 1f)
        val s = reveal * (1f + head)
        val top = e.f("topFade", 0.18f)
        val stops = 10
        val colors = IntArray(stops + 1); val pos = FloatArray(stops + 1)
        for (k in 0..stops) {
            val u = k / stops.toFloat()                                        
            val vis = ((s - u) / head).coerceIn(0f, 1f) * (1f + (top - 1f) * u)
            pos[stops - k] = 1f - u
            colors[stops - k] = Color.argb((255 * vis).toInt().coerceIn(0, 255), 0, 0, 0)
        }
        mask.shader = LinearGradient(0f, 0f, 0f, h, colors, pos, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, mask)
        c.restoreToCount(sc)
        if (isAttachedToWindow && master > 0f && fade > 0f) postInvalidateOnAnimation()
    }
}

                                                                                        
class IconView(ctx: Context, kind: String, var tint: Int) : View(ctx) {
                                                                          
    var kind: String = kind
                                                             
    var discR = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    var disc: Int = Color.TRANSPARENT
        set(v) { field = v; invalidate() }
    private val dp = ctx.resources.displayMetrics.density
    private val iconDp = try { GenieTheme.get(ctx).sec("pill").f("iconDp", 22f) } catch (_: Throwable) { 22f }
                                                                                  
    private val plusScale = try { GenieTheme.get(ctx).sec("pill").f("plusScale", 1f) } catch (_: Throwable) { 1f }

       
                                                                                                   
                                                                                                       
                                                                                                  
                                                                                                 
       
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (kind != "plus") return
        val t = try { GenieTheme.get(context) } catch (_: Throwable) { return }
        val row = parent as? android.view.ViewGroup ?: return
        val pl = t.sec("pill")
        GenieTheme.dir(pl.s("layoutDirection", ""))?.let { row.layoutDirection = it }
                                                                                                        
        if (pl.s("labelAlign", "") == "start") for (i in 0 until row.childCount)
            (row.getChildAt(i) as? android.widget.TextView)?.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        val col = row.parent as? View ?: return
        GenieTheme.dir(t.sec("chip").s("layoutDirection", ""))?.let { col.layoutDirection = it }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2
        if (Color.alpha(disc) > 0) {
            p.style = Paint.Style.FILL; p.color = disc
            c.drawCircle(cx, cy, if (discR > 0f) min(discR, min(w, h) / 2) else min(w, h) / 2, p)
        }
        p.style = Paint.Style.STROKE; p.color = tint; p.strokeWidth = 2f * dp
        val u = iconDp / 2f * dp                                      
        when (kind) {
            "plus" -> { val k = u * plusScale; c.drawLine(cx - k, cy, cx + k, cy, p); c.drawLine(cx, cy - k, cx, cy + k, p) }
            "close" -> { val k = u * 0.8f; c.drawLine(cx - k, cy - k, cx + k, cy + k, p); c.drawLine(cx + k, cy - k, cx - k, cy + k, p) }
            "mic" -> {
                                                                                                          
                val bw = u * 0.36f; val top = cy - u * 0.97f; val bot = cy + u * 0.48f
                c.drawRoundRect(cx - bw, top, cx + bw, bot, bw, bw, p)
                path.reset(); path.addArc(cx - u * 0.66f, cy - u * 0.3f, cx + u * 0.66f, cy + u * 0.62f, 0f, 180f); c.drawPath(path, p)
                c.drawLine(cx, cy + u * 0.62f, cx, cy + u * 0.92f, p)
            }
            "wave" -> {
                                                                    
                val hs = floatArrayOf(0.5f, 0.92f, 0.22f)
                val xs = floatArrayOf(-0.68f, 0f, 0.62f)
                for (i in 0..2) { val x = cx + xs[i] * u; c.drawLine(x, cy - u * hs[i], x, cy + u * hs[i], p) }
            }
            "spin" -> {
                                                                                                               
                val sp = try { GenieTheme.get(context).sec("listening").sec("spinner") } catch (_: Throwable) { null }
                val rr = (sp?.dp("sizeDp", 20f) ?: 20f * dp) / 2
                p.color = sp?.color("color", 0xFF9A9AA0.toInt()) ?: 0xFF9A9AA0.toInt()
                p.strokeWidth = sp?.dp("strokeDp", 2f) ?: 2f * dp
                val t = (SystemClock.uptimeMillis() % 100000L) / 1000f
                val start = (t * (sp?.f("revPerSec", 1.2f) ?: 1.2f) * 360f) % 360f
                c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, start, sp?.f("sweepDeg", 90f) ?: 90f, false, p)
                if (isAttachedToWindow && visibility == VISIBLE) postInvalidateOnAnimation()
            }
            "screen" -> {
                c.drawRoundRect(cx - u, cy - u * 0.75f, cx + u, cy + u * 0.75f, 4 * dp, 4 * dp, p)
                c.drawLine(cx, cy + u * 0.35f, cx, cy - u * 0.3f, p)
                c.drawLine(cx - u * 0.3f, cy, cx, cy - u * 0.3f, p); c.drawLine(cx + u * 0.3f, cy, cx, cy - u * 0.3f, p)
            }
        }
    }
}

                                                                                         
class WaveView(ctx: Context, var th: Th) : View(ctx) {
                                                                                                   
    var centred = false
                                                                                          
    var frozen = false
    private val lv = Level()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val t0 = SystemClock.uptimeMillis()
    private var hist = FloatArray(64)
    private var head = 0
    private val per = FloatArray(64)                                                  
    private var lastT = 0L
    private var built = -1f

    override fun onDraw(c: Canvas) {
        val wv = th.sec("wave")
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0) return
        if (built != w) {
            p.shader = LinearGradient(0f, 0f, w, 0f, wv.colors("colors", intArrayOf(0xFF8A8FD8.toInt(), 0xFF3FC6D9.toInt())), null, Shader.TileMode.CLAMP)
            built = w
        }
        val bars = wv.i("bars", 24).coerceIn(4, 64)
                                                                                                                     
                                                                                                                     
                                                                                                      
        val ripple = wv.j.has("attackMs") || wv.j.has("lagMs")
        if (frozen) { lastT = 0L } 
        val lvl = if (ripple) (VoiceService.level * wv.f("gain", 5f)).coerceIn(0f, 1f)
            else (lv.sample(wv.f("smoothing", 0.35f)) * wv.f("gain", 5f)).coerceIn(0f, 1f)
        hist[head] = lvl; head = (head + 1) % hist.size
        val tNow = SystemClock.uptimeMillis()
        val dt = if (lastT == 0L) 1f / 60 else ((tNow - lastT) / 1000f).coerceIn(0f, 0.1f)
        lastT = tNow
        if (ripple && !frozen) {
            val c = (bars - 1) / 2f
            val att = wv.f("attackMs", 25f); val dec = wv.f("decayMs", 160f); val lag = wv.f("lagMs", 45f)
            for (i in 0 until bars) {
                val tau = ((if (lvl > per[i]) att else dec) + lag * abs(i - c)) / 1000f
                per[i] += (lvl - per[i]) * (1f - kotlin.math.exp(-dt / max(1e-3f, tau)))
            }
        }
        p.strokeWidth = wv.dp("barWidthDp", 3f)
        val mn = wv.dp("minDp", 3f); val mx = min(h, wv.dp("maxDp", 26f))
        val now = (SystemClock.uptimeMillis() - t0) / 1000f
        val pitch = wv.dp("pitchDp", 0f)
        val step = if (pitch > 0f) pitch else w / bars
                                                                                                         
        val mid = if (centred) ((parent as? View)?.width ?: width) / 2f - left else w / 2
        val x0 = if (pitch > 0f) mid - step * bars / 2 else 0f
        val env = wv.floats("envelope", bars)
        val jit = if (ripple) wv.f("jitter", 0f).coerceIn(0f, 1f) else 0.45f
        for (i in 0 until bars) {
            val v = if (ripple) per[i] else hist[(head - 1 - (bars - 1 - i) + hist.size * 4) % hist.size]
            val jitter = 0.5f + 0.5f * sin(now * 7f + i * 0.9f)
            val e = env?.get(i) ?: 1f
            val bh = mn + (mx - mn) * v * e * (1f - jit + jit * jitter)
            val x = x0 + step * i + step / 2
            c.drawLine(x, h / 2 - bh / 2, x, h / 2 + bh / 2, p)
        }
        if (isAttachedToWindow && visibility == VISIBLE) postInvalidateOnAnimation()
    }
}

   
                                                                                                
                                                                             
   
class BlobView(ctx: Context, var th: Th) : View(ctx) {
    private val lv = Level()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t0 = SystemClock.uptimeMillis()
    private val rect = RectF()
    private val shader: Any? = if (Build.VERSION.SDK_INT >= 33) try { RuntimeShader(AGSL) } catch (_: Throwable) { null } else null

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val b = th.sec("blob")
        val cols = b.colors("colors", intArrayOf(0xFF1A5BFF.toInt(), 0xFF3E8BFF.toInt(), 0xFF9CC8FF.toInt(), 0xFF0B2A8C.toInt()))
        val now = (SystemClock.uptimeMillis() - t0) / 1000f * b.f("speed", 1f)
        val lvl = (lv.sample(0.3f) * b.f("audioGain", 4f)).coerceIn(0f, 1f)
        rect.set(0f, 0f, w, h)
        if (Build.VERSION.SDK_INT >= 33 && shader is RuntimeShader) {
            shader.setFloatUniform("res", w, h)
            shader.setFloatUniform("t", now)
            shader.setFloatUniform("lvl", lvl)
            for (i in 0..3) {
                val k = cols[i % cols.size]
                shader.setFloatUniform("c$i", Color.red(k) / 255f, Color.green(k) / 255f, Color.blue(k) / 255f, 1f)
            }
            p.shader = shader
            c.drawRect(rect, p)
        } else {
            p.shader = null; p.color = 0xFF141418.toInt()
            c.drawRoundRect(rect, h / 2, h / 2, p)
            val rr = max(1f, w * (0.45f + 0.25f * lvl + 0.04f * sin(now * 2f)))
            p.shader = RadialGradient(w / 2, h * 1.05f, rr, intArrayOf(cols[2 % cols.size], cols[0], Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.save(); val clip = Path().apply { addRoundRect(rect, h / 2, h / 2, Path.Direction.CW) }; c.clipPath(clip)
            c.drawRect(rect, p); c.restore()
        }
        if (isAttachedToWindow && visibility == VISIBLE) postInvalidateOnAnimation()
    }

    companion object {
        private const val AGSL = """
uniform float2 res; uniform float t; uniform float lvl;
uniform float4 c0; uniform float4 c1; uniform float4 c2; uniform float4 c3;
half4 main(float2 p) {
  float2 uv = p / res;
  float r = res.y * 0.5;
  float2 q = p - res * 0.5;
  float2 d = abs(q) - float2(res.x * 0.5 - r, 0.0);
  float sd = length(max(d, 0.0)) - r;
  float m = 1.0 - smoothstep(-1.5, 0.5, sd);
  float w = sin(uv.x * 6.2831 + t * 1.3) * 0.07 + sin(uv.x * 12.566 - t * 2.1) * 0.05 * (1.0 + lvl * 3.0)
          + sin(uv.x * 3.14 + t * 0.7) * 0.04;
  float h = 0.62 - lvl * 0.28 + w;
  float body = smoothstep(h - 0.22, h + 0.18, uv.y);
  float dy = (uv.y - h) * 8.0;
  float rim = exp(-dy * dy) * (0.55 + 0.45 * sin(uv.x * 9.0 - t * 1.7));
  float3 base = mix(c3.rgb, c0.rgb, body);
  float3 col = mix(base, c1.rgb, body * 0.55) + c2.rgb * rim * (0.6 + lvl);
  float3 dark = float3(0.075, 0.075, 0.09);
  col = mix(dark, col, clamp(body + rim * 0.8, 0.0, 1.0));
  return half4(half3(col * m), half(m));
}
"""
    }
}

   
                                                                                                                     
                                                                   
   
class AiIconView(ctx: Context, private val kind: String) : View(ctx) {
    private val spark = Path()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val dp = ctx.resources.displayMetrics.density

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val cx = w / 2f; val cy = h / 2f; val r = min(w, h) * 0.27f
        spark.reset()
        spark.moveTo(cx, cy - r)
        spark.quadTo(cx, cy, cx + r, cy); spark.quadTo(cx, cy, cx, cy + r)
        spark.quadTo(cx, cy, cx - r, cy); spark.quadTo(cx, cy, cx, cy - r)
        spark.close()
        if (kind == "gemini") p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(0xFF4796E3.toInt(), 0xFF9177C7.toInt(), 0xFFCA6673.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * 0.27f
        when (kind) {
            "gemini" -> { p.style = Paint.Style.FILL; c.drawPath(spark, p) }
            "chatgpt" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f * dp; p.color = 0xFFECECF2.toInt()
                val o = RectF(cx - r * 0.42f, cy - r, cx + r * 0.42f, cy + r * 0.15f)
                for (i in 0 until 6) { c.save(); c.rotate(i * 60f, cx, cy); c.drawRoundRect(o, r * 0.42f, r * 0.42f, p); c.restore() }
            }
            "claude" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.6f * dp; p.color = 0xFFD97757.toInt()
                for (i in 0 until 12) {
                    val a = i * PI.toFloat() / 6f; val ro = if (i % 2 == 0) r else r * 0.78f
                    c.drawLine(cx + kotlin.math.cos(a) * r * 0.18f, cy + sin(a) * r * 0.18f, cx + kotlin.math.cos(a) * ro, cy + sin(a) * ro, p)
                }
            }
        }
    }
}
