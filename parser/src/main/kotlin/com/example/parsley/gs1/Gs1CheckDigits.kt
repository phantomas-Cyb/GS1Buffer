package com.example.parsley.gs1

/** GS1 check digit algorithms (General Specifications §7.9). */
object Gs1CheckDigits {

    /**
     * Standard GS1 mod-10 check digit, used by GTIN, SSCC, GLN, GSIN, GDTI, ...
     * The last digit of [digits] is the check digit. False for non-digit input or length < 2.
     */
    fun isValidMod10(digits: String): Boolean {
        if (digits.length < 2 || !digits.all { it in '0'..'9' }) return false
        return mod10CheckDigit(digits.dropLast(1)) == digits.last() - '0'
    }

    /** Check digit for [body] (the digits without the check digit). */
    fun mod10CheckDigit(body: String): Int {
        var sum = 0
        // Weights 3,1,3,1,... starting from the rightmost body digit.
        for ((i, c) in body.reversed().withIndex()) {
            sum += (c - '0') * if (i % 2 == 0) 3 else 1
        }
        return (10 - sum % 10) % 10
    }

    private const val CSET82 =
        "!\"%&'()*+,-./0123456789:;<=>?ABCDEFGHIJKLMNOPQRSTUVWXYZ_abcdefghijklmnopqrstuvwxyz"
    private const val CSET32 = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    private val PRIMES = intArrayOf(
        2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47, 53, 59, 61, 67, 71, 73, 79, 83, 89,
        97, 101, 103, 107, 109, 113, 127, 131, 137, 139, 149, 151, 157, 163, 167, 173, 179, 181,
        191, 193, 197, 199, 211, 223, 227, 229, 233, 239, 241, 251, 257, 263, 269, 271, 277, 281,
        283, 293, 307, 311, 313, 317, 331, 337, 347, 349, 353, 359, 367, 373, 379, 383, 389, 397,
        401, 409, 419, 421, 431, 433, 439, 443, 449, 457, 461, 463, 467, 479, 487, 491, 499, 503,
        509,
    )

    /**
     * GS1 alphanumeric check character pair (GMN, AI 8013 / 8014): the last two characters of
     * [data] are the check pair. Same algorithm as GS1's reference linter `lint_csumalpha`.
     */
    fun isValidCheckPair(data: String): Boolean {
        if (data.length < 2 || data.length > PRIMES.size + 2) return false
        val body = data.dropLast(2)
        var sum = 0
        for ((pos, c) in body.withIndex()) {
            val weight = CSET82.indexOf(c)
            if (weight < 0) return false
            sum += weight * PRIMES[body.length - 1 - pos]
        }
        sum %= 1021
        return data[data.length - 2] == CSET32[sum shr 5] && data.last() == CSET32[sum and 31]
    }
}
