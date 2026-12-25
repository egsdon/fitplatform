package io.fitplatform.backend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.TaskScheduler
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertTrue

class ScheduleTest : IntegrationTest() {

    @Autowired
    private lateinit var scheduler: TaskScheduler

    /** The world's weather takes minutes to download: activities from Garmin and intervals.icu arrive meanwhile. */
    @Test
    fun `a slow job doesn't hold up the others`() {
        val slowStarted = CountDownLatch(2)
        val slowMayEnd = CountDownLatch(1)
        val otherRan = CountDownLatch(1)
        val jobs = List(2) {
            scheduler.scheduleWithFixedDelay({ slowStarted.countDown(); slowMayEnd.await(30, TimeUnit.SECONDS) }, Duration.ofHours(1))
        } + scheduler.scheduleWithFixedDelay({ otherRan.countDown() }, Duration.ofHours(1))
        try {
            assertTrue(slowStarted.await(5, TimeUnit.SECONDS), "two slow jobs run side by side")
            assertTrue(otherRan.await(5, TimeUnit.SECONDS), "and a third isn't held up")
        } finally {
            slowMayEnd.countDown()
            jobs.forEach { it.cancel(false) }
        }
    }
}
