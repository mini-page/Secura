package com.secura.unitcalc.calculator

import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object UtilityTools {

    data class DateDiffResult(
        val years: Int,
        val months: Int,
        val days: Int,
        val totalDays: Long,
        val weeks: Long,
        val remainingDays: Long
    )

    data class BmiResult(
        val bmi: Double,
        val category: String,
        val healthyRangeKg: String
    )

    data class ZoneDisplay(
        val zoneId: String,
        val label: String,
        val timeText: String,
        val dateText: String
    )

    val popularZones = listOf(
        "Asia/Kolkata" to "Mumbai / New Delhi (IST)",
        "UTC" to "UTC (Coordinated)",
        "America/New_York" to "New York (EST/EDT)",
        "Europe/London" to "London (GMT/BST)",
        "Asia/Tokyo" to "Tokyo (JST)",
        "Asia/Dubai" to "Dubai (GST)",
        "Asia/Singapore" to "Singapore (SGT)"
    )

    fun dateDifference(start: LocalDate, end: LocalDate): DateDiffResult {
        val (from, to) = if (end.isBefore(start)) end to start else start to end
        val p = Period.between(from, to)
        val totalDays = ChronoUnit.DAYS.between(from, to)
        return DateDiffResult(
            years = p.years,
            months = p.months,
            days = p.days,
            totalDays = totalDays,
            weeks = totalDays / 7,
            remainingDays = totalDays % 7
        )
    }

    fun addDuration(base: LocalDate, years: Int, months: Int, days: Int, subtract: Boolean): LocalDate {
        val sign = if (subtract) -1L else 1L
        return base.plusYears(sign * years).plusMonths(sign * months).plusDays(sign * days)
    }

    fun formatZones(offsetHours: Float): List<ZoneDisplay> {
        val now = ZonedDateTime.now().plusMinutes((offsetHours * 60).toLong())
        val timeFmt = DateTimeFormatter.ofPattern("hh:mm a")
        val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d")
        return popularZones.map { (id, label) ->
            val zdt = now.withZoneSameInstant(ZoneId.of(id))
            ZoneDisplay(id, label, zdt.format(timeFmt), zdt.format(dateFmt))
        }
    }

    fun calculateBmi(heightCm: Double, weightKg: Double): BmiResult? {
        if (heightCm <= 0 || weightKg <= 0) return null
        val m = heightCm / 100.0
        val bmi = weightKg / (m * m)
        val rounded = kotlin.math.round(bmi * 10.0) / 10.0
        val category = when {
            rounded < 18.5 -> "Underweight"
            rounded < 25.0 -> "Normal Weight"
            rounded < 30.0 -> "Overweight"
            else -> "Obese"
        }
        val minKg = 18.5 * m * m
        val maxKg = 24.9 * m * m
        return BmiResult(rounded, category, "%.1f - %.1f kg".format(minKg, maxKg))
    }
}
