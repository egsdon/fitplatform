package io.fitplatform.backend

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

/** The statements [what] sends to the database from this thread. */
fun asked(what: () -> Unit): List<String> {
    val logger = LoggerFactory.getLogger("org.springframework.jdbc.core.JdbcTemplate") as Logger
    val (level, additive) = logger.level to logger.isAdditive
    val list = ListAppender<ILoggingEvent>().apply { start() }
    logger.addAppender(list)
    logger.level = Level.DEBUG
    logger.isAdditive = false
    try {
        what()
    } finally {
        logger.detachAppender(list)
        logger.level = level
        logger.isAdditive = additive
    }
    val here = Thread.currentThread().name
    return list.list.toList().filter { it.threadName == here && "[" in it.formattedMessage }.map { it.formattedMessage }
}
