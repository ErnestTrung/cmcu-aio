package com.ernestnguyen.cmcu.elearning.data

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The website's scripts end every checksum with this. */
private const val CHECKSUM_SALT = "9iNSgiCQXibcDrCR"

/**
 * The checksum the website sends beside progress saves and heartbeats: the values joined with
 * `|`, the salt on the end, MD5'd, in upper-case hex. Nulls join as nothing, as in JavaScript.
 */
internal fun checksum(vararg parts: Any?): String {
    val text = (parts.map { it?.toString().orEmpty() } + CHECKSUM_SALT).joinToString("|")
    return MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02X".format(it) }
}

private val ISO_MILLIS = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** As JavaScript's `Date.toISOString()` writes it, milliseconds always included: the checksums cover the exact text. */
internal fun isoMillis(instant: Instant): String = ISO_MILLIS.format(instant)
