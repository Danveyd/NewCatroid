package org.catrobat.catroid.ui.design

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object NcM3ProgressRenderer {

    private const val STEP_DURATION_MS = 650f
    private const val MORPH_DURATION_MS = 450f
    private const val STEP_DEG = 90f
    private const val BURST_DEG = 65f
    private const val SCALE_PEAK = 1.08f
    private const val SAMPLE_POINTS = 96

    // Официальные 7 фигур из loading-indicator.tsx (viewBox ~41x41, центр 20.5, 20.5)
    private val SHAPES_PATH_D = arrayOf(
        "M18.7391 4.11062C19.444 2.99092 21.0976 2.99092 21.8025 4.11062L23.4922 6.79458C23.9556 7.53071 24.8905 7.83 25.7046 7.50282L28.6729 6.30995C29.9112 5.8123 31.249 6.76988 31.1512 8.08395L30.9169 11.2338C30.8527 12.0977 31.4305 12.8813 32.2843 13.088L35.3973 13.8419C36.696 14.1564 37.207 15.7058 36.344 16.7123L34.2752 19.1249C33.7078 19.7866 33.7078 20.7551 34.2752 21.4168L36.344 23.8294C37.207 24.8359 36.696 26.3853 35.3973 26.6998L32.2843 27.4537C31.4305 27.6604 30.8527 28.444 30.9169 29.3079L31.1512 32.4577C31.249 33.7718 29.9112 34.7294 28.6729 34.2317L25.7046 33.0389C24.8905 32.7117 23.9556 33.011 23.4922 33.7471L21.8025 36.4311C21.0976 37.5508 19.444 37.5508 18.7391 36.4311L17.0495 33.7471C16.586 33.011 15.6511 32.7117 14.837 33.0389L11.8688 34.2317C10.6305 34.7294 9.2927 33.7718 9.39043 32.4577L9.62471 29.3079C9.68896 28.444 9.11116 27.6604 8.25734 27.4537L5.14431 26.6998C3.84561 26.3853 3.33463 24.8359 4.19767 23.8294L6.26642 21.4168C6.83382 20.7551 6.83382 19.7866 6.26642 19.1249L4.19767 16.7123C3.33463 15.7058 3.84561 14.1564 5.14431 13.8419L8.25734 13.088C9.11116 12.8813 9.68896 12.0977 9.62471 11.2338L9.39043 8.08395C9.2927 6.76988 10.6305 5.8123 11.8688 6.30994L14.837 7.50282C15.6511 7.83 16.586 7.53071 17.0495 6.79458L18.7391 4.11062Z",
        "M17.3091 5.60364C17.4924 5.45402 17.584 5.3792 17.6677 5.31605C19.6389 3.828 22.3611 3.828 24.3323 5.31605C24.416 5.3792 24.5076 5.45402 24.6909 5.60364C24.7727 5.67043 24.8136 5.70383 24.8541 5.73562C25.7818 6.46447 26.9191 6.8775 28.0993 6.9141C28.1508 6.9157 28.2037 6.91635 28.3094 6.91767C28.5462 6.9206 28.6646 6.92207 28.7694 6.92735C31.2381 7.05163 33.3234 8.79744 33.8747 11.2015C33.8982 11.3036 33.9202 11.4197 33.9642 11.6518C33.9838 11.7555 33.9937 11.8073 34.0042 11.8576C34.2452 13.0109 34.8504 14.0567 35.7309 14.8416C35.7693 14.8759 35.8094 14.9103 35.8895 14.9791C36.069 15.133 36.1588 15.2103 36.2357 15.2815C38.0467 16.96 38.5194 19.6347 37.393 21.83C37.3451 21.9231 37.2872 22.0262 37.1714 22.2323C37.1196 22.3243 37.0938 22.3703 37.0694 22.4155C36.5111 23.4536 36.3009 24.6429 36.4697 25.8088C36.4771 25.8597 36.4856 25.9118 36.5027 26.0158C36.5409 26.249 36.56 26.3656 36.573 26.4695C36.879 28.9168 35.5179 31.2689 33.2407 32.2281C33.1441 32.2688 33.0333 32.3106 32.8118 32.3942C32.7129 32.4315 32.6635 32.4501 32.6156 32.4692C31.5192 32.9063 30.592 33.6826 29.9701 34.684C29.943 34.7277 29.916 34.7731 29.862 34.8638C29.741 35.0669 29.6806 35.1685 29.6236 35.2564C28.2814 37.3273 25.7233 38.2563 23.3609 37.5306C23.2606 37.4998 23.1489 37.4608 22.9253 37.3828C22.8256 37.3479 22.7757 37.3305 22.7268 37.3144C21.6052 36.9461 20.3948 36.9461 19.2732 37.3144C19.2243 37.3305 19.1744 37.3479 19.0747 37.3828C18.8511 37.4608 18.7394 37.4998 18.6391 37.5306C16.2767 38.2563 13.7186 37.3273 12.3764 35.2564C12.3194 35.1685 12.259 35.0669 12.138 34.8638C12.084 34.7731 12.057 34.7277 12.0299 34.684C11.408 33.6826 10.4808 32.9063 9.38436 32.4692C9.33654 32.4501 9.28709 32.4315 9.18821 32.3942C8.96669 32.3106 8.85593 32.2688 8.75928 32.2281C6.48205 31.2689 5.12097 28.9168 5.42698 26.4695C5.43997 26.3656 5.45908 26.249 5.4973 26.0158C5.51436 25.9118 5.52289 25.8597 5.53026 25.8088C5.69906 24.6429 5.48889 23.4536 4.93056 22.4155C4.90621 22.3703 4.88035 22.3244 4.82863 22.2323C4.71278 22.0262 4.65485 21.9231 4.60704 21.83C3.48057 19.6347 3.95327 16.96 5.76433 15.2815C5.8412 15.2103 5.93096 15.1332 6.11047 14.9791C6.19061 14.9103 6.23068 14.8759 6.26908 14.8416C7.14958 14.0567 7.75476 13.0109 7.99583 11.8576C8.00635 11.8073 8.01617 11.7555 8.03582 11.6518C8.07984 11.4197 8.10185 11.3036 8.12525 11.2015C8.67662 8.79744 10.7619 7.05163 13.2306 6.92735C13.3354 6.92207 13.4538 6.9206 13.6906 6.91767C13.7963 6.91635 13.8492 6.9157 13.9007 6.9141C15.0809 6.8775 16.2182 6.46447 17.1459 5.73562C17.1864 5.70383 17.2273 5.67043 17.3091 5.60364Z",
        "M15.6481 6.93735C17.3067 5.72903 18.136 5.12486 19.022 4.82514C20.3035 4.39162 21.6965 4.39162 22.978 4.82514C23.864 5.12486 24.6933 5.72903 26.3519 6.93735L29.9794 9.58012L33.6049 12.0564C35.3249 13.2312 36.1849 13.8185 36.7598 14.5573C37.5914 15.6258 38.0282 16.9391 37.9986 18.2824C37.9781 19.211 37.6363 20.1817 36.9526 22.1232L35.529 26.1657L34.215 30.308C33.5983 32.2519 33.29 33.2239 32.7509 33.98C31.9712 35.0736 30.838 35.878 29.5341 36.2634C28.6327 36.5299 27.5936 36.5144 25.5154 36.4835L21 36.4162L16.4846 36.4835C14.4064 36.5144 13.3673 36.5299 12.4659 36.2634C11.162 35.878 10.0288 35.0736 9.24909 33.98C8.71002 33.2239 8.40169 32.2519 7.78503 30.308L6.47101 26.1657L5.04741 22.1232C4.36372 20.1817 4.02187 19.211 4.00141 18.2824C3.97182 16.9391 4.40855 15.6258 5.24017 14.5573C5.8151 13.8185 6.67508 13.2312 8.39505 12.0564L12.0206 9.58012L15.6481 6.93735Z",
        "M14.5086 10.9137C18.8102 6.61209 25.7846 6.61209 30.0863 10.9137C34.3879 15.2154 34.3879 22.1898 30.0863 26.4914L26.4914 30.0863C22.1898 34.3879 15.2154 34.3879 10.9137 30.0863C6.61209 25.7846 6.61209 18.8102 10.9137 14.5086L14.5086 10.9137Z",
        "M28.346 9.50156C29.2493 9.56294 29.7009 9.59363 30.0659 9.75327C30.5941 9.98426 31.0157 10.4059 31.2467 10.9341C31.4064 11.2991 31.4371 11.7507 31.4984 12.654L31.6385 14.7152C31.6633 15.0805 31.6758 15.2631 31.7155 15.4376C31.7728 15.6897 31.8725 15.9303 32.0102 16.1492C32.1055 16.3006 32.2259 16.4385 32.4666 16.7144L33.8251 18.2709C34.4203 18.953 34.718 19.294 34.8632 19.665C35.0734 20.2019 35.0734 20.7982 34.8632 21.335C34.718 21.706 34.4203 22.047 33.8251 22.7291L32.4666 24.2856C32.2259 24.5615 32.1055 24.6994 32.0102 24.8509C31.8725 25.0697 31.7728 25.3103 31.7155 25.5624C31.6758 25.7369 31.6633 25.9196 31.6385 26.2849L31.4984 28.3461C31.4371 29.2493 31.4064 29.7009 31.2467 30.0659C31.0157 30.5941 30.5941 31.0158 30.0659 31.2468C29.7009 31.4064 29.2493 31.4371 28.346 31.4985L26.2848 31.6385C25.9195 31.6634 25.7369 31.6758 25.5624 31.7155C25.3103 31.7729 25.0697 31.8725 24.8509 32.0102C24.6994 32.1055 24.5615 32.2259 24.2856 32.4667L22.7291 33.8251C22.047 34.4204 21.706 34.718 21.335 34.8632C20.7981 35.0734 20.2018 35.0734 19.665 34.8632C19.294 34.718 18.953 34.4204 18.2709 33.8251L16.7144 32.4667C16.4385 32.2259 16.3006 32.1055 16.1491 32.0102C15.9303 31.8725 15.6897 31.7729 15.4376 31.7155C15.2631 31.6758 15.0804 31.6634 14.7151 31.6385L12.6539 31.4985C11.7507 31.4371 11.2991 31.4064 10.9341 31.2468C10.4059 31.0158 9.98423 30.5941 9.75324 30.0659C9.5936 29.7009 9.56291 29.2493 9.50153 28.3461L9.36146 26.2849C9.33664 25.9196 9.32422 25.7369 9.28451 25.5624C9.22713 25.3103 9.12748 25.0697 8.98978 24.8509C8.89448 24.6994 8.7741 24.5615 8.53335 24.2856L7.17491 22.7291C6.57963 22.047 6.28199 21.706 6.13676 21.335C5.92662 20.7982 5.92662 20.2019 6.13676 19.665C6.28199 19.294 6.57963 18.953 7.17491 18.2709L8.53335 16.7144C8.7741 16.4385 8.89448 16.3006 8.98978 16.1492C9.12748 15.9303 9.22713 15.6897 9.28451 15.4376C9.32422 15.2631 9.33664 15.0805 9.36146 14.7152L9.50153 12.654C9.56291 11.7507 9.5936 11.2991 9.75324 10.9341C9.98423 10.4059 10.4059 9.98426 10.9341 9.75327C11.2991 9.59363 11.7507 9.56294 12.6539 9.50156L14.7151 9.36149C15.0804 9.33667 15.2631 9.32425 15.4376 9.28454C15.6897 9.22716 15.9303 9.12751 16.1491 8.98981C16.3006 8.89451 16.4385 8.77413 16.7144 8.53338L18.2709 7.17494C18.953 6.57966 19.294 6.28203 19.665 6.13679C20.2018 5.92665 20.7981 5.92665 21.335 6.13679C21.706 6.28203 22.047 6.57966 22.7291 7.17494L24.2856 8.53338C24.5615 8.77413 24.6994 8.89451 24.8509 8.98981C25.0697 9.12751 25.3103 9.22716 25.5624 9.28454C25.7369 9.32425 25.9195 9.33667 26.2849 9.36149L28.346 9.50156Z",
        "M24.1438 6.89154C30.158 4.27946 36.2622 10.3837 33.6501 16.3979L33.2183 17.3923C32.4208 19.2285 32.4208 21.3132 33.2183 23.1494L33.6501 24.1438C36.2622 30.158 30.158 36.2622 24.1438 33.6501L23.1494 33.2183C21.3132 32.4208 19.2285 32.4208 17.3923 33.2183L16.3979 33.6501C10.3836 36.2622 4.27945 30.158 6.89153 24.1438L7.3234 23.1494C8.12088 21.3132 8.12088 19.2285 7.3234 17.3923L6.89152 16.3979C4.27945 10.3837 10.3836 4.27947 16.3979 6.89154L17.3923 7.32342C19.2285 8.1209 21.3132 8.1209 23.1494 7.32341L24.1438 6.89154Z",
        "M28.4018 28.4018C21.4413 35.3622 12.1585 37.3644 7.66789 32.8738C3.17731 28.3832 5.17949 19.1003 12.1399 12.1399C19.1003 5.17951 28.3832 3.17732 32.8738 7.66791C37.3643 12.1585 35.3622 21.4414 28.4018 28.4018Z"
    )

    private val precomputedShapes: Array<FloatArray> by lazy {
        Array(SHAPES_PATH_D.size) { idx -> parseAndNormalizeShape(SHAPES_PATH_D[idx]) }
    }

    private val reusablePath = Path()
    private val reusableTrackPath = Path()

    private fun parseAndNormalizeShape(d: String): FloatArray {
        val tokens = Regex("[MCLZ]|-?\\d*\\.?\\d+(?:[eE][+-]?\\d+)?")
            .findAll(d)
            .map { it.value }
            .toList()

        val path = Path()
        var i = 0
        var cmd = ' '
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.length == 1 && t[0] in "MCLZ") {
                cmd = t[0]
                i++
                if (cmd == 'Z') {
                    path.close()
                    continue
                }
            }
            when (cmd) {
                'M' -> {
                    val x = tokens[i].toFloat()
                    val y = tokens[i + 1].toFloat()
                    path.moveTo(x, y)
                    i += 2
                    cmd = 'L'
                }
                'L' -> {
                    val x = tokens[i].toFloat()
                    val y = tokens[i + 1].toFloat()
                    path.lineTo(x, y)
                    i += 2
                }
                'C' -> {
                    val x1 = tokens[i].toFloat()
                    val y1 = tokens[i + 1].toFloat()
                    val x2 = tokens[i + 2].toFloat()
                    val y2 = tokens[i + 3].toFloat()
                    val x3 = tokens[i + 4].toFloat()
                    val y3 = tokens[i + 5].toFloat()
                    path.cubicTo(x1, y1, x2, y2, x3, y3)
                    i += 6
                }
                else -> i++
            }
        }

        val pm = PathMeasure(path, true)
        val totalLen = pm.length.coerceAtLeast(1f)
        val xs = FloatArray(SAMPLE_POINTS)
        val ys = FloatArray(SAMPLE_POINTS)
        val pos = FloatArray(2)

        for (k in 0 until SAMPLE_POINTS) {
            pm.getPosTan((k.toFloat() / SAMPLE_POINTS) * totalLen, pos, null)
            // Центрируем (20.5, 20.5) и нормализуем к радиусу ~36 в пространстве [-50, 50]
            xs[k] = (pos[0] - 20.5f) * 2.15f
            ys[k] = (pos[1] - 20.5f) * 2.15f
        }

        // Выравниваем обход по часовой стрелке (чтобы морфинг не выворачивался)
        var signedArea = 0f
        for (k in 0 until SAMPLE_POINTS) {
            val n = (k + 1) % SAMPLE_POINTS
            signedArea += xs[k] * ys[n] - xs[n] * ys[k]
        }
        if (signedArea < 0f) {
            xs.reverse()
            ys.reverse()
        }

        // Выравниваем начальную точку на «12 часов» (-PI/2) для плавного морфинга без скручивания
        var bestIdx = 0
        var bestDiff = Float.MAX_VALUE
        val targetAngle = (-PI / 2.0).toFloat()
        for (k in 0 until SAMPLE_POINTS) {
            val angle = atan2(ys[k], xs[k])
            var diff = kotlin.math.abs(angle - targetAngle)
            if (diff > PI) diff = (2 * PI - diff).toFloat()
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = k
            }
        }

        val out = FloatArray(SAMPLE_POINTS * 2)
        for (k in 0 until SAMPLE_POINTS) {
            val src = (bestIdx + k) % SAMPLE_POINTS
            out[k * 2] = xs[src]
            out[k * 2 + 1] = ys[src]
        }
        return out
    }

    private fun m3EmphasizedDecelerate(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val t2 = 1f - t
        return 1f - t2.pow(3.5f) * (1f + 0.8f * t)
    }

    fun smoothRamp(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /**
     * Рисует официальный залитый 7-фигурный M3 Loading Indicator (из loading-indicator.tsx).
     */
    fun drawMorphingLoader(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        sizePx: Float,
        elapsedMs: Long,
        paint: Paint
    ) {
        val shapes = precomputedShapes
        val elapsed = max(0f, elapsedMs.toFloat())
        val cycle = floor(elapsed / STEP_DURATION_MS).toInt()
        val phaseTime = elapsed % STEP_DURATION_MS

        val idxA = cycle % shapes.size
        val idxB = (idxA + 1) % shapes.size
        val glideDuration = max(1f, STEP_DURATION_MS - MORPH_DURATION_MS)

        val morphProgress: Float
        val rotDeg: Float
        val scale: Float

        if (phaseTime < MORPH_DURATION_MS) {
            val t = phaseTime / MORPH_DURATION_MS
            val ease = m3EmphasizedDecelerate(t)
            morphProgress = ease
            rotDeg = ease * BURST_DEG
            scale = 1f + sin(t * PI.toFloat()) * (SCALE_PEAK - 1f)
        } else {
            val t = (phaseTime - MORPH_DURATION_MS) / glideDuration
            morphProgress = 1f
            rotDeg = BURST_DEG + t * (STEP_DEG - BURST_DEG)
            scale = 1f
        }

        val a = shapes[idxA]
        val b = shapes[idxB]
        val inv = 1f - morphProgress

        reusablePath.reset()
        for (k in 0 until SAMPLE_POINTS) {
            val x = a[k * 2] * inv + b[k * 2] * morphProgress
            val y = a[k * 2 + 1] * inv + b[k * 2 + 1] * morphProgress
            if (k == 0) reusablePath.moveTo(x, y) else reusablePath.lineTo(x, y)
        }
        reusablePath.close()

        val fitScale = (sizePx / 92f) * scale
        val totalRot = (cycle * STEP_DEG + rotDeg) % 360f

        val save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(totalRot)
        canvas.scale(fitScale, fitScale)
        canvas.drawPath(reusablePath, paint)
        canvas.restoreToCount(save)
    }

    /**
     * Рисует M3 Linear Wavy Progress со стоп-точкой на правом конце (из progress.tsx).
     */
    fun drawLinearWavyProgress(
        canvas: Canvas,
        left: Float,
        right: Float,
        cy: Float,
        progress: Float, // 0..100 или <0 для indeterminate
        thickness: Float,
        amplitude: Float,
        wavelength: Float,
        gap: Float,
        phase: Float,
        activeColor: Int,
        trackColor: Int,
        activePaint: Paint,
        trackPaint: Paint,
        dotPaint: Paint
    ) {
        val capR = thickness / 2f
        val x0 = left + capR
        val x1 = right - capR
        if (x1 <= x0 + thickness) return

        activePaint.style = Paint.Style.STROKE
        activePaint.strokeWidth = thickness
        activePaint.strokeCap = Paint.Cap.ROUND
        activePaint.strokeJoin = Paint.Join.ROUND
        activePaint.color = activeColor

        trackPaint.style = Paint.Style.STROKE
        trackPaint.strokeWidth = thickness
        trackPaint.strokeCap = Paint.Cap.ROUND
        trackPaint.color = trackColor

        dotPaint.style = Paint.Style.FILL
        dotPaint.color = activeColor

        val totalW = x1 - x0

        if (progress < 0f) {
            // Indeterminate: волнистый бегущий сегмент + трек + стоп-точка
            canvas.drawLine(x0, cy, x1, cy, trackPaint)
            val segW = totalW * 0.38f
            val travel = totalW + segW
            val offset = ((phase * 26f) % travel) - segW
            val segL = max(x0, x0 + offset)
            val segR = min(x1, x0 + offset + segW)
            if (segR > segL + 2f) {
                buildLinearWavePath(reusablePath, segL, segR, cy, amplitude, wavelength, phase)
                canvas.drawPath(reusablePath, activePaint)
            }
            return
        }

        val clamped = progress.coerceIn(0f, 100f)
        val activeEnd = x0 + (clamped / 100f) * totalW
        val effectiveGap = gap * smoothRamp((98f - clamped) / 10f)
        val inactiveStart = if (clamped <= 0f) x0 else activeEnd + thickness + effectiveGap

        // 1. Неактивный трек
        if (clamped < 99f && inactiveStart < x1) {
            canvas.drawLine(inactiveStart, cy, x1, cy, trackPaint)
        }

        // 2. Стоп-точка справа (перекрывается активной линией при ~100%)
        canvas.drawCircle(x1, cy, capR, dotPaint)

        // 3. Волнистая активная линия с плавным выходом на концы (smoothRamp)
        if (clamped > 0.3f) {
            buildLinearWavePath(reusablePath, x0, activeEnd, cy, amplitude, wavelength, phase)
            canvas.drawPath(reusablePath, activePaint)
        }
    }

    private fun buildLinearWavePath(
        outPath: Path,
        x0: Float,
        x1: Float,
        y: Float,
        amplitude: Float,
        wavelength: Float,
        phase: Float
    ) {
        outPath.reset()
        val length = x1 - x0
        if (length <= 0f) return
        if (amplitude < 0.2f || length < 6f) {
            outPath.moveTo(x0, y)
            outPath.lineTo(x1, y)
            return
        }

        val rampDist = min(wavelength * 0.8f, length * 0.45f)
        val step = 2f
        val count = max(4, ceil(length / step).toInt())
        val twoPiOverLen = (2.0 * PI / wavelength).toFloat()

        for (i in 0..count) {
            val t = i.toFloat() / count
            val x = x0 + t * length
            val dStart = x - x0
            val dEnd = x1 - x
            val envStart = if (dStart < rampDist) smoothRamp(dStart / rampDist) else 1f
            val envEnd = if (dEnd < rampDist) smoothRamp(dEnd / rampDist) else 1f
            val waveY = y + amplitude * (envStart * envEnd) * sin((x - x0) * twoPiOverLen - phase)
            if (i == 0) outPath.moveTo(x, waveY) else outPath.lineTo(x, waveY)
        }
    }

    /**
     * Рисует M3 Circular Wavy Progress вокруг кружочка (из progress.tsx).
     */
    fun drawCircularWavyProgress(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        progress: Float, // 0..100
        thickness: Float,
        amplitude: Float,
        wavesCount: Int,
        gap: Float,
        phase: Float,
        activeColor: Int,
        trackColor: Int,
        activePaint: Paint,
        trackPaint: Paint
    ) {
        val clamped = progress.coerceIn(0f, 100f)
        val r = max(2f, radius)

        activePaint.style = Paint.Style.STROKE
        activePaint.strokeWidth = thickness
        activePaint.strokeCap = Paint.Cap.ROUND
        activePaint.strokeJoin = Paint.Join.ROUND
        activePaint.color = activeColor

        trackPaint.style = Paint.Style.STROKE
        trackPaint.strokeWidth = thickness
        trackPaint.strokeCap = Paint.Cap.ROUND
        trackPaint.color = trackColor

        if (clamped <= 0.3f) {
            canvas.drawCircle(cx, cy, r, trackPaint)
            return
        }

        val startAngle = (-PI / 2.0).toFloat()
        val sweep = (clamped / 100f) * (2f * PI.toFloat())
        val activeEndAngle = startAngle + sweep
        val isFull = clamped >= 99.5f

        val effectiveGap = gap * smoothRamp((98f - clamped) / 10f)
        val offsetAngle = (thickness + effectiveGap) / r
        val inactiveStart = activeEndAngle + offsetAngle
        val inactiveEnd = startAngle + (2f * PI.toFloat()) - offsetAngle

        if (!isFull && inactiveStart < inactiveEnd) {
            buildCircularPath(reusableTrackPath, cx, cy, r, inactiveStart, inactiveEnd, 0f, wavesCount, 0f, false, 0f)
            canvas.drawPath(reusableTrackPath, trackPaint)
        }

        buildCircularPath(
            reusablePath, cx, cy, r, startAngle, activeEndAngle,
            amplitude, wavesCount, phase, isFull, clamped / 100f
        )
        canvas.drawPath(reusablePath, activePaint)
    }

    private fun buildCircularPath(
        outPath: Path,
        cx: Float,
        cy: Float,
        r: Float,
        startAngle: Float,
        endAngle: Float,
        amplitude: Float,
        wavesCount: Int,
        phase: Float,
        isFullLoop: Boolean,
        progressRatio: Float
    ) {
        outPath.reset()
        val sweep = endAngle - startAngle
        if (sweep <= 0.002f) return

        val count = max(20, ceil(sweep / 0.045f).toInt())
        val wavelengthAngle = (2f * PI.toFloat()) / max(1, wavesCount)
        val rampAngle = min(wavelengthAngle * 0.8f, sweep * 0.45f)
        val fullBlend = smoothRamp((progressRatio - 0.85f) / 0.15f)

        for (i in 0..count) {
            val t = i.toFloat() / count
            val angle = startAngle + t * sweep
            val curR = if (amplitude < 0.15f) {
                r
            } else if (isFullLoop) {
                r + amplitude * cos(wavesCount * (angle - startAngle) - phase)
            } else {
                val dStart = angle - startAngle
                val dEnd = endAngle - angle
                val envStart = if (dStart < rampAngle) smoothRamp(dStart / rampAngle) else 1f
                val envEnd = if (dEnd < rampAngle) smoothRamp(dEnd / rampAngle) else 1f
                val rawEnv = envStart * envEnd
                val env = rawEnv + (1f - rawEnv) * fullBlend
                r + amplitude * env * cos((dStart / wavelengthAngle) * (2f * PI.toFloat()) - phase)
            }
            val x = cx + curR * cos(angle)
            val y = cy + curR * sin(angle)
            if (i == 0) outPath.moveTo(x, y) else outPath.lineTo(x, y)
        }
        if (isFullLoop) outPath.close()
    }
}
