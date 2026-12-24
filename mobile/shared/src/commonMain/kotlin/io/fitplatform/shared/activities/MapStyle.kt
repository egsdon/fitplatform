package io.fitplatform.shared.activities

import io.fitplatform.contracts.api.ApiPaths

/**
 * The app's own map: streets, parks and water in the app's dusk colours and nothing else, so the route is what one sees. Drawn
 * from the app's own server (infra/map/build.py), which sends the phone to VersaTiles (versatiles.org) for places it doesn't
 * have. Both are OpenStreetMap's data in the Shortbread layout, which asks for no credit of its own. Wherever a map can't load (offline included) the route is drawn on plain ground instead.
 */
internal object MapStyle {
    /** Whose data the map is drawn from: its licence asks for the name beside the map, where it may fade ([MapCredit]). */
    const val CREDIT = "Map data from OpenStreetMap"
    const val CREDIT_URL = "https://www.openstreetmap.org/copyright"

    /** The app's server, which has the map of some countries itself and sends the phone elsewhere for the rest. Set at start. */
    var server: String = ""

    /** For pictures of the map: no names, and no fonts to fetch for them. */
    val PLAIN: String by lazy { style(names = false) }

    /** The lowest layer of names, to put areas under. */
    const val FIRST_NAMES = "street-names"

    /** For the map one can move and zoom, where the streets' and places' names help. */
    val NAMED: String by lazy { style(names = true) }

    /** The town from above: its streets a little lighter, and its houses, as [HOUSES] to put lines under. */
    val TOWN: String by lazy { style(names = false, town = true) }
    const val HOUSES = "houses"

    private fun width(vararg stops: Pair<Number, Number>) =
        """["interpolate",["exponential",1.5],["zoom"],${stops.joinToString(",") { (zoom, w) -> "$zoom,$w" }}]"""

    private fun road(id: String, classes: String, color: String, width: String, from: Int) =
        """{"id":"$id","type":"line","source":"map","source-layer":"streets","minzoom":$from,""" +
            """"filter":["in",["get","kind"],["literal",[$classes]]],""" +
            """"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$color","line-width":$width}}"""

    private fun names(id: String, layer: String, from: Int, size: Int, placement: String, color: String, filter: String? = null) =
        """{"id":"$id","type":"symbol","source":"map","source-layer":"$layer","minzoom":$from,""" +
            (filter?.let { """"filter":$it,""" } ?: "") +
            """"layout":{"symbol-placement":"$placement","text-field":["coalesce",["get","name_en"],["get","name"]],""" +
            """"text-font":["Noto Sans Regular"],"text-size":$size},""" +
            """"paint":{"text-color":"$color","text-halo-color":"#1A1728","text-halo-width":1.5}}"""

    private fun style(names: Boolean, town: Boolean = false): String {
        val layers = buildList {
            add("""{"id":"ground","type":"background","paint":{"background-color":"#1A1728"}}""")
            add(
                """{"id":"wood","type":"fill","source":"map","source-layer":"land","filter":["in",["get","kind"],["literal",["forest","grass","grassland","meadow","park","garden","scrub","village_green","recreation_ground","golf_course"]]],""" +
                    """"paint":{"fill-color":"#201F2E","fill-antialias":false}}""",
            )
            add("""{"id":"sea","type":"fill","source":"map","source-layer":"ocean","paint":{"fill-color":"#0F0D1A"}}""")
            add("""{"id":"water","type":"fill","source":"map","source-layer":"water_polygons","filter":["!=",["get","kind"],"glacier"],"paint":{"fill-color":"#0F0D1A"}}""")
            add(
                """{"id":"river","type":"line","source":"map","source-layer":"water_lines","filter":["!=",["get","tunnel"],true],""" +
                    """"paint":{"line-color":"#0F0D1A","line-width":${width(9 to 0.6, 13 to 2, 16 to 7)}}}""",
            )
            add(road("path", "\"path\",\"track\",\"footway\",\"cycleway\",\"steps\",\"bridleway\"", "#272338", width(12 to 0.5, 14 to 1, 16 to 2, 18 to 5), from = 13))
            add(road("rail", "\"rail\",\"light_rail\",\"narrow_gauge\",\"tram\"", "#262237", width(10 to 0.5, 14 to 1.4, 16 to 2.5), from = 11))
            add(road("minor", "\"residential\",\"unclassified\",\"living_street\",\"pedestrian\",\"service\",\"busway\"", "#2C2740", width(11 to 0.4, 13 to 1.3, 14 to 2.6, 16 to 8, 18 to 22), from = 11))
            add(road("main", "\"secondary\",\"tertiary\"", "#322C47", width(8 to 0.6, 12 to 1.8, 14 to 5, 16 to 12, 18 to 28), from = 8))
            add(road("major", "\"motorway\",\"trunk\",\"primary\"", "#3A3351", width(5 to 0.6, 10 to 2, 13 to 4.5, 14 to 7, 16 to 15, 18 to 34), from = 5))
            // For a map of whole countries, such as the road to another city.
            add(
                """{"id":"border","type":"line","source":"map","source-layer":"boundaries","maxzoom":9,""" +
                    """"filter":["all",["==",["get","admin_level"],2],["!=",["get","maritime"],true]],""" +
                    """"paint":{"line-color":"#5A5175","line-width":1.2,"line-dasharray":[3,2]}}""",
            )
            if (town) {
                // The kinds of streets that can be held.
                add(road("streets", "\"primary\",\"secondary\",\"tertiary\",\"unclassified\",\"residential\",\"living_street\",\"pedestrian\"", "#4B4362", "2", from = 13))
                // Half as high as they are: higher ones would hide the streets.
                add(
                    """{"id":"$HOUSES","type":"fill-extrusion","source":"map","source-layer":"buildings","minzoom":14,"filter":["!=",["get","hide_3d"],true],""" +
                        """"paint":{"fill-extrusion-color":"#2E2842","fill-extrusion-height":["*",0.5,["to-number",["coalesce",["get","height"],6],6]],"fill-extrusion-opacity":0.9}}""",
                )
            }
            if (names) {
                add(names(FIRST_NAMES, "street_labels", from = 14, size = 12, placement = "line", color = "#968FA8", filter = """["!=",["get","tunnel"],true]"""))
                add(
                    names(
                        "place-names", "place_labels", from = 4, size = 14, placement = "point", color = "#B0A9C2",
                        filter = """["in",["get","kind"],["literal",["capital","state_capital","city","town","village","suburb"]]]""",
                    ),
                )
            }
        }
        val map = server.trimEnd('/') + ApiPaths.MAP
        return """{"version":8,"glyphs":"$map/fonts/{fontstack}/{range}.pbf",""" +
            """"sources":{"map":{"type":"vector","tiles":["${server.trimEnd('/') + ApiPaths.MAP_STREETS}/{z}/{x}/{y}.pbf"],"minzoom":0,"maxzoom":14}},"layers":[${layers.joinToString(",")}]}"""
    }
}
