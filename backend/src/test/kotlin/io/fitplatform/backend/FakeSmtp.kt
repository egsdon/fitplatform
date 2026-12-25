package io.fitplatform.backend

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

/** A mail server on this computer that takes everything and keeps it, or refuses while [down]. */
object FakeSmtp {
    data class Mail(val to: String, val text: String)

    val mails = CopyOnWriteArrayList<Mail>()

    @Volatile var down = false
    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val port: Int get() = socket.localPort

    init {
        Thread.ofVirtual().start { while (true) socket.accept().let { s -> Thread.ofVirtual().start { s.use(::talk) } } }
    }

    private fun talk(s: java.net.Socket) {
        val lines = s.getInputStream().bufferedReader()
        fun say(line: String) = s.getOutputStream().run { write("$line\r\n".toByteArray()); flush() }
        var to = ""
        say("220 test")
        while (true) {
            val line = lines.readLine() ?: return
            when {
                line.startsWith("RCPT") && down -> say("451 later")
                line.startsWith("RCPT") -> { to = line.substringAfter('<').substringBefore('>'); say("250 ok") }
                line == "DATA" -> {
                    say("354 go")
                    mails += Mail(to, generateSequence { lines.readLine() }.takeWhile { it != "." }.joinToString("\n"))
                    say("250 ok")
                }
                line == "QUIT" -> return say("221 bye")
                else -> say("250 ok")
            }
        }
    }

    /** The code in the newest mail to [email]. */
    fun code(email: String, after: Int = 0): String = Regex("Subject: (\\d{6}) ").find(last(email, after))!!.groupValues[1]

    /** The newest mail to [email] after its first [after], waiting a moment for one that is still on its way. */
    fun last(email: String, after: Int = 0): String {
        repeat(100) {
            mails.filter { it.to == email }.drop(after).lastOrNull()?.let { return it.text }
            Thread.sleep(50)
        }
        error("No mail to $email")
    }
}
