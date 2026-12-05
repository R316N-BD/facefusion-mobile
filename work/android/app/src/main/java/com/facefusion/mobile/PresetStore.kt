package com.facefusion.mobile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A named [SwapOptions] look. See [PresetStore] for which fields it carries. */
data class Preset(val name: String, val opts: SwapOptions)

/** The result of [PresetStore.apply]: [skipped] is true when a missing model was left off. */
data class PresetApplied(val opts: SwapOptions, val skipped: Boolean)

/**
 * Named option sets, kept on the device.
 *
 * ⚠ A preset is how the swap LOOKS, not what the run is about. It carries the swapper,
 * weights, mask, thresholds, pixel boost, tracking, and the enhancer / lip sync / editor
 * switches with their sliders. It deliberately does NOT carry the target-dependent
 * `outputFps` and `outputMaxShortEdge` (see [SwapOptions.save]), `batchAutoSave` (an app
 * preference), `faceAnimate` (photo targets only) or `swapEnabled`, so applying one never
 * silently resizes a clip or changes what kind of run it is.
 *
 * Applying one never asks for a model the phone does not have: a processor whose model is
 * absent stays off and an unavailable swapper keeps the current one, so a preset made on
 * one install still loads on another.
 */
object PresetStore {
    private const val FILE = "swap_presets"
    private const val KEY = "presets"
    const val MAX = 20
    const val MAX_NAME = 32

    private val SWAPPERS = setOf("hyperswap", "hyperswap_1b", "hyperswap_1c")

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun list(context: Context): List<Preset> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    /**
     * Save [opts] under [name], replacing a preset of the same name (ignoring case).
     * False when the name is blank or the list is full of other names.
     */
    fun save(context: Context, name: String, opts: SwapOptions): Boolean {
        val clean = name.trim().take(MAX_NAME)
        if (clean.isEmpty()) return false
        val others = list(context).filterNot { it.name.equals(clean, ignoreCase = true) }
        if (others.size >= MAX) return false
        write(context, others + Preset(clean, opts))
        return true
    }

    fun delete(context: Context, name: String) {
        write(context, list(context).filterNot { it.name == name })
    }

    private fun write(context: Context, presets: List<Preset>) {
        val a = JSONArray()
        presets.forEach { a.put(toJson(it)) }
        prefs(context).edit().putString(KEY, a.toString()).apply()
    }

    /**
     * [preset] laid over [current], limited to what this phone can run.
     *
     * The last-processor rule is kept: if the merge would leave nothing on, the swapper
     * is switched on, the same fallback [SwapOptions.swapsFace] already makes.
     */
    fun apply(
        current: SwapOptions,
        preset: SwapOptions,
        has1b: Boolean,
        has1c: Boolean,
        hasEnhancer: Boolean,
        hasLipSyncer: Boolean,
        hasFaceEditor: Boolean,
    ): PresetApplied {
        val swapperOk = when (preset.swapper) {
            "hyperswap_1b" -> has1b
            "hyperswap_1c" -> has1c
            else -> true
        }
        val enhance = preset.faceEnhance && hasEnhancer
        val lip = preset.lipSync && hasLipSyncer
        val edit = preset.faceEdit && hasFaceEditor
        val skipped = !swapperOk || enhance != preset.faceEnhance ||
            lip != preset.lipSync || edit != preset.faceEdit
        var out = current.copy(
            swapper = if (swapperOk) preset.swapper else current.swapper,
            weight = preset.weight,
            maskBlur = preset.maskBlur,
            maskPadding = preset.maskPadding,
            detectorScore = preset.detectorScore,
            landmarkerScore = preset.landmarkerScore,
            pixelBoost = preset.pixelBoost,
            largestOnly = preset.largestOnly,
            referenceDistance = preset.referenceDistance,
            trackPeriod = preset.trackPeriod,
            faceEnhance = enhance,
            enhanceBlend = preset.enhanceBlend,
            lipSync = lip,
            lipSyncWeight = preset.lipSyncWeight,
            faceEdit = edit,
            editor = preset.editor,
        )
        val on = listOf(out.swapEnabled && !out.faceAnimate, out.faceAnimate, out.faceEdit,
                        out.lipSync, out.faceEnhance).count { it }
        if (on == 0) out = out.copy(swapEnabled = true)
        return PresetApplied(out, skipped)
    }

