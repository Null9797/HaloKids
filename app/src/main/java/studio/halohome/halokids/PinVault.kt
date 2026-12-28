package studio.halohome.halokids

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import studio.halohome.halokids.core.Clock
import studio.halohome.halokids.core.RetryWindow

internal interface GuardianKeys {
    fun get(alias: String, create: Boolean): SecretKey

    fun discard(alias: String)
}

internal object RecoveryCode {
    private val pattern = Regex("[0-9a-f]{32}")
    private val scope = "HaloKids recovery v1\u0000".toByteArray(Charsets.US_ASCII)

    fun create(): String {
        val secret = ByteArray(16)
        return try {
            SecureRandom().nextBytes(secret)
            secret.toHex().uppercase(Locale.ROOT).chunked(4).joinToString("-")
        } finally {
            secret.fill(0)
        }
    }

    fun proof(code: String, salt: ByteArray): ByteArray? {
        if (code.length > 64) return null
        val text = code.filterNot { it == '-' || it.isWhitespace() }.lowercase(Locale.ROOT)
        if (!pattern.matches(text)) return null
        val secret = text.toByteArray(Charsets.US_ASCII)
        return try {
            MessageDigest.getInstance("SHA-256").run {
                update(scope)
                update(salt)
                digest(secret)
            }
        } finally {
            secret.fill(0)
        }
    }
}

internal enum class PinRecovery { RESET, INVALID_CODE, WAIT, UNAVAILABLE }

