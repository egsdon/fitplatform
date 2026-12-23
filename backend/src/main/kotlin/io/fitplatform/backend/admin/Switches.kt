package io.fitplatform.backend.admin

import jakarta.annotation.PostConstruct
import java.util.concurrent.ConcurrentHashMap
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** What an admin can turn on and off while the server runs. */
enum class Switch {
    OPEN_SIGN_UP,
    PLUS_REQUIRED,

    /** Everyone's codes let someone new in, not only the owner's. */
    ALL_INVITE,

    /** Writing under runs. On unless turned off. */
    COMMENTS,
}

/** In memory after the first look: one server. */
@Component
class Switches(private val jdbc: JdbcClient) {
    private val set = ConcurrentHashMap<Switch, Boolean>()

    @PostConstruct
    fun load() {
        jdbc.sql("select name, is_on from server_switch").query { rs, _ -> rs.getString("name") to rs.getBoolean("is_on") }.list()
            .forEach { (name, on) -> Switch.entries.firstOrNull { it.name == name }?.let { set[it] = on } }
    }

    /** What an admin chose, or null: then the server's own setting counts. */
    fun of(switch: Switch): Boolean? = set[switch]

    fun turn(switch: Switch, on: Boolean) {
        jdbc.sql("insert into server_switch (name, is_on) values (:n, :on) on conflict (name) do update set is_on = excluded.is_on").param("n", switch.name).param("on", on).update()
        set[switch] = on
    }
}
