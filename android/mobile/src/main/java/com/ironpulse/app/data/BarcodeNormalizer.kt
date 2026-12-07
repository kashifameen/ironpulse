package com.ironpulse.app.data

/**
 * GS1 barcode normalizer & check-digit validator for retail food barcodes:
 * - EAN-13 (13 digits, UK/EU/Global standard)
 * - UPC-A (12 digits, US/Canada standard)
 * - EAN-8 (8 digits, small packaging)
 * - UPC-E (8 digits compressed -> expands to official 12-digit UPC-A!)
 * - GTIN-14 (14 digits)
 */
object BarcodeNormalizer {

    /** Strips non-ASCII-digits cleanly. */
    fun cleanDigits(raw: String): String = raw.trim().filter { it in '0'..'9' }

    private fun containsDisallowedBarcodeChars(raw: String): Boolean =
        raw.any { it.isLetter() || it == '/' || it == ':' || (it.isDigit() && it !in '0'..'9') }

    private fun hasValidGs1Checksum(digits: String): Boolean {
        if (digits.length !in setOf(8, 12, 13, 14)) return false
        if (digits.all { it == '0' }) return false
        val payload = digits.dropLast(1)
        val expectedCheck = digits.last() - '0'
        var sum = 0
        // Weight 3, 1, 3, 1 ... from right to left on payload
        for (i in payload.indices) {
            val digit = payload[payload.length - 1 - i] - '0'
            sum += if (i % 2 == 0) digit * 3 else digit
        }
        val computed = (10 - (sum % 10)) % 10
        return computed == expectedCheck
    }

    /**
     * Official GS1 check-digit validation for EAN-8 (8), UPC-E (8), UPC-A (12), EAN-13 (13), and GTIN-14 (14).
     * Rejects strings containing embedded letters/URL text or lengths outside {8, 12, 13, 14}.
     */
    fun isValidGtinCheckDigit(raw: String): Boolean {
        if (containsDisallowedBarcodeChars(raw)) return false
        val d = cleanDigits(raw)
        if (d.length !in setOf(8, 12, 13, 14)) return false
        if (d.length == 8) {
            return hasValidGs1Checksum(d) || expandUpcEtoUpcA(d) != null
        }
        return hasValidGs1Checksum(d)
    }

    /**
     * Expands an 8-digit UPC-E barcode (starting with 0 or 1) into its official 12-digit UPC-A equivalent.
     * Example: "04252614" -> "042100005264"
     */
    fun expandUpcEtoUpcA(raw: String): String? {
        if (containsDisallowedBarcodeChars(raw)) return null
        val d = cleanDigits(raw)
        if (d.length != 8) return null
        val ns = d[0]
        if (ns != '0' && ns != '1') return null
        val d1 = d[1]
        val d2 = d[2]
        val d3 = d[3]
        val d4 = d[4]
        val d5 = d[5]
        val d6 = d[6]
        val check = d[7]

        val body = when (d6) {
            '0', '1', '2' -> "$ns$d1$d2${d6}0000$d3$d4$d5"
            '3' -> "$ns$d1$d2$d3" + "00000$d4$d5"
            '4' -> "$ns$d1$d2$d3$d4" + "00000$d5"
            else -> "$ns$d1$d2$d3$d4$d5" + "0000$d6"
        }
        val expanded = "$body$check"
        return if (hasValidGs1Checksum(expanded)) expanded else null
    }

    /**
     * Generates an ordered, deduplicated list of barcode variants to check across UK/EU/US databases.
     * Handles EAN-13 <-> UPC-A leading-zero equivalence and UPC-E expansion automatically.
     */
    fun candidateBarcodes(raw: String): List<String> {
        val clean = cleanDigits(raw)
        if (clean.length < 6) return emptyList()
        val out = LinkedHashSet<String>()
        out.add(clean)

        when (clean.length) {
            8 -> {
                expandUpcEtoUpcA(clean)?.let { upcA ->
                    out.add(upcA)
                    out.add("0$upcA")
                }
            }
            12 -> {
                // UPC-A -> 13-digit EAN-13 equivalent
                out.add("0$clean")
            }
            13 -> {
                // 0-prefixed EAN-13 -> 12-digit UPC-A equivalent (used by US databases)
                if (clean.startsWith("0")) {
                    out.add(clean.substring(1))
                }
            }
            14 -> {
                if (clean.startsWith("0")) {
                    val ean13 = clean.substring(1)
                    out.add(ean13)
                    if (ean13.startsWith("0")) out.add(ean13.substring(1))
                }
            }
        }
        return out.toList()
    }

    /** Formats any UPC-E / EAN-8 / UPC-A / EAN-13 barcode as a 13-digit GTIN-13 (required by FatSecret). */
    fun toGtin13(raw: String): String {
        val clean = cleanDigits(raw)
        if (clean.isEmpty()) return ""
        val base = if (clean.length == 8) expandUpcEtoUpcA(clean) ?: clean else clean
        return when {
            base.length == 13 -> base
            base.length < 13 -> base.padStart(13, '0')
            base.length == 14 && base.startsWith("0") -> base.substring(1)
            else -> base
        }
    }

    /** Returns true if two barcodes refer to the same physical GTIN ignoring leading zeros. */
    fun matchesSameGtin(a: String, b: String): Boolean {
        val candsA = candidateBarcodes(a).map { it.trimStart('0') }.filter { it.isNotEmpty() }.toSet()
        val candsB = candidateBarcodes(b).map { it.trimStart('0') }.filter { it.isNotEmpty() }.toSet()
        if (candsA.isEmpty() || candsB.isEmpty()) return false
        return candsA.any { it in candsB }
    }
}
