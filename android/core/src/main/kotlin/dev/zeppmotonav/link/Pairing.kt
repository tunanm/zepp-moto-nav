package dev.zeppmotonav.link

import java.security.MessageDigest

/**
 * App khác trên cùng điện thoại cũng gọi được 127.0.0.1, mà gói dẫn đường có tên đường.
 * Side Service tự sinh một mã rồi gửi kèm mọi yêu cầu. Mã đầu tiên được nhớ lại, mã khác bị từ chối.
 */
class Pairing(private val load: () -> String?, private val save: (String) -> Unit) {
    @Synchronized
    fun check(key: String?): Boolean {
        if (key == null || !key.matches(KEY)) return false
        val known = load()
        if (known == null) {
            save(key)
            return true
        }
        return MessageDigest.isEqual(known.toByteArray(), key.toByteArray())
    }

    private companion object {
        val KEY = Regex("[a-z0-9]{16,64}")
    }
}