class PinVault internal constructor(
    private val prefs: SharedPreferences,
    private val clock: Clock,
    private val keys: GuardianKeys,
) {
    constructor(context: Context, clock: Clock) :
        this(context.getSharedPreferences("guardian", Context.MODE_PRIVATE), clock, AndroidGuardianKeys())

    val configured: Boolean
        get() = prefs.contains("proof")

    val onboarded: Boolean
        get() = prefs.getBoolean("complete", false)

    internal val recoveryConfigured: Boolean
        get() = prefs.contains(RECOVERY_SALT) && prefs.contains(RECOVERY_PROOF)

    private val alias: String
        get() = prefs.getString("key_alias", ORIGINAL_ALIAS) ?: ORIGINAL_ALIAS

    // Android publishes a commit to memory before reporting disk failure. Revert only the
    // fields replaced in this operation, never unrelated preferences or failed login attempts.
    private fun SharedPreferences.Editor.saveOrRollback(vararg fields: String) {
        val previous = prefs.all
        if (commit()) return
        val rollback = prefs.edit()
        for (name in fields) {
            when (val value = previous[name]) {
                null -> rollback.remove(name)
                is Boolean -> rollback.putBoolean(name, value)
                is Int -> rollback.putInt(name, value)
                is Long -> rollback.putLong(name, value)
                is Float -> rollback.putFloat(name, value)
                is String -> rollback.putString(name, value)
            }
        }
        check(rollback.commit()) { "Guardian credential rollback failed" }
        error("Guardian credentials were not saved")
    }

    @Synchronized
    fun finishSetup() {
        prefs.edit().putBoolean("complete", true).saveOrRollback("complete")
    }

    private val derive by lazy { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") }

    @Synchronized
    fun warm() {
        if (configured) keys.get(alias, false)
        derive.algorithm
    }

    private fun proof(pin: CharArray, salt: ByteArray, alias: String, create: Boolean): ByteArray {
        val spec = PBEKeySpec(pin, salt, 210_000, 256)
        return try {
            val hash = derive.generateSecret(spec).encoded
            try {
                Mac.getInstance("HmacSHA256").run {
                    init(keys.get(alias, create))
                    doFinal(hash)
                }
            } finally {
                hash.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }

    private fun randomSalt() = ByteArray(16).also { SecureRandom().nextBytes(it) }

    private fun validPin(pin: CharArray) = pin.size == 6 && pin.all { it in '0'..'9' }

    private fun SharedPreferences.Editor.putPin(salt: ByteArray, tag: ByteArray) =
        putString("salt", Base64.getEncoder().encodeToString(salt))
            .putString("proof", Base64.getEncoder().encodeToString(tag))

    @Synchronized
    fun create(pin: CharArray) {
        require(!configured && validPin(pin))
        val salt = randomSalt()
        val tag = proof(pin, salt, alias, true)
        prefs.edit().putPin(salt, tag).saveOrRollback("salt", "proof")
    }

    private fun waitFor(prefix: String): Long =
        RetryWindow.remaining(
            clock.now(),
            prefs.getInt(prefix + "boot", -2),
            prefs.getLong(prefix + "untilElapsed", 0),
            prefs.getLong(prefix + "duration", 0),
        )

    fun waitMs(): Long = waitFor("")

    internal fun recoveryWaitMs(): Long = waitFor(RECOVERY_TRIES)

    private fun SharedPreferences.Editor.putRetry(prefix: String, tries: Int): SharedPreferences.Editor {
        val limit = RetryWindow.delay(tries)
        val now = clock.now()
        return putInt(prefix + "tries", tries)
            .putInt(prefix + "boot", now.boot)
            .putLong(prefix + "duration", limit)
            .putLong(prefix + "untilElapsed", now.elapsed + limit)
    }

    private fun retryFields(prefix: String) =
        arrayOf(prefix + "tries", prefix + "boot", prefix + "duration", prefix + "untilElapsed")

    private fun SharedPreferences.Editor.clearRetry(prefix: String) = apply {
        for (field in retryFields(prefix)) remove(field)
    }

    private fun failedAttempts(prefix: String) = (prefs.getInt(prefix + "tries", 0) + 1).coerceAtMost(16)

    @Synchronized
    fun verify(pin: CharArray): Boolean {
        if (!configured || waitMs() > 0 || !validPin(pin)) return false
        val salt = Base64.getDecoder().decode(prefs.getString("salt", null))
        val expected = Base64.getDecoder().decode(prefs.getString("proof", null))
        val ok = MessageDigest.isEqual(expected, proof(pin, salt, alias, false))
        // A normal successful unlock has no retry state to write synchronously.
        if (ok && prefs.getInt("tries", 0) == 0 && prefs.getLong("duration", 0) == 0L) return true
        val editor = prefs.edit().remove("untilWall")
        editor.putRetry("", if (ok) 0 else failedAttempts(""))
        check(editor.commit())
        return ok
    }

    /** The caller presents this option only after a successful parent password check. */
    @Synchronized
    internal fun saveRecoveryCode(code: String) {
        check(configured)
        val salt = randomSalt()
        val hashed = requireNotNull(RecoveryCode.proof(code, salt))
        prefs.edit()
            .putString(RECOVERY_SALT, Base64.getEncoder().encodeToString(salt))
            .putString(RECOVERY_PROOF, Base64.getEncoder().encodeToString(hashed))
            .clearRetry(RECOVERY_TRIES)
            .saveOrRollback(RECOVERY_SALT, RECOVERY_PROOF, *retryFields(RECOVERY_TRIES))
    }

    @Synchronized
    internal fun removeRecoveryCode() {
        prefs.edit().remove(RECOVERY_SALT).remove(RECOVERY_PROOF).clearRetry(RECOVERY_TRIES)
            .saveOrRollback(RECOVERY_SALT, RECOVERY_PROOF, *retryFields(RECOVERY_TRIES))
    }

    @Synchronized
    internal fun recover(code: String, newPin: CharArray): PinRecovery {
        require(validPin(newPin))
        if (!configured || !recoveryConfigured) return PinRecovery.UNAVAILABLE
        if (recoveryWaitMs() > 0) return PinRecovery.WAIT
        val salt = Base64.getDecoder().decode(prefs.getString(RECOVERY_SALT, null))
        val expected = Base64.getDecoder().decode(prefs.getString(RECOVERY_PROOF, null))
        val actual = RecoveryCode.proof(code, salt)
        if (actual == null || !MessageDigest.isEqual(expected, actual)) {
            check(prefs.edit().putRetry(RECOVERY_TRIES, failedAttempts(RECOVERY_TRIES)).commit())
            return PinRecovery.INVALID_CODE
        }

        val oldAlias = alias
        val newAlias = ORIGINAL_ALIAS + "." + UUID.randomUUID()
        val newSalt = randomSalt()
        val newProof = proof(newPin, newSalt, newAlias, true)
        // Keep both keys if persistence fails so either complete disk snapshot can reopen.
        prefs.edit().putPin(newSalt, newProof).putString("key_alias", newAlias)
            .remove(RECOVERY_SALT).remove(RECOVERY_PROOF)
            .clearRetry(RECOVERY_TRIES).clearRetry("").remove("untilWall")
            .saveOrRollback(
                "salt", "proof", "key_alias", RECOVERY_SALT, RECOVERY_PROOF, "untilWall",
                *retryFields(RECOVERY_TRIES), *retryFields(""),
            )
        runCatching { keys.discard(oldAlias) }
        return PinRecovery.RESET
    }

    private companion object {
        const val ORIGINAL_ALIAS = "studio.halohome.halokids.guardian.v1"
        const val RECOVERY_SALT = "recovery_salt"
        const val RECOVERY_PROOF = "recovery_proof"
        const val RECOVERY_TRIES = "recovery_retry_"
    }
}

private class AndroidGuardianKeys : GuardianKeys {
    private var cached: Pair<String, SecretKey>? = null

    override fun get(alias: String, create: Boolean): SecretKey {
        cached?.let { if (it.first == alias) return it.second }
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let {
            cached = alias to it
            return it
        }
        check(create) { "Guardian key unavailable" }
        val spec =
            KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
                )
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            .run {
                init(spec)
                generateKey()
            }
            .also { cached = alias to it }
    }

    override fun discard(alias: String) {
        if (cached?.first == alias) cached = null
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }
}
