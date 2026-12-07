package ca.zeezaglobal.gymsuitapp.data

import android.content.Context
import java.time.Year

enum class Sex { MALE, FEMALE }

data class BodyProfile(val heightCm: Double, val birthYear: Int, val sex: Sex) {
    val age: Int get() = Year.now().value - birthYear
}

/**
 * Body metrics ESTIMATED from weight, height, age and sex. The Tracky scale
 * only sends weight, so none of these are measured. Each formula is a
 * published population equation:
 *
 *  - Body fat %: Deurenberg et al. 1991, Br J Nutr 65:105
 *      1.20 x BMI + 0.23 x age - 10.8 x (1 if male) - 5.4
 *  - Body water: Watson et al. 1980, Am J Clin Nutr 33:27
 *  - Basal metabolic rate: Mifflin-St Jeor 1990, Am J Clin Nutr 51:241
 *
 * Visceral fat has no usable formula from these inputs, so it is not estimated.
 */
data class BodyComposition(
    val bmi: Double,
    val bodyFatPercent: Double,
    val fatMassKg: Double,
    val leanMassKg: Double,
    val bodyWaterPercent: Double,
    val bmrKcal: Int,
    val healthyWeightKg: ClosedFloatingPointRange<Double>
) {
    val bmiCategory: String
        get() = when {
            bmi < 18.5 -> "Underweight"
            bmi < 25 -> "Healthy"
            bmi < 30 -> "Overweight"
            else -> "Obese"
        }

    companion object {
        fun estimate(kg: Double, profile: BodyProfile): BodyComposition {
            val m = profile.heightCm / 100
            val bmi = kg / (m * m)
            val male = profile.sex == Sex.MALE
            val age = profile.age.toDouble()

            val fatPercent = (1.20 * bmi + 0.23 * age - (if (male) 10.8 else 0.0) - 5.4)
                .coerceIn(3.0, 60.0)
            val fatKg = kg * fatPercent / 100

            val waterLitres = if (male) {
                2.447 - 0.09516 * age + 0.1074 * profile.heightCm + 0.3362 * kg
            } else {
                -2.097 + 0.1069 * profile.heightCm + 0.2466 * kg
            }

            val bmr = 10 * kg + 6.25 * profile.heightCm - 5 * age + if (male) 5 else -161

            return BodyComposition(
                bmi = bmi,
                bodyFatPercent = fatPercent,
                fatMassKg = fatKg,
                leanMassKg = kg - fatKg,
                bodyWaterPercent = waterLitres / kg * 100, // 1 L of body water ~ 1 kg
                bmrKcal = Math.round(bmr).toInt(),
                healthyWeightKg = 18.5 * m * m..24.9 * m * m
            )
        }
    }
}

/**
 * Height and birth year are shared with workout onboarding; sex is only
 * needed here. Estimates are shown only once the user has confirmed the
 * profile (choosing a sex saves it), so onboarding defaults are never
 * silently used.
 */
class BodyProfileStore(context: Context) {
    private val onboarding = WorkoutOnboardingStore(context)
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun sex(): Sex? =
        prefs.getString(KEY_SEX, null)?.let { runCatching { Sex.valueOf(it) }.getOrNull() }

    fun load(): BodyProfile? = sex()?.let { BodyProfile(onboarding.heightCm, onboarding.birthYear, it) }

    /** Current values, for pre-filling the profile form. */
    fun draft(): Triple<Double, Int, Sex?> = Triple(onboarding.heightCm, onboarding.birthYear, sex())

    fun save(profile: BodyProfile) {
        onboarding.heightCm = profile.heightCm
        onboarding.birthYear = profile.birthYear
        prefs.edit().putString(KEY_SEX, profile.sex.name).apply()
    }

    private companion object {
        const val PREFS = "gymsuit_body_profile"
        const val KEY_SEX = "sex"
    }
}
