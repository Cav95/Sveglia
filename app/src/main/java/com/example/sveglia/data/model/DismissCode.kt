package com.example.sveglia.data.model

/** How the dismiss code is presented: a scanned barcode/QR code or an NFC tag. */
enum class DismissCodeType { BARCODE, NFC }

/**
 * The single code that must be presented to dismiss an alarm. Only one code is registered at a
 * time: registering a barcode replaces an NFC tag and vice versa.
 *
 * Two codes are equal only if both [type] and [value] match, so a barcode whose text happens to
 * look like an NFC tag id never dismisses an alarm protected by that tag.
 *
 * Build instances with [of], [barcode] or [nfcTag]: they normalize the value.
 */
data class DismissCode private constructor(
    val type: DismissCodeType,
    val value: String
) {
    companion object {
        /** Returns null if [rawValue] is blank. */
        fun of(type: DismissCodeType, rawValue: String): DismissCode? {
            val trimmed = rawValue.trim()
            if (trimmed.isEmpty()) return null
            val normalized = when (type) {
                DismissCodeType.BARCODE -> trimmed
                DismissCodeType.NFC -> trimmed.uppercase()
            }
            return DismissCode(type, normalized)
        }

        fun barcode(rawValue: String): DismissCode? = of(DismissCodeType.BARCODE, rawValue)

        /**
         * Uses the tag's hardware identifier (UID), e.g. `04:A2:3B:1C`, which identifies the
         * physical tag. Returns null for a tag without an identifier.
         */
        fun nfcTag(tagId: ByteArray?): DismissCode? {
            if (tagId == null || tagId.isEmpty()) return null
            return of(DismissCodeType.NFC, tagId.joinToString(":") { "%02X".format(it) })
        }
    }
}

/**
 * Returns this code if it can be checked on this device, or null if it can't. An NFC tag
 * registered on a phone without NFC (for example after restoring a backup) must not make the
 * alarm impossible to turn off.
 */
fun DismissCode?.enforceable(nfcSupported: Boolean): DismissCode? =
    this?.takeIf { it.type != DismissCodeType.NFC || nfcSupported }
