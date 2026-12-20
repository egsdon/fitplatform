package io.fitplatform.contracts.api.activity

/** Sales regions, which Garmin's files add to a model: the watch is the same. */
private val REGION = Regex("_(ASIA|APAC|CHINA(_NFC)?|CHN|JAPAN|JPN|KOREA|KOR|TAIWAN|TWN|RUSSIA|SEA|THAI|HEBREW|EMEA|WW)$")

/** What a family's code starts with, and how Garmin writes its name. The longer of two that fit comes first. */
private val FAMILIES = listOf(
    "VIVO_?ACTIVE" to "vívoactive",
    "VIVO_?SMART" to "vívosmart",
    "VIVO_?MOVE" to "vívomove",
    "VIVO_?SPORT" to "vívosport",
    "VIVO_?FIT" to "vívofit",
    "FENIX" to "fēnix",
    "EPIX" to "epix",
    "FR" to "Forerunner",
    "VENUSQ" to "Venu Sq",
    "VENU" to "Venu",
    "INSTINCT" to "Instinct",
    "ENDURO" to "Enduro",
    "MARQ" to "MARQ",
    "TACTIX" to "tactix",
    "QUATIX" to "quatix",
    "EDGE_EXPLORE" to "Edge Explore",
    "EDGE" to "Edge",
    "DESCENT" to "Descent",
    "APPROACH" to "Approach",
    "SWIM" to "Swim",
    "LILY" to "Lily",
    "BOUNCE" to "Bounce",
).map { (code, name) -> Regex("^$code(?![A-Z]{3})_?") to name }

/** Words Garmin doesn't write like "Solar". */
private val WORDS = mapOf("AMOLED" to "AMOLED", "LTE" to "LTE", "HR" to "HR", "GPS" to "GPS", "XT" to "XT")

/** Garmin's name for a watch or bike computer, from the code in its files: "FR265_SMALL" is a Forerunner 265S. Other text stays as it is. */
internal fun garminModel(product: String): String {
    val code = product.trim().replace(REGION, "")
    if (!code.matches(Regex("[A-Z0-9_]+"))) return product.trim()
    val (start, family) = FAMILIES.firstOrNull { (start, _) -> start.containsMatchIn(code) } ?: return product.trim()
    var rest = code.replaceFirst(start, "")

    // The epix came back as "epix (Gen 2)", and so did the MARQ.
    val second = Regex("^GEN2_?").containsMatchIn(rest)
    if (second) rest = rest.replaceFirst(Regex("^GEN2_?"), "")
    // The case's size isn't part of the name, but a smaller Forerunner or vívoactive has an S in its own.
    if (family == "Forerunner" || family == "vívoactive") rest = rest.replace(Regex("^(\\d+)_SMALL"), "$1S")
    rest = rest.replace(Regex("_(SMALL|LARGE|\\d+MM|20\\d\\d)(?=_|$)"), "")
    if (family == "epix") rest = rest.replace(Regex("_\\d+$"), "")
    if (family == "Forerunner" || family == "vívoactive") rest = rest.replace(Regex("^(\\d+)M(?=_|$)"), "$1_MUSIC")
    rest = rest.replace(Regex("(\\d)(MUSIC|PLUS|PRO)"), "$1_$2")

    val words = rest.split('_').filter { it.isNotEmpty() }.map { w -> WORDS[w] ?: if (w.length > 3 && w.all(Char::isLetter) || w == "PRO") w.lowercase().replaceFirstChar { it.uppercase() } else w }
    return (listOf(family) + words + listOfNotNull("(Gen 2)".takeIf { second })).joinToString(" ")
}