    private fun toJson(p: Preset): JSONObject {
        val o = p.opts
        return JSONObject()
            .put("name", p.name)
            .put("swapper", o.swapper)
            .put("weight", o.weight.toDouble())
            .put("maskBlur", o.maskBlur.toDouble())
            .put("maskPadding", JSONArray(o.maskPadding))
            .put("detectorScore", o.detectorScore.toDouble())
            .put("landmarkerScore", o.landmarkerScore.toDouble())
            .put("pixelBoost", o.pixelBoost)
            .put("largestOnly", o.largestOnly)
            .put("referenceDistance", o.referenceDistance.toDouble())
            .put("trackPeriod", o.trackPeriod)
            .put("faceEnhance", o.faceEnhance)
            .put("enhanceBlend", o.enhanceBlend.toDouble())
            .put("lipSync", o.lipSync)
            .put("lipSyncWeight", o.lipSyncWeight.toDouble())
            .put("faceEdit", o.faceEdit)
            .put("editor", JSONArray(o.editor.map { it.toDouble() }))
    }

    /** Null for an entry without a usable name; every other field falls back to its default. */
    private fun fromJson(j: JSONObject): Preset? {
        val name = j.optString("name", "").trim()
        if (name.isEmpty()) return null
        val d = SwapOptions()
        fun f(key: String, def: Float, lo: Float, hi: Float): Float {
            val v = j.optDouble(key, def.toDouble()).toFloat()
            return if (v.isFinite()) v.coerceIn(lo, hi) else def
        }
        val padding = j.optJSONArray("maskPadding")
            ?.takeIf { it.length() == 4 }
            ?.let { a -> List(4) { a.optInt(it, 0).coerceIn(0, 100) } }
            ?: d.maskPadding
        val editor = j.optJSONArray("editor")
            ?.takeIf { it.length() == SwapOptions.EDITOR_SLIDERS.size }
            ?.let { a -> List(a.length()) { f2(a.optDouble(it, 0.0)) } }
            ?: d.editor
        val swapper = j.optString("swapper", d.swapper).let { if (it in SWAPPERS) it else d.swapper }
        return Preset(name, d.copy(
            swapper = swapper,
            weight = f("weight", d.weight, 0f, 1f),
            maskBlur = f("maskBlur", d.maskBlur, 0f, 1f),
            maskPadding = padding,
            detectorScore = f("detectorScore", d.detectorScore, 0f, 1f),
            landmarkerScore = f("landmarkerScore", d.landmarkerScore, 0f, 1f),
            pixelBoost = j.optInt("pixelBoost", d.pixelBoost).coerceIn(1, 4),
            largestOnly = j.optBoolean("largestOnly", d.largestOnly),
            referenceDistance = f("referenceDistance", d.referenceDistance, 0f, 1f),
            trackPeriod = j.optInt("trackPeriod", d.trackPeriod).coerceAtLeast(0),
            faceEnhance = j.optBoolean("faceEnhance", d.faceEnhance),
            enhanceBlend = f("enhanceBlend", d.enhanceBlend, 0f, 1f),
            lipSync = j.optBoolean("lipSync", d.lipSync),
            lipSyncWeight = f("lipSyncWeight", d.lipSyncWeight, 0f, 1f),
            faceEdit = j.optBoolean("faceEdit", d.faceEdit),
            editor = editor,
        ))
    }

    private fun f2(v: Double): Float =
        if (v.isNaN() || v.isInfinite()) 0f else v.toFloat().coerceIn(-1f, 1f)
}
