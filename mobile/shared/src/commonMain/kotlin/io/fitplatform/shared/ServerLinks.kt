package io.fitplatform.shared

import io.fitplatform.contracts.api.ApiPaths

/** Addresses of web pages on this app's server, for people without the app. */
internal object ServerLinks {
    /** Set at the start, like the map's. */
    var server = ""

    fun invite(code: String) = server.trimEnd('/') + ApiPaths.invitePage(code)
    fun watch(token: String) = server.trimEnd('/') + ApiPaths.watchPage(token)
}
