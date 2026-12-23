package io.fitplatform.backend.admin

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import kotlin.time.Instant
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** The last warnings and errors of the server's log, for the admin panel. In memory: a restart begins again. */
@Component
class Problems : AppenderBase<ILoggingEvent>() {
    private val last = ArrayDeque<AdminProblemDto>()

    fun all(): List<AdminProblemDto> = synchronized(last) { last.toList() }

    override fun append(event: ILoggingEvent) {
        if (!event.level.isGreaterOrEqual(Level.WARN)) return
        // What went wrong by its kind only: its own words may hold what someone sent.
        val text = listOfNotNull(event.formattedMessage, event.throwableProxy?.className?.substringAfterLast('.')).joinToString(": ").take(LONGEST)
        val problem = AdminProblemDto(Instant.fromEpochMilliseconds(event.timeStamp), event.level == Level.ERROR, event.loggerName.substringAfterLast('.'), text)
        synchronized(last) {
            last.addFirst(problem)
            if (last.size > KEPT) last.removeLast()
        }
    }

    @PostConstruct
    fun listen() {
        context = LoggerFactory.getILoggerFactory() as LoggerContext
        start()
        root().addAppender(this)
    }

    @PreDestroy
    fun leave() {
        root().detachAppender(this)
        stop()
    }

    private fun root() = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger

    private companion object {
        const val KEPT = 50
        const val LONGEST = 300
    }
}
