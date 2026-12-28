package studio.halohome.halokids

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.time.ZoneId
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.SecretKey
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Test
import studio.halohome.halokids.core.Clock
import studio.halohome.halokids.core.Moment

class PinVaultTest {
    private val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "HmacSHA256")
    private var time = Moment(1_800_000_000_000, 200_000, 3, ZoneId.of("UTC"))
    private val store = TestPreferences()
    private val vault = PinVault(store.prefs, Clock { time }, keys { key })

    @Test
    fun existingSaltedPasswordFormatRoundTripsOnProcessRestart() {
        val pin = "123456".toCharArray()
        assertFalse(vault.configured)
        vault.create(pin)
        vault.finishSetup()
        val salt = Base64.getDecoder().decode(store.prefs.getString("salt", null))
        assertEquals(16, salt.size)
        val spec = PBEKeySpec(pin, salt, 210_000, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val proof = Mac.getInstance("HmacSHA256").run { init(key); doFinal(raw) }
        assertEquals(Base64.getEncoder().encodeToString(proof), store.prefs.getString("proof", null))
        assertFalse(store.prefs.all.values.any { it == "123456" })
        val reopened = PinVault(store.prefs, Clock { time }, keys { creates ->
            assertFalse(creates)
            key
        })
        assertTrue(reopened.onboarded)
        assertTrue(reopened.verify(pin))
        assertFalse(reopened.verify("12345".toCharArray()))
    }

    @Test
    fun failedAttemptsLockAcrossRebootEvenIfWallClockWasMovedFarAhead() {
        vault.create("123456".toCharArray())
        repeat(5) { assertFalse(vault.verify("654321".toCharArray())) }
        assertEquals(30_000L, vault.waitMs())
        time = time.copy(wall = time.wall + 10_000_000, elapsed = time.elapsed + 10_000)
        assertEquals(20_000L, vault.waitMs())
        time = time.copy(boot = 4, elapsed = 3_000)
        val reopened = PinVault(store.prefs, Clock { time }, keys { key })
        assertEquals(27_000L, reopened.waitMs())
        assertFalse(reopened.verify("123456".toCharArray()))
        time = time.copy(elapsed = 30_000)
        assertTrue(reopened.verify("123456".toCharArray()))
        assertEquals(0, store.prefs.getInt("tries", -1))
        assertEquals(0L, reopened.waitMs())
    }

    @Test
    fun unknownBootCountCannotSkipLockWhenMonotonicClockResets() {
        time = time.copy(boot = -1)
        vault.create("123456".toCharArray())
        repeat(5) { vault.verify("654321".toCharArray()) }
        time = time.copy(elapsed = 1_000, wall = time.wall + 10_000_000)
        assertEquals(29_000L, vault.waitMs())
    }

    @Test
    fun lostPlatformKeyFailsClosedWithoutReplacingExistingProof() {
        vault.create("123456".toCharArray())
        val saved = store.prefs.getString("proof", null)
        val broken = PinVault(store.prefs, Clock { time }, keys { create ->
            assertFalse(create)
            error("Key unavailable")
        })
        assertThrows(IllegalStateException::class.java) { broken.verify("123456".toCharArray()) }
        assertEquals(saved, store.prefs.getString("proof", null))
        assertTrue(broken.configured)
    }

    @Test
    fun recoveryCodeReplacesUnavailableKeyAndCanOnlyBeUsedOnce() {
        val slots = MutableKeys()
        val first = PinVault(store.prefs, Clock { time }, slots)
        first.create("123456".toCharArray())
        first.finishSetup()
        val code = RecoveryCode.create()
        assertTrue(code.matches(Regex("[0-9A-F]{4}(-[0-9A-F]{4}){7}")))
        first.saveRecoveryCode(code)
        assertFalse(store.prefs.all.values.any { it == code })
        assertTrue(first.recoveryConfigured)
        val originalAlias = slots.active.keys.single()
        slots.active.clear()
        assertThrows(IllegalStateException::class.java) { first.verify("123456".toCharArray()) }

        val entered = code.lowercase().replace("-", " ")
        assertEquals(PinRecovery.RESET, first.recover(entered, "654321".toCharArray()))
        assertTrue(originalAlias in slots.discarded)
        assertNotEquals(originalAlias, slots.active.keys.single())
        val reopened = PinVault(store.prefs, Clock { time }, slots)
        assertTrue(reopened.onboarded)
        assertFalse(reopened.recoveryConfigured)
        assertTrue(reopened.verify("654321".toCharArray()))
        assertFalse(reopened.verify("123456".toCharArray()))
        assertEquals(PinRecovery.UNAVAILABLE, reopened.recover(code, "000000".toCharArray()))
    }

    @Test
    fun recoveryAttemptsStayLimitedAcrossRebootWithoutAffectingMainPassword() {
        val recovery = PinVault(store.prefs, Clock { time }, MutableKeys())
        recovery.create("123456".toCharArray())
        val retired = RecoveryCode.create()
        recovery.saveRecoveryCode(retired)
        val replacement = RecoveryCode.create()
        recovery.saveRecoveryCode(replacement)
        val proposed = "654321".toCharArray()
        repeat(5) { assertEquals(PinRecovery.INVALID_CODE, recovery.recover(retired, proposed)) }
        assertEquals(30_000L, recovery.recoveryWaitMs())
        assertEquals(0L, recovery.waitMs())
        assertTrue(recovery.verify("123456".toCharArray()))

        time = time.copy(wall = time.wall + 12_000_000L, boot = 4, elapsed = 3_000L)
        assertEquals(27_000L, recovery.recoveryWaitMs())
        assertEquals(PinRecovery.WAIT, recovery.recover(replacement, proposed))
        time = time.copy(elapsed = 30_000L)
        assertEquals(PinRecovery.RESET, recovery.recover(replacement, proposed))
    }

    @Test
    fun failedSetupDoesNotPublishACredentialOrFinishOnboarding() {
        val pin = "123456".toCharArray()
        store.failNextCommit = true
        assertThrows(IllegalStateException::class.java) { vault.create(pin) }
        assertFalse(vault.configured)
        assertFalse(store.prefs.contains("salt"))
        vault.create(pin)
        store.failNextCommit = true
        assertThrows(IllegalStateException::class.java) { vault.finishSetup() }
        assertFalse(vault.onboarded)
        assertTrue(vault.verify(pin))
        vault.finishSetup()
        assertTrue(vault.onboarded)
    }

    @Test
    fun failedRecoveryCodeChangesKeepPreviousCodeAndBothRetryWindows() {
        val v = PinVault(store.prefs, Clock { time }, MutableKeys())
        v.create("123456".toCharArray())
        val original = RecoveryCode.create()
        store.failNextCommit = true
        assertThrows(IllegalStateException::class.java) { v.saveRecoveryCode(original) }
        assertFalse(v.recoveryConfigured)
        v.saveRecoveryCode(original)
        repeat(5) {
            v.verify("555555".toCharArray())
            v.recover("invalid", "654321".toCharArray())
        }
        val previous = store.prefs.all
        store.failNextCommit = true
        assertThrows(IllegalStateException::class.java) { v.saveRecoveryCode(RecoveryCode.create()) }
        assertEquals(previous, store.prefs.all)
        store.failNextCommit = true
        assertThrows(IllegalStateException::class.java) { v.removeRecoveryCode() }
        assertEquals(previous, store.prefs.all)
        assertEquals(30_000L, v.waitMs())
        assertEquals(30_000L, v.recoveryWaitMs())
        time = time.copy(elapsed = time.elapsed + 30_000)
        assertEquals(PinRecovery.RESET, v.recover(original, "654321".toCharArray()))
    }

    @Test
    fun failedRecoveryWriteRestoresTheExistingCredentialsAndCanBeRetried() {
        val slots = MutableKeys()
        val recovery = PinVault(store.prefs, Clock { time }, slots)
        recovery.create("123456".toCharArray())
        val code = RecoveryCode.create()
        recovery.saveRecoveryCode(code)
        val previous = store.prefs.all
        store.failNextCommit = true
        assertThrows(IllegalStateException::class.java) {
            recovery.recover(code, "654321".toCharArray())
        }
        assertEquals(previous, store.prefs.all)
        assertTrue(slots.discarded.isEmpty())
        assertTrue(recovery.verify("123456".toCharArray()))
        assertEquals(PinRecovery.RESET, recovery.recover(code, "654321".toCharArray()))
        assertTrue(recovery.verify("654321".toCharArray()))
    }

    private fun keys(provide: (Boolean) -> SecretKey): GuardianKeys =
        object : GuardianKeys {
            override fun get(alias: String, create: Boolean) = provide(create)
            override fun discard(alias: String) = Unit
        }

    private class MutableKeys : GuardianKeys {
        val active = mutableMapOf<String, SecretKey>()
        val discarded = mutableListOf<String>()

        override fun get(alias: String, create: Boolean): SecretKey =
            active[alias] ?: run {
                check(create)
                SecretKeySpec(ByteArray(32) { (it + active.size).toByte() }, "HmacSHA256")
                    .also { active[alias] = it }
            }

        override fun discard(alias: String) {
            discarded += alias
            active.remove(alias)
        }
    }

    private class TestPreferences {
        private val values = mutableMapOf<String, Any>()
        var failNextCommit = false
        val prefs = proxy(SharedPreferences::class.java) { method, args ->
            when (method) {
                "getAll" -> values.toMap()
                "contains" -> values.containsKey(args[0])
                "getBoolean", "getString", "getInt", "getLong" -> values[args[0]] ?: args[1]
                "edit" -> editor()
                else -> error("Unexpected preferences method $method")
            }
        }

        private fun editor(): SharedPreferences.Editor {
            val changes = mutableMapOf<String, Any?>()
            var clearValues = false
            return proxy(SharedPreferences.Editor::class.java) { method, args ->
                when (method) {
                    "putBoolean", "putString", "putInt", "putLong" -> {
                        changes[args[0] as String] = args[1]
                        null
                    }
                    "remove" -> { changes[args[0] as String] = null; null }
                    "clear" -> { clearValues = true; null }
                    "commit" -> {
                        if (clearValues) values.clear()
                        changes.forEach { (name, value) ->
                            if (value == null) values.remove(name) else values[name] = value
                        }
                        val success = !failNextCommit
                        failNextCommit = false
                        success
                    }
                    else -> error("Unexpected editor method $method")
                }
            }
        }

        private fun <T> proxy(type: Class<T>, handle: (String, Array<out Any?>) -> Any?): T =
            type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { receiver, method, args ->
                val result = handle(method.name, args ?: emptyArray())
                if (type == SharedPreferences.Editor::class.java && result == null) receiver else result
            })!!
    }
}
