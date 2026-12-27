package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** Only on the JVM, where a test can change the zone of the device. */
class CurrentMealTimeZoneTest {
    private val original = TimeZone.getDefault()

    @AfterTest fun tearDown() = TimeZone.setDefault(original)

    @Test
    fun zoneChangedWhileObserved_isTheMealAtTheNewLocalTime() = runTest {
        val breakfast = meal("Breakfast", from = 7, until = 9)
        val dinner = meal("Dinner", from = 18, until = 20)
        val clock =
            object : Clock {
                override fun now() = Instant.parse("2026-01-10T22:30:00Z")
            }
        val observed = mutableListOf<MealOnDay>()

        // 19:30 in Sao Paulo, and already 07:30 of the next day in Tokyo.
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"))
        backgroundScope.launch {
            MealPlan(listOf(breakfast, dinner)).observeCurrentMeal(clock).collect { observed += it }
        }
        delay(1.seconds)
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        delay(1.minutes)

        assertEquals(
            listOf(
                MealOnDay(LocalDate(2026, 1, 10), dinner),
                MealOnDay(LocalDate(2026, 1, 11), breakfast),
            ),
            observed,
        )
    }
}
