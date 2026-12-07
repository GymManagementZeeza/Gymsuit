package ca.zeezaglobal.gymsuitapp.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Year

class BodyCompositionTest {

    private fun profile(sex: Sex) = BodyProfile(heightCm = 175.0, birthYear = Year.now().value - 30, sex = sex)

    @Test
    fun maleEstimatesMatchPublishedFormulas() {
        val c = BodyComposition.estimate(91.4, profile(Sex.MALE))
        val bmi = 91.4 / (1.75 * 1.75) // 29.84
        assertEquals(bmi, c.bmi, 1e-9)
        assertEquals("Overweight", c.bmiCategory)
        // Deurenberg: 1.2 x BMI + 0.23 x 30 - 10.8 - 5.4
        assertEquals(1.2 * bmi + 6.9 - 16.2, c.bodyFatPercent, 1e-9)
        assertEquals(91.4, c.fatMassKg + c.leanMassKg, 1e-9)
        // Watson: 2.447 - 0.09516 x 30 + 0.1074 x 175 + 0.3362 x 91.4 = 49.12 L
        assertEquals(49.122, c.bodyWaterPercent * 91.4 / 100, 0.01)
        // Mifflin-St Jeor: 914 + 1093.75 - 150 + 5
        assertEquals(1863, c.bmrKcal)
        assertEquals(56.66, c.healthyWeightKg.start, 0.01)
        assertEquals(76.26, c.healthyWeightKg.endInclusive, 0.01)
    }

    @Test
    fun femaleUsesFemaleTerms() {
        val c = BodyComposition.estimate(60.0, profile(Sex.FEMALE))
        val bmi = 60.0 / (1.75 * 1.75)
        assertEquals(1.2 * bmi + 6.9 - 5.4, c.bodyFatPercent, 1e-9)
        assertEquals(600 + 1093.75 - 150 - 161, c.bmrKcal.toDouble(), 0.5)
    }
}
