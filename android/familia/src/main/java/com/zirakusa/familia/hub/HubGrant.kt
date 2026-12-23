package com.zirakusa.familia.hub

import org.json.JSONObject
import kotlin.math.abs

/** One instant as the phone tells it: the clock anyone can set, the time since it started (nobody can set it) and how many times it started. */
data class HubMoment(val wall: Long, val elapsed: Long, val boot: Int)

/** Why the channel is off, so the app can explain it. */
enum class HubOff { NEVER, PERSON, ARKA, EXPIRED, CLOCK, UPDATED }

/**
 * The permission the person gave Arka: how much of it is [left] (ms), counted until [at]. Time is spent by the phone's
 * own running time, never by its clock, so moving the clock neither stretches nor cuts it. Only across a restart is the
 * clock needed; if there it makes no sense, the permission ends: in doubt, off. Nothing here ever adds time. Pure.
 */
data class HubGrant(val days: Int, val left: Long, val at: HubMoment) {
    /** What is left of it at [now], or why it ended. */
    fun spend(now: HubMoment): Result {
        val wall = now.wall - at.wall
        val used = when {
            left <= 0 || left > days * DAY || days !in DAYS -> return Result(null, HubOff.CLOCK)
            // Without a start count, both clocks must agree.
            now.boot < 0 || at.boot < 0 -> if (now.elapsed < at.elapsed || abs(wall - (now.elapsed - at.elapsed)) > SLACK) return Result(null, HubOff.CLOCK) else now.elapsed - at.elapsed
            sameStart(now) -> now.elapsed - at.elapsed
            // Restarted since: at least the time it has been running went by. Less than that means a clock set back.
            now.boot <= at.boot || wall < now.elapsed - SLACK -> return Result(null, HubOff.CLOCK)
            else -> maxOf(wall, now.elapsed)
        }
        return if (used >= left) Result(null, HubOff.EXPIRED) else Result(copy(left = left - used, at = now), null)
    }

    /** The phone's clock was just set. Harmless if we knew the time before; after a restart we can't know what it hid. */
    fun clockSet(now: HubMoment): Result = if (at.boot >= 0 && sameStart(now)) spend(now) else Result(null, HubOff.CLOCK)

    private fun sameStart(now: HubMoment) = now.boot == at.boot && now.elapsed >= at.elapsed

    fun json(): String = JSONObject().put("days", days).put("left", left).put("wall", at.wall).put("elapsed", at.elapsed).put("boot", at.boot).toString()

    /** The [grant] that remains, or [off] when there is none. */
    class Result(val grant: HubGrant?, val off: HubOff?)

    companion object {
        const val DAY = 24 * 60 * 60_000L
        /** What the person may choose. Never «forever». */
        val DAYS = listOf(1, 7, 30)
        const val DEFAULT_DAYS = 7
        private const val SLACK = 5 * 60_000L

        fun of(days: Int, now: HubMoment) = (if (days in DAYS) days else DEFAULT_DAYS).let { HubGrant(it, it * DAY, now) }
        fun parse(text: String?): HubGrant? = runCatching {
            val o = JSONObject(text!!)
            HubGrant(o.getInt("days"), o.getLong("left"), HubMoment(o.getLong("wall"), o.getLong("elapsed"), o.getInt("boot")))
        }.getOrNull()
    }
}
