package app.tovvy.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Install-scoped HMAC key held in the Android Keystore (never exported). Used for redaction tokens. */
object Keys {
    private const val ALIAS = "tovvy.redaction.v1"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build())
        return gen.generateKey()
    }

    fun digest(ns: String, value: String, chars: Int = 12): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(key()) }
        return mac.doFinal("$ns|$value".toByteArray()).joinToString("") { "%02x".format(it) }.take(chars)
    }

    /**
     * QA-36: event ids are keyed too. An unkeyed hash of the raw (unredacted) alert would let anyone holding the
     * uploads guess the redacted parts (last account digits, short codes) and check the guess against the id.
     */
    fun eventId(value: String): String = digest("evt", value, 32)
}
