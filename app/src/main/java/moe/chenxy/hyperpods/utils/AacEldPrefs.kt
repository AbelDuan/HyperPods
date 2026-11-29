package moe.chenxy.hyperpods.utils

import android.content.Context
import android.util.Log

/**
 * AAC-ELD 的三项设置。
 *
 * 真正的编码器在 KSU 模块里（zygisk 注入蓝牙栈），只认 persist.bluetooth.aaceld.*。
 * 这几个属性是 bluetooth_prop，只有 bluetooth/shell/root 写得动，本 App 是普通应用，
 * 所以走 root 写。改完立即生效：编码器每秒读一次，只有 enabled 要重连才彻底生效。
 */
object AacEldPrefs {
    private const val TAG = "AacEldPrefs"

    const val PROP_ENABLED = "persist.bluetooth.aaceld.enabled"
    const val PROP_BITRATE = "persist.bluetooth.aaceld.bitrate"
    const val PROP_VBR = "persist.bluetooth.aaceld.vbr"

    data class State(
        val enabled: Boolean = true,
        val bitrate: Int = 0,
        val vbr: Boolean = true,
    )

    fun read(): State = State(
        enabled = prop(PROP_ENABLED, "true") != "false",
        bitrate = prop(PROP_BITRATE, "0").toIntOrNull() ?: 0,
        vbr = prop(PROP_VBR, "true") != "false",
    )

    private fun prop(key: String, fallback: String): String {
        return try {
            val p = Class.forName("android.os.SystemProperties")
            (p.getMethod("get", String::class.java, String::class.java)
                .invoke(null, key, fallback) as? String) ?: fallback
        } catch (_: Throwable) {
            fallback
        }
    }

    /** 属性是 bluetooth_prop，本 App 写不了，交给 su。 */
    private fun apply(key: String, value: String): Boolean {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "setprop $key $value"))
            proc.waitFor() == 0
        } catch (t: Throwable) {
            Log.w(TAG, "setprop $key failed", t)
            false
        }
    }

    fun save(state: State): Boolean {
        val ok = apply(PROP_ENABLED, if (state.enabled) "true" else "false") and
            apply(PROP_BITRATE, state.bitrate.toString()) and
            apply(PROP_VBR, if (state.vbr) "true" else "false")
        Log.i(TAG, "saved enabled=${state.enabled} bitrate=${state.bitrate} vbr=${state.vbr} ok=$ok")
        return ok
    }
}
