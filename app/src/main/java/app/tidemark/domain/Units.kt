package app.tidemark.domain

import kotlin.math.floor
import kotlin.math.roundToInt

enum class WeightUnit { KG, LB, ST }
enum class HeightUnit { CM, IN, FT }
enum class FluidUnit { ML, FL_OZ }

/**
 * Unit conversions. Storage is always kg, inches and ml; everything here is display/input only.
 * Constants are exact definitions (international pound, US customary fluid ounce).
 */
object Units {
    const val KG_PER_LB = 0.45359237
    const val LB_PER_STONE = 14.0
    const val CM_PER_IN = 2.54
    const val ML_PER_FL_OZ = 29.5735295625

    fun kgToLb(kg: Double) = kg / KG_PER_LB
    fun lbToKg(lb: Double) = lb * KG_PER_LB
    fun kgToStone(kg: Double) = kgToLb(kg) / LB_PER_STONE
    fun stoneToKg(st: Double) = lbToKg(st * LB_PER_STONE)

    fun kgTo(unit: WeightUnit, kg: Double): Double = when (unit) {
        WeightUnit.KG -> kg
        WeightUnit.LB -> kgToLb(kg)
        WeightUnit.ST -> kgToStone(kg)
    }

    fun toKg(unit: WeightUnit, value: Double): Double = when (unit) {
        WeightUnit.KG -> value
        WeightUnit.LB -> lbToKg(value)
        WeightUnit.ST -> stoneToKg(value)
    }

    /** Splits a weight into whole stones and remaining pounds (pounds rounded to 0.1). */
    fun kgToStoneLb(kg: Double): Pair<Int, Double> {
        val totalLb = kgToLb(kg)
        var st = floor(totalLb / LB_PER_STONE).toInt()
        var lb = ((totalLb - st * LB_PER_STONE) * 10).roundToInt() / 10.0
        if (lb >= LB_PER_STONE) { st += 1; lb -= LB_PER_STONE }
        return st to lb
    }

    fun stoneLbToKg(stone: Int, lb: Double) = lbToKg(stone * LB_PER_STONE + lb)

    fun inchesToCm(inches: Double) = inches * CM_PER_IN
    fun cmToInches(cm: Double) = cm / CM_PER_IN

    /** Splits inches into feet and remaining inches (inches rounded to 0.1). */
    fun inchesToFeetInches(inches: Double): Pair<Int, Double> {
        var ft = floor(inches / 12).toInt()
        var rest = ((inches - ft * 12) * 10).roundToInt() / 10.0
        if (rest >= 12) { ft += 1; rest -= 12 }
        return ft to rest
    }

    fun mlTo(unit: FluidUnit, ml: Double) = if (unit == FluidUnit.ML) ml else ml / ML_PER_FL_OZ
    fun toMl(unit: FluidUnit, value: Double) = if (unit == FluidUnit.ML) value else value * ML_PER_FL_OZ

    /** Body-mass index from kg and inches. Returns null when inputs are missing or implausible. */
    fun bmi(weightKg: Double?, heightInches: Double?): Double? {
        if (weightKg == null || heightInches == null || weightKg <= 0 || heightInches <= 0) return null
        val m = inchesToCm(heightInches) / 100
        return weightKg / (m * m)
    }
}
