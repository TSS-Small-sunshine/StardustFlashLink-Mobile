package top.tssplus.stardustflashlink.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用 Android Keystore 里的 AES-256-GCM 主密钥加密单条字符串，密文再进 SharedPreferences。
 *
 * 为什么不用 androidx.security:security-crypto：项目硬约束是不引第三方（含 Jetpack 封装）库，
 * 而平台自带的 Keystore 就够——密钥永不离开 TEE，落盘只有密文。
 * 威胁模型是「设备丢失 / 被别的手工翻」：拿到 config 目录也解不出密码。
 *
 * 只给密码这类秘密用；网关、账号仍明文（不是秘密，排查时还得能看见）。
 */
class SecurePrefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("secrets", Context.MODE_PRIVATE)

    /** 空串视为「删除」：免得密码被存成「加密后的空串」，isConfigured 也跟着失效。 */
    fun putString(key: String, value: String) {
        if (value.isEmpty()) {
            remove(key)
            return
        }
        try {
            sp.edit().putString(key, encrypt(value)).apply()
        } catch (t: Throwable) {
            // 加密失败（Keystore 被系统清掉 / 硬件异常）绝不能退回明文落盘；
            // 也不能让配置页崩。清掉旧条目，让 isConfigured 如实变成 false，用户重填。
            sp.edit().remove(key).apply()
        }
    }

    /**
     * 解不开一律返回空串并顺手删掉坏条目。
     * 换机恢复备份、系统重置 Keystore 都会让主密钥失效，旧密文永远解不了，
     * 留着只会每次读配置都白抛一次异常。
     */
    fun getString(key: String): String {
        val raw = try {
            sp.getString(key, null)
        } catch (t: Throwable) {
            null
        } ?: return ""
        if (raw.isEmpty()) return ""
        return try {
            decrypt(raw)
        } catch (t: Throwable) {
            sp.edit().remove(key).apply()
            ""
        }
    }

    fun remove(key: String) {
        sp.edit().remove(key).apply()
    }

    /** 密文格式："v1:" + Base64(iv) + ":" + Base64(密文)。v1 是给将来换算法/加 AAD 留的识别位。 */
    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return VERSION + ":" +
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    private fun decrypt(raw: String): String {
        val parts = raw.split(':')
        require(parts.size == 3 && parts[0] == VERSION) { "密文格式不认识" }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM)
        // GCM tag 128 bit；IV 是加密时随机生成的，跟密文一起存。
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val VERSION = "v1"
        private const val TAG_BITS = 128
        private const val KEY_ALIAS = "sfl_master_key"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"

        /**
         * 懒加载主密钥。
         * @Synchronized 防并发生成：两个线程同时看到「没有 key」会有一个在 generateKey 时
         * 抛「alias 已存在」。只在读写密码时调用，频率低，不做额外缓存。
         */
        @Synchronized
        private fun masterKey(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
                ?.let { return it.secretKey }

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    // 不要求解锁才可用：常驻服务要在息屏/开机后自己登录，绑用户认证会直接失败。
                    .setUserAuthenticationRequired(false)
                    .build(),
            )
            return generator.generateKey()
        }
    }
}
