package com.blackpool2026.muse.player

import android.content.Context
import android.os.BatteryManager

/**
 * Mide cuánta batería gasta Muse mientras suena música (sesiones largas, sin cargador).
 * Android no da el consumo por app, así que se compara el % de batería al empezar y al pausar.
 */
object BatteryStats {
    private const val P = "muse_battery"
    private var startPct = -1
    private var startAt = 0L

    private fun bm(ctx: Context) = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private fun pct(ctx: Context): Int = try { bm(ctx).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) } catch (_: Throwable) { -1 }
    private fun charging(ctx: Context): Boolean = try { bm(ctx).isCharging } catch (_: Throwable) { true }

    @Synchronized fun onPlayStart(ctx: Context) {
        if (startAt != 0L) return
        startAt = System.currentTimeMillis()
        startPct = if (charging(ctx)) -1 else pct(ctx)
    }

    @Synchronized fun onPlayStop(ctx: Context) {
        if (startAt == 0L) return
        val ms = System.currentTimeMillis() - startAt
        val sp = startPct
        startAt = 0L; startPct = -1
        val now = pct(ctx)
        if (sp < 0 || now < 0 || charging(ctx) || ms < 15 * 60_000L) return
        val drop = (sp - now).coerceAtLeast(0)
        val p = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        p.edit().putLong("ms", p.getLong("ms", 0L) + ms).putInt("drop", p.getInt("drop", 0) + drop).apply()
    }

    /** Porcentaje de batería por hora de música, o null si aún no hay datos suficientes. */
    fun ratePerHour(ctx: Context): Float? {
        val p = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        val ms = p.getLong("ms", 0L)
        if (ms < 45 * 60_000L) return null
        return p.getInt("drop", 0) / (ms / 3_600_000f)
    }

    fun measuredHours(ctx: Context): Float = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getLong("ms", 0L) / 3_600_000f

    fun reset(ctx: Context) { ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().clear().apply() }
}
