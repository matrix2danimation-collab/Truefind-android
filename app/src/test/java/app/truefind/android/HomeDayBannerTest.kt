package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeDayBannerTest {
    @Test fun allTwentyFourHours() {
        for (hour in 0..23) {
            val expected = when {
                hour < 5 || hour >= 18 -> HomeDayBanner.EVENING
                hour < 12 -> HomeDayBanner.MORNING
                else -> HomeDayBanner.AFTERNOON
            }
            assertEquals("hour $hour", expected, HomeDayBanner.atHour(hour))
        }
    }

    @Test fun originalDesignTitles() {
        assertEquals("First Light", HomeDayBanner.MORNING.title)
        assertEquals("Golden Hour", HomeDayBanner.AFTERNOON.title)
        assertEquals("Late Night Talks", HomeDayBanner.EVENING.title)
    }
}
