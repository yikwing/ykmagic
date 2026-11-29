package com.yikwing.extension.util

import java.security.MessageDigest

/**
 * 常用消息摘要算法工具（MD5 / SHA-1 / SHA-256）。
 *
 * 安全相关场景请优先使用 [SHA256]；[MD5] 与 [SHA1] 仅用于兼容历史协议或非安全校验。
 */
object DigestUtils {
    const val MD5 = "MD5"
    const val SHA1 = "SHA-1"
    const val SHA256 = "SHA-256"

    private val colonUpperHexFormat =
        HexFormat {
            upperCase = true
            bytes.byteSeparator = ":"
        }

    /**
     * @param str 待计算的文本（UTF-8 编码）
     * @param algorithm 算法
     */
    fun crypto(
        str: String,
        algorithm: String,
    ): String = crypto(str.toByteArray(Charsets.UTF_8), algorithm)

    /**
     * 小写十六进制摘要
     */
    fun crypto(
        buffer: ByteArray,
        algorithm: String,
    ): String =
        MessageDigest
            .getInstance(algorithm)
            .digest(buffer)
            .toHexString()

    /**
     * 大写并以 `:` 分隔的十六进制摘要
     */
    fun crypto2capital(
        buffer: ByteArray,
        algorithm: String,
    ): String =
        MessageDigest
            .getInstance(algorithm)
            .digest(buffer)
            .toHexString(colonUpperHexFormat)
}
