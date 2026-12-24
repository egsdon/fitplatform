package io.fitplatform.shared.town

import io.fitplatform.contracts.api.streets.LooseStreetDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.shared.activities.decodePolyline

internal typealias StreetLine = List<Pair<Double, Double>>

/** What someone else in town holds. */
internal class HeldBy(val name: String, val slot: Int, val lines: List<StreetLine>)

/** The town's streets by whose they are, out of [source]. Two of the same answer are the same. */
internal class TownShape private constructor(private val source: TownStreetsDto) {
    /** Without Plus nobody holds any: those you ran. */
    val mine = (source.territory?.held ?: source.ran).map(::decodePolyline)
    val often = source.territory?.often.orEmpty().map(::decodePolyline)
    val loose = source.territory?.loose.orEmpty().flatMap { it.lines }.map(::decodePolyline)
    val others = source.territory?.others.orEmpty().map { HeldBy(it.name, it.slot, it.held.map(::decodePolyline)) }

    /** Every street of the town, for while the map isn't there. */
    val all by lazy { (source.left + source.ran).map(::decodePolyline) }

    /** Where you ran the most: the place on a street of yours that is nearest to the middle of them all. */
    private val middle: Pair<Double, Double>? by lazy {
        val points = mine.flatten().ifEmpty { source.ran.flatMap(::decodePolyline) }.ifEmpty { all.flatten() }
        if (points.isEmpty()) return@lazy null
        val lat = points.sumOf { it.first } / points.size
        val lng = points.sumOf { it.second } / points.size
        points.minBy { (a, b) -> (a - lat) * (a - lat) + (b - lng) * (b - lng) }
    }

    /** What to look at, the first the most: the [signs], or else where you ran. */
    fun places(signs: List<LooseStreetDto>): List<Pair<Double, Double>> = signs.map { it.lat to it.lng }.ifEmpty { listOfNotNull(middle) }

    override fun equals(other: Any?) = other is TownShape && other.source.territory == source.territory && (source.territory != null || other.source.ran == source.ran)
    override fun hashCode() = source.territory.hashCode()

    companion object {
        /** No streets known. */
        val Empty = TownShape(TownStreetsDto(StreetsStatus.READY))

        /** Null while there is no town yet. */
        fun of(t: TownStreetsDto): TownShape? = if (t.status == StreetsStatus.READY) TownShape(t) else null
    }
}
