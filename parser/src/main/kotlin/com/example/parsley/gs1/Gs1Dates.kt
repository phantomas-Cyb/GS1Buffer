package com.example.parsley.gs1

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth

/** GS1 date handling (General Specifications §7.12). */
object Gs1Dates {

    /**
     * Resolves a 2-digit year with the GS1 sliding window: a YYMMDD date lies between 49 years
     * in the past and 50 years in the future relative to [reference].
     *
     * With current year YY: (data YY − current YY) ≥ 51 → previous century,
     * ≤ −50 → next century, otherwise this century.
     */
    fun resolveYear(yy: Int, reference: LocalDate): Int {
        require(yy in 0..99) { "yy out of range: $yy" }
        val current = reference.year
        val century = current - current % 100
        val diff = yy - current % 100
        return when {
            diff >= 51 -> century - 100 + yy
            diff <= -50 -> century + 100 + yy
            else -> century + yy
        }
    }

    /**
     * Parses YYMMDD. When [allowDayZero] is true (GS1 linter `yymmd0`), day `00` means the last
     * day of the month. Returns null for anything that is not a real calendar date.
     */
    fun parseYymmdd(value: String, reference: LocalDate, allowDayZero: Boolean): LocalDate? {
        if (value.length != 6 || !value.all { it in '0'..'9' }) return null
        val year = resolveYear(value.substring(0, 2).toInt(), reference)
        return toDate(year, value.substring(2, 4).toInt(), value.substring(4, 6).toInt(), allowDayZero)
    }

    /** Parses YYYYMMDD (GS1 linters `yyyymmdd` / `yyyymmd0`). */
    fun parseYyyymmdd(value: String, allowDayZero: Boolean): LocalDate? {
        if (value.length != 8 || !value.all { it in '0'..'9' }) return null
        return toDate(
            value.substring(0, 4).toInt(), value.substring(4, 6).toInt(),
            value.substring(6, 8).toInt(), allowDayZero,
        )
    }

    private fun toDate(year: Int, month: Int, day: Int, allowDayZero: Boolean): LocalDate? = try {
        if (day == 0) {
            if (allowDayZero) YearMonth.of(year, month).atEndOfMonth() else null
        } else {
            LocalDate.of(year, month, day)
        }
    } catch (_: DateTimeException) {
        null
    }
}
