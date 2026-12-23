package com.zirakusa.familia

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubClockReceiver
import com.zirakusa.familia.hub.HubGrant
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.familia.hub.HubLog
import com.zirakusa.familia.hub.HubMoment
import com.zirakusa.familia.hub.HubOff
import com.zirakusa.familia.hub.HubSession
import java.security.SecureRandom
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** «Conexión IPC con Gateway Hub»: only Arka, only the person switches it on and for some days, always signed, and the log. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HubIpcTest {
    private val app = RuntimeEnvironment.getApplication()
    private var ran = 0
    private val echo: (String) -> String? = { ran++; """{"jsonrpc":"2.0","id":1,"result":{}}""" }
    private val request = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"calc_add","arguments":{"numbers":[1,2]}}}"""
    private val key = HubSession.encode(ByteArray(32).also(SecureRandom()::nextBytes))
    private var moment = HubMoment(1_800_000_000_000, 1_000_000, 5)
    private val prefs = app.getSharedPreferences("hub_ipc", Context.MODE_PRIVATE)

    @Before fun setUp() {
        HubIpc.load(app)
        prefs.edit().clear().commit()
        HubIpc.restart(prefs) { moment }
        HubAsk.forget()
    }
    @After fun tearDown() { prefs.edit().clear().commit(); HubIpc.restart(prefs) { moment } }

    private fun call(method: String, extras: Bundle? = null, arka: Boolean = true) = HubIpc.answer(method, extras, arka, "com.zirakusa.gatewayhub", echo)
    private fun signed(nonce: String, at: Long = System.currentTimeMillis(), body: String = request, with: String = key) = Bundle().apply {
        putString("request", body); putString("nonce", nonce); putLong("at", at)
        putString("mac", HubSession.encode(HubSession.hmac(HubSession.decode(with)!!, HubSession.request(nonce, at, body))))
    }
    private fun nonce() = HubSession.encode(ByteArray(16).also(SecureRandom()::nextBytes))
    private fun bare() = Bundle().apply { putString("request", request) }
    private fun handshake(with: String = key) = call("handshake", Bundle().apply { putString("key", with) })
    private fun Bundle.code() = getString("error")
    private fun pass(ms: Long) { moment = moment.copy(wall = moment.wall + ms, elapsed = moment.elapsed + ms) }
    /** The phone restarts: [off] ms switched off, and [up] ms running since. */
    private fun reboot(off: Long, up: Long) { moment = HubMoment(moment.wall + off + up, up, moment.boot + 1); HubIpc.restart(prefs) { moment } }

    @Test fun onlyArkaAndOnlyWhenOn() {
        assertEquals("NOT_SAME_DEVELOPER", call("status", arka = false).code())
        listOf("connect", "disconnect", "handshake", "tool", "access_log").forEach { assertEquals(it, "NOT_SAME_DEVELOPER", call(it, bare(), arka = false).code()) }
        assertEquals("IPC_OFF", call("tool", bare()).code())
        assertEquals("IPC_OFF", handshake().code())
        assertEquals("IPC_OFF", call("access_log").code())
        assertEquals("IPC_ONLY", call("link").code())
        assertEquals(0, ran)
    }

    @Test fun arkaCanSwitchOffButNeverOn() {
        val asked = call("connect")
        assertFalse(HubIpc.enabled)
        assertEquals("NEEDS_PERSON", asked.code())
        // What Arka 1.1.0 reads («enabled») says off; the message says where.
        assertTrue(asked.containsKey("enabled")); assertFalse(asked.getBoolean("enabled")); assertFalse(asked.getBoolean("remote"))
        assertTrue(asked.getString("message")!!.contains("Ajustes › Conexión IPC con Gateway Hub"))
        assertEquals("IPC_OFF", handshake().code())
        HubIpc.enable(true, 1)
        val left = HubIpc.grant!!.left
        pass(HubGrant.DAY / 2)
        assertNull(call("connect").code())                                         // already on: it says so, and adds nothing
        assertTrue(HubIpc.grant!!.left <= left - HubGrant.DAY / 2)
        handshake()
        assertFalse(call("disconnect").getBoolean("enabled"))
        assertFalse(HubIpc.enabled); assertFalse(HubIpc.session.isOpen); assertEquals(HubOff.ARKA, HubIpc.why)
        assertNull(HubIpc.notice)
        call("connect"); assertFalse(HubIpc.enabled)
        HubIpc.restart(prefs) { moment }; assertFalse(HubIpc.enabled)                     // and stays off after a restart
    }

    @Test fun aRequestWithoutSignatureNeverPasses() {
        HubIpc.enable(true)
        assertEquals("NO_SESSION", call("tool", bare()).code())                    // no session: refused too (it used to pass)
        assertEquals("NO_SESSION", call("tool", signed(nonce())).code())           // signed with a key nobody opened
        assertEquals("NO_SESSION", call("access_log").code())
        assertTrue(handshake().getBoolean("ok"))
        assertEquals("BAD_NONCE", call("tool", bare()).code())
        fun without(field: String) = call("tool", signed(nonce()).apply { remove(field) }).code()
        assertEquals("BAD_MAC", without("mac")); assertEquals("STALE", without("at")); assertEquals("BAD_NONCE", without("nonce"))
        assertEquals("BAD_REQUEST", call("tool", null).code())
        assertEquals(0, ran)
        assertNull(call("tool", signed(nonce())).code()); assertEquals(1, ran)
    }

    @Test fun signedSessionRefusesForgedStaleAndReplayed() {
        HubIpc.enable(true)
        assertTrue(handshake().getBoolean("ok"))
        val n = nonce()
        val first = signed(n)
        val ok = call("tool", first)
        assertNull(ok.code())
        val mac = HubSession.encode(HubSession.hmac(HubSession.decode(key)!!, HubSession.answer(n, ok.getString("response")!!)))
        assertEquals(mac, ok.getString("mac"))                                   // the answer is signed too
        assertEquals("REPLAY", call("tool", first).code())
        assertEquals("REPLAY", call("tool", signed(n)).code())
        assertEquals("STALE", call("tool", signed(nonce(), at = 0)).code())
        assertEquals("STALE", call("tool", signed(nonce(), at = System.currentTimeMillis() - 61_000)).code())
        assertEquals("STALE", call("tool", signed(nonce(), at = System.currentTimeMillis() + 70_000)).code())
        val forged = signed(nonce()).apply { putString("request", request.replace("[1,2]", "[9,9]")) }
        assertEquals("BAD_MAC", call("tool", forged).code())
        val other = HubSession.encode(ByteArray(32) { 7 })
        assertEquals("BAD_MAC", call("tool", signed(nonce(), with = other)).code())
        assertEquals("BAD_REQUEST", handshake("corta").code())
        assertEquals("BAD_REQUEST", handshake(key).code())                       // the same key again would forget the nonces
        assertEquals("REPLAY", call("tool", first).code())
        assertTrue(handshake(other).getBoolean("ok"))                             // a new session: what the old one signed is void
        assertEquals("BAD_MAC", call("tool", signed(nonce())).code())
        assertEquals(1, ran)
        call("disconnect"); HubIpc.enable(true)                                  // off forgets the session
        assertFalse(HubIpc.session.isOpen)
        assertEquals("NO_SESSION", call("tool", signed(nonce(), with = other)).code())
    }

    @Test fun accessLogOnlyWithSessionAndCheckedWhenSigned() {
        HubIpc.enable(true)
        assertNull(call("access_log").getString("log"))
        handshake()
        assertNotNull(call("access_log").getString("log"))                        // Arka 1.1.0 asks without signing
        val n = nonce()
        val answer = call("access_log", signed(n, body = "access_log"))
        assertEquals(HubSession.encode(HubSession.hmac(HubSession.decode(key)!!, HubSession.answer(n, answer.getString("log")!!))), answer.getString("mac"))
        assertEquals("REPLAY", call("access_log", signed(n, body = "access_log")).code())
        assertEquals("BAD_MAC", call("access_log", signed(nonce())).code())       // signed for something else
        HubIpc.enable(false)
        assertEquals("IPC_OFF", call("access_log").code())
    }

    @Test fun switchedOffWhileItWorksTheAnswerStays() {
        HubIpc.enable(true); handshake()
        val out = HubIpc.answer("tool", signed(nonce()), true, "com.zirakusa.gatewayhub", { HubIpc.enable(false); "secreto" })
        assertEquals("IPC_OFF", out.code()); assertNull(out.getString("response"))
        HubIpc.enable(true); handshake()
        // A new session opened by another thread meanwhile: the answer still carries the key that asked.
        val n = nonce()
        val mid = HubIpc.answer("tool", signed(n), true, "com.zirakusa.gatewayhub", { handshake(HubSession.encode(ByteArray(32) { 3 })); "x" })
        assertEquals(HubSession.encode(HubSession.hmac(HubSession.decode(key)!!, HubSession.answer(n, "x"))), mid.getString("mac"))
    }

    @Test fun itEndsByItselfAndUseDoesNotRenewIt() {
        HubIpc.enable(true, 7); handshake()
        repeat(6) { pass(HubGrant.DAY); assertNull(call("tool", signed(nonce())).code()); call("connect") }
        assertTrue(call("status").getLong("until") <= moment.wall + HubGrant.DAY)
        pass(HubGrant.DAY)
        assertEquals("IPC_OFF", call("tool", signed(nonce())).code())
        assertFalse(HubIpc.enabled); assertFalse(HubIpc.session.isOpen)
        assertEquals(HubOff.EXPIRED, HubIpc.why); assertEquals(HubOff.EXPIRED, HubIpc.notice)
        HubIpc.restart(prefs) { moment }; assertEquals(HubOff.EXPIRED, HubIpc.notice)    // still to be said
        HubIpc.seen(); HubIpc.restart(prefs) { moment }; assertNull(HubIpc.notice)       // once
        assertFalse(HubIpc.enabled)
    }

    @Test fun thereIsNoForever() {
        assertEquals(listOf(1, 7, 30), HubGrant.DAYS)
        HubIpc.enable(true); assertEquals(7, HubIpc.grant!!.days)
        listOf(0, -1, 365, Int.MAX_VALUE).forEach { HubIpc.enable(true, it); assertEquals(7 * HubGrant.DAY, HubIpc.grant!!.left) }
        HubIpc.enable(true, 30); assertEquals(30 * HubGrant.DAY, HubIpc.grant!!.left)
    }

    @Test fun movingTheClockNeitherStretchesNorCutsIt() {
        HubIpc.enable(true, 1)
        moment = moment.copy(wall = moment.wall - 300 * HubGrant.DAY)             // back: nothing gained
        assertTrue(HubIpc.refresh()); pass(HubGrant.DAY - 60_000); assertTrue(HubIpc.refresh())
        pass(60_000); assertFalse(HubIpc.refresh()); assertEquals(HubOff.EXPIRED, HubIpc.why)
        HubIpc.enable(true, 1)
        moment = moment.copy(wall = moment.wall + 300 * HubGrant.DAY)             // forward: the running time rules
        assertTrue(HubIpc.refresh())
        // Back to the first date after days of use, asked only at the end.
        HubIpc.enable(true, 7); val start = moment.wall
        pass(8 * HubGrant.DAY); moment = moment.copy(wall = start)
        assertFalse(HubIpc.refresh())
    }

    @Test fun restartsCountToo() {
        HubIpc.enable(true, 7); HubIpc.session.open(key)
        reboot(off = 2 * HubGrant.DAY, up = 60_000)
        assertFalse(HubIpc.session.isOpen)                                        // the key lived in memory
        assertTrue(HubIpc.refresh()); assertEquals(5 * HubGrant.DAY - 60_000, HubIpc.grant!!.left)
        reboot(off = 6 * HubGrant.DAY, up = 60_000)
        assertFalse(HubIpc.refresh()); assertEquals(HubOff.EXPIRED, HubIpc.why)
        // The clock back while it was off: impossible, so off.
        HubIpc.enable(true, 7); reboot(off = -HubGrant.DAY, up = 60_000)
        assertFalse(HubIpc.refresh()); assertEquals(HubOff.CLOCK, HubIpc.why); assertEquals(HubOff.CLOCK, HubIpc.notice)
        // It says less time went by than the phone has been running.
        HubIpc.enable(true, 7); val then = moment.wall
        reboot(off = 0, up = 3 * HubGrant.DAY); moment = moment.copy(wall = then + 60_000)
        assertFalse(HubIpc.refresh()); assertEquals(HubOff.CLOCK, HubIpc.why)
        // The start count went back (another phone, a restored copy).
        HubIpc.enable(true, 7); moment = moment.copy(boot = moment.boot - 1); assertFalse(HubIpc.refresh())
    }

    @Test fun clockSetAfterARestartEndsIt() {
        // Six days off; before anything asks, the clock goes back five. The broadcast finds a start it doesn't know: off.
        HubIpc.enable(true, 7); reboot(off = 6 * HubGrant.DAY, up = 60_000); moment = moment.copy(wall = moment.wall - 5 * HubGrant.DAY)
        HubClockReceiver().onReceive(app, Intent(Intent.ACTION_TIME_CHANGED))
        assertFalse(HubIpc.enabled); assertEquals(HubOff.CLOCK, HubIpc.why)
        // In the same start it is only counted, and what is kept no longer depends on the old time.
        HubIpc.enable(true, 7); pass(3 * HubGrant.DAY); moment = moment.copy(wall = moment.wall - 3 * HubGrant.DAY)
        HubClockReceiver().onReceive(app, Intent(Intent.ACTION_TIME_CHANGED))
        assertTrue(HubIpc.enabled); reboot(off = 0, up = 60_000); assertTrue(HubIpc.refresh())
        assertTrue(HubIpc.grant!!.left <= 4 * HubGrant.DAY)
        // Any other broadcast does nothing.
        reboot(off = 0, up = 60_000); HubClockReceiver().onReceive(app, Intent("otra")); assertTrue(HubIpc.enabled)
    }

    @Test fun withoutStartCountBothClocksMustAgree() {
        moment = moment.copy(boot = -1)
        HubIpc.enable(true, 7); pass(HubGrant.DAY); assertTrue(HubIpc.refresh())
        moment = moment.copy(wall = moment.wall + HubGrant.DAY); assertFalse(HubIpc.refresh()); assertEquals(HubOff.CLOCK, HubIpc.why)
        HubIpc.enable(true, 7); moment = moment.copy(elapsed = 5); assertFalse(HubIpc.refresh())
    }

    @Test fun updatingSwitchesOffAndSaysItOnce() {
        prefs.edit().clear().putBoolean("enabled", true).commit()                  // 1.0.1, on
        HubIpc.restart(prefs) { moment }
        assertFalse(HubIpc.enabled); assertEquals(HubOff.UPDATED, HubIpc.why); assertEquals(HubOff.UPDATED, HubIpc.notice)
        assertEquals("IPC_OFF", handshake().code())
        HubIpc.seen(); HubIpc.restart(prefs) { moment }
        assertNull(HubIpc.notice); assertFalse(HubIpc.enabled); assertEquals(HubOff.UPDATED, HubIpc.why)
        prefs.edit().clear().putBoolean("enabled", false).commit()                 // 1.0.1, off: nothing to say
        HubIpc.restart(prefs) { moment }; assertNull(HubIpc.notice); assertEquals(HubOff.NEVER, HubIpc.why)
    }

    @Test fun aBrokenOrInflatedPermissionIsNone() {
        listOf("", "{}", "no", """{"days":7,"left":${99 * HubGrant.DAY},"wall":0,"elapsed":0,"boot":5}""",
            """{"days":3650,"left":5,"wall":0,"elapsed":0,"boot":5}""").forEach {
            prefs.edit().clear().putString("grant", it).commit()
            HubIpc.restart(prefs) { moment }
            assertFalse(it, HubIpc.refresh()); assertFalse(it, HubIpc.enabled); assertFalse(it, prefs.contains("grant"))
        }
    }

    @Test fun onlyArkasPackageWithOurSignature() {
        val manager = shadowOf(app.packageManager)
        @Suppress("DEPRECATION")
        fun install(name: String, sign: String) = manager.installPackage(PackageInfo().apply { packageName = name; signatures = arrayOf(Signature(sign)); applicationInfo = ApplicationInfo().also { it.packageName = name } })
        @Suppress("DEPRECATION")
        manager.getInternalMutablePackageInfo(app.packageName).signatures = arrayOf(Signature("aa"))
        install("com.zirakusa.gatewayhub", "aa"); install("com.zirakusa.otra", "aa")
        assertTrue(HubIpc.isArka(app, "com.zirakusa.gatewayhub"))
        assertFalse(HubIpc.isArka(app, "com.zirakusa.otra"))                       // our signature, but not Arka
        install("com.zirakusa.gatewayhub", "bb")
        assertFalse(HubIpc.isArka(app, "com.zirakusa.gatewayhub"))                 // Arka's name, another signature
        assertFalse(HubIpc.isArka(app, null)); assertFalse(HubIpc.isArka(app, "?"))
    }

    @Test fun askingLeavesOneNotificationThatOnlyOpensSettings() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val launcher = ComponentName(app, "com.zirakusa.familia.Start")
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(launcher)
            addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        assertTrue(HubAsk.notify(app)); repeat(20) { assertFalse(HubAsk.notify(app)) }
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertNull(n.actions)
        val intent = shadowOf(n.contentIntent)
        assertTrue(intent.isActivityIntent && intent.isImmutable); assertEquals(app.packageName, intent.savedIntent.component!!.packageName)
        assertTrue(HubAsk.opens(intent.savedIntent)); assertFalse(HubIpc.enabled)
    }

    @Test fun logKeepsWhatNotArguments() {
        HubIpc.enable(true); handshake(); call("tool", signed(nonce())); call("status", arka = false)
        val log = JSONObject(HubLog.json()).getJSONArray("log")
        assertEquals(403, log.getJSONObject(0).getInt("status"))
        assertEquals("tools/call calc_add", log.getJSONObject(1).getString("what"))
        assertFalse(HubLog.json().contains("numbers"))
        assertTrue(HubIpc.lastUse > 0)
    }
}

/** The signed session alone, with a clock of its own: what it remembers and what it refuses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HubSessionTest {
    private var time = 1_800_000_000_000
    private val key = HubSession.encode(ByteArray(32) { it.toByte() })
    private val session = HubSession { time }.also { assertTrue(it.open(key)) }
    private fun nonce(n: Int) = HubSession.encode(ByteArray(16).also { b -> repeat(4) { b[it] = (n shr (8 * it)).toByte() } })
    private fun mac(n: String, at: Long) = HubSession.encode(HubSession.hmac(HubSession.decode(key)!!, HubSession.request(n, at, "x")))
    private fun send(n: String, at: Long = time) = session.check("x", n, at, mac(n, at))

    @Test fun manyRequestsNeverMakeRoomForARepeatedOne() {
        val at = time
        assertNull(send(nonce(0)))
        repeat(2000) { assertNull(send(nonce(it + 1))) }                           // the old cache forgot after 512
        assertEquals("REPLAY", send(nonce(0), at))
        for (i in 2001 until HubSession.MAX_SEEN) assertNull(send(nonce(i)))
        assertEquals("BUSY", send(nonce(HubSession.MAX_SEEN)))                     // full: a new one waits, no old one is forgotten
        assertEquals("REPLAY", send(nonce(0), at))
        time += HubSession.WINDOW + 1
        assertEquals("STALE", session.check("x", nonce(1), at, mac(nonce(1), at)))
        assertNull(send(nonce(9000)))
    }

    @Test fun aRequestFromTheFutureIsRememberedUntilItCannotPass() {
        val at = time + 59_000
        assertNull(send(nonce(1), at))
        time += 90_000
        repeat(HubSession.MAX_SEEN) { send(nonce(it + 10)) }
        assertEquals("REPLAY", send(nonce(1), at))
    }

    @Test fun aClockSetBackEndsTheSession() {
        val at = time
        assertNull(send(nonce(1)))
        time += 10 * 60_000; assertNull(send(nonce(2)))
        time = at
        assertEquals("NO_SESSION", send(nonce(1), at)); assertFalse(session.isOpen)
    }

    @Test fun theSameNonceWrittenAnotherWayIsTheSame() {
        val n = HubSession.encode(ByteArray(16) { 5 })
        assertNull(send(n))
        assertEquals("REPLAY", send(n.trimEnd('=')))
        assertEquals("STALE", session.check("x", nonce(7), Long.MIN_VALUE, mac(nonce(7), Long.MIN_VALUE)))
        assertEquals("STALE", session.check("x", nonce(7), Long.MAX_VALUE, mac(nonce(7), Long.MAX_VALUE)))
    }
}
