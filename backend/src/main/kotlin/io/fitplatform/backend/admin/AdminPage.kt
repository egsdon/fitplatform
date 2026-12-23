package io.fitplatform.backend.admin

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.http.MediaType
import org.springframework.web.servlet.function.RouterFunction
import org.springframework.web.servlet.function.RouterFunctions
import org.springframework.web.servlet.function.ServerResponse

/** The panel itself. The files say nothing secret: what it shows comes from the API, for admins only. */
@Configuration
class AdminPage {
    @Bean
    fun adminRoutes(): RouterFunction<ServerResponse> {
        val routes = RouterFunctions.route()
        for ((path, file, type) in listOf(
            Triple(AdminPaths.PAGE, "index.html", "html"),
            Triple("${AdminPaths.PAGE}/admin.css", "admin.css", "css"),
            Triple("${AdminPaths.PAGE}/admin.js", "admin.js", "javascript"),
        )) {
            val body = ClassPathResource("admin/$file").inputStream.bufferedReader().use { it.readText() }
            routes.GET(path) { ServerResponse.ok().contentType(MediaType("text", type, Charsets.UTF_8)).body(body) }
        }
        return routes.build()
    }
}
