package com.zachery.omnidevient.absorb.parity

import java.security.MessageDigest
import java.util.Base64
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * DEVTOOLS OFFLINE CORE — DevToys-class offline tools + manifest/
 * component inspection logic (parity row O13 DevTools PARTIAL:
 * read-only subset, none of 57 offline tools). No network, ever.
 * JWT decode (no verify claim), hashes, cron next-fire, JSON
 * validate/pretty, UUID, base64, timestamp, color, regex test,
 * component exported-risk audit.
 */
object DevToolsOfflineCore {

    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    fun md5Hex(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    fun base64Encode(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
    fun base64Decode(text: String): String? = try {
        String(Base64.getDecoder().decode(text.trim()), Charsets.UTF_8)
    } catch (e: Exception) { null }

    data class JwtParts(val headerJson: String, val payloadJson: String,
                        val signaturePresent: Boolean, val expiresAtSec: Long?)
    /** Decode only — signature NOT verified, stated in the type. */
    fun decodeJwt(token: String): JwtParts? {
        val parts = token.trim().split(".")
        if (parts.size != 3) return null
        fun dec(s: String): String? = try {
            String(Base64.getUrlDecoder().decode(s.padEnd((s.length + 3) / 4 * 4, '=')), Charsets.UTF_8)
        } catch (e: Exception) { null }
        val header = dec(parts[0]) ?: return null
        val payload = dec(parts[1]) ?: return null
        val exp = Regex(""""exp"\s*:\s*(\d+)""").find(payload)?.groupValues?.get(1)?.toLongOrNull()
        return JwtParts(header, payload, parts[2].isNotEmpty(), exp)
    }
    fun jwtExpired(jwt: JwtParts, nowSec: Long): Boolean =
        jwt.expiresAtSec != null && nowSec >= jwt.expiresAtSec

    // ---- cron (5-field) next fire, minute resolution, UTC ----
    private fun fieldMatches(field: String, value: Int, min: Int, max: Int): Boolean {
        return field.split(",").any { part ->
            val stepParts = part.split("/")
            val step = stepParts.getOrNull(1)?.toIntOrNull() ?: 1
            val range = stepParts[0]
            val (lo, hi) = when {
                range == "*" -> min to max
                "-" in range -> range.split("-").let { it[0].toInt() to it[1].toInt() }
                else -> range.toInt() to range.toInt()
            }
            value in lo..hi && (value - lo) % step == 0
        }
    }
    /** Next fire strictly after [fromEpochSec]; null if invalid / none in a year. */
    fun cronNext(expr: String, fromEpochSec: Long): Long? {
        val f = expr.trim().split(Regex("""\s+"""))
        if (f.size != 5) return null
        return try {
            var t = LocalDateTime.ofEpochSecond(fromEpochSec, 0, ZoneOffset.UTC)
                .withSecond(0).withNano(0).plusMinutes(1)
            val limit = t.plusDays(366)
            while (t.isBefore(limit)) {
                val dow = t.dayOfWeek.value % 7 // Sunday=0
                if (fieldMatches(f[0], t.minute, 0, 59) && fieldMatches(f[1], t.hour, 0, 23) &&
                    fieldMatches(f[2], t.dayOfMonth, 1, 31) && fieldMatches(f[3], t.monthValue, 1, 12) &&
                    fieldMatches(f[4], dow, 0, 6))
                    return t.toEpochSecond(ZoneOffset.UTC)
                t = t.plusMinutes(1)
            }
            null
        } catch (e: Exception) { null }
    }

    // ---- JSON validate + pretty (recursive descent, no library) ----
    sealed class JsonResult {
        data class Ok(val pretty: String) : JsonResult()
        data class Bad(val position: Int, val reason: String) : JsonResult()
    }
    fun jsonPretty(input: String): JsonResult {
        var i = 0
        fun err(reason: String) = JsonResult.Bad(i, reason)
        fun skipWs() { while (i < input.length && input[i].isWhitespace()) i++ }
        fun parseValue(depth: Int): String? {
            skipWs(); if (i >= input.length) return null
            return when (input[i]) {
                '{' -> {
                    i++; val items = mutableListOf<String>(); skipWs()
                    if (i < input.length && input[i] == '}') { i++; return "{}" }
                    while (true) {
                        skipWs(); val key = parseValue(depth + 1) ?: return null
                        if (!key.startsWith("\"")) return null
                        skipWs(); if (i >= input.length || input[i] != ':') return null; i++
                        val value = parseValue(depth + 1) ?: return null
                        items += "  ".repeat(depth + 1) + "$key: $value"
                        skipWs()
                        if (i < input.length && input[i] == ',') { i++; continue }
                        if (i < input.length && input[i] == '}') { i++; break }
                        return null
                    }
                    "{\n" + items.joinToString(",\n") + "\n" + "  ".repeat(depth) + "}"
                }
                '[' -> {
                    i++; val items = mutableListOf<String>(); skipWs()
                    if (i < input.length && input[i] == ']') { i++; return "[]" }
                    while (true) {
                        val value = parseValue(depth + 1) ?: return null
                        items += "  ".repeat(depth + 1) + value
                        skipWs()
                        if (i < input.length && input[i] == ',') { i++; continue }
                        if (i < input.length && input[i] == ']') { i++; break }
                        return null
                    }
                    "[\n" + items.joinToString(",\n") + "\n" + "  ".repeat(depth) + "]"
                }
                '"' -> {
                    val start = i; i++
                    while (i < input.length) {
                        if (input[i] == '\\') { i += 2; continue }
                        if (input[i] == '"') { i++; return input.substring(start, i) }
                        i++
                    }
                    null
                }
                else -> {
                    val start = i
                    while (i < input.length && input[i] !in ",}] \t\n\r") i++
                    val tok = input.substring(start, i)
                    if (tok in setOf("true", "false", "null") || tok.toDoubleOrNull() != null) tok else null
                }
            }
        }
        val pretty = parseValue(0) ?: return err("invalid JSON")
        skipWs()
        return if (i == input.length) JsonResult.Ok(pretty) else err("trailing content")
    }

    fun uuidV4(randomBytes: ByteArray): String {
        require(randomBytes.size >= 16)
        val b = randomBytes.copyOf(16)
        b[6] = ((b[6].toInt() and 0x0F) or 0x40).toByte()
        b[8] = ((b[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = b.joinToString("") { "%02x".format(it) }
        return "${hex.substring(0,8)}-${hex.substring(8,12)}-${hex.substring(12,16)}-" +
               "${hex.substring(16,20)}-${hex.substring(20)}"
    }
    fun hexToRgb(hex: String): Triple<Int, Int, Int>? {
        val h = hex.trim().removePrefix("#")
        if (h.length != 6 || h.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
        return Triple(h.substring(0,2).toInt(16), h.substring(2,4).toInt(16), h.substring(4,6).toInt(16))
    }
    fun regexMatches(pattern: String, text: String): Result<List<String>> = try {
        Result.success(Regex(pattern).findAll(text).map { it.value }.toList())
    } catch (e: Exception) { Result.failure(e) }
    fun epochToIso(epochSec: Long): String =
        LocalDateTime.ofEpochSecond(epochSec, 0, ZoneOffset.UTC).toString() + "Z"

    // ---- component exported-risk audit (App Manager depth) ----
    data class ComponentInfo(val name: String, val kind: String, val exported: Boolean,
                             val permission: String?, val enabled: Boolean)
    fun componentRisks(components: List<ComponentInfo>): List<String> =
        components.filter { it.exported && it.enabled && it.permission.isNullOrBlank() }
            .map { "${it.kind} ${it.name}: exported with no permission guard" }
    /** Intent playground guard: dangerous actions need confirm. */
    fun intentNeedsConfirm(action: String, dataScheme: String?): Boolean =
        action in setOf("android.intent.action.CALL", "android.intent.action.SENDTO",
            "android.settings.APPLICATION_DETAILS_SETTINGS") ||
            dataScheme in setOf("tel", "sms", "smsto")
}
