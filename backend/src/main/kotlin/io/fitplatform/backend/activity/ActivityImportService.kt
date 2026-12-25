package io.fitplatform.backend.activity

import io.fitplatform.backend.activity.fit.FitActivityParser
import io.fitplatform.backend.activity.fit.FitFileException
import io.fitplatform.backend.activity.fit.ParsedActivity
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.sha256
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.activity.ImportItemDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.units.Units
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.time.Clock
import java.time.DateTimeException
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

/**
 * Imports FIT and GPX files, one at a time or from a ZIP (a Garmin Connect export part, or files zipped by hand).
 * Each file is checked, parsed and stored on its own, so one bad file never blocks the rest.
 */
@Service
class ActivityImportService(
    private val activities: ActivityRepository,
    private val profiles: ProfileRepository,
    private val blobs: BlobStore,
    private val clock: Clock,
    private val events: ApplicationEventPublisher,
    private val service: ActivityService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Context(val userId: UUID, val maxHr: Int?, val zone: ZoneId, val source: ActivitySource)

    fun import(userId: UUID, fileName: String, bytes: ByteArray, source: ActivitySource = ActivitySource.FIT_UPLOAD): ImportResultDto {
        val profile = profiles.find(userId)
        val zone = try {
            profile?.timezone?.let(ZoneId::of) ?: ZoneOffset.UTC
        } catch (_: DateTimeException) {
            ZoneOffset.UTC
        }
        val ctx = Context(userId, profile?.maxHr, zone, source)

        val items = mutableListOf<ImportItemDto>()
        var skipped = 0
        when {
            isZip(bytes) -> skipped = walkZip(ByteArrayInputStream(bytes), prefix = "", depth = 0, budget = ZipBudget()) { name, entry ->
                items += importOne(ctx, name, entry)
            }
            FitActivityParser.looksLikeFit(bytes) || GpxParser.looksLikeGpx(bytes) -> items += importOne(ctx, fileName, bytes)
            else -> throw unsupported("Upload a .fit or .gpx file, or a .zip of them.")
        }
        if (items.isEmpty()) throw unsupported("The ZIP contains no FIT or GPX files.")
        return ImportResultDto(
            imported = items.count { it.status == ImportStatus.IMPORTED },
            duplicates = items.count { it.status == ImportStatus.DUPLICATE },
            failed = items.count { it.status == ImportStatus.FAILED },
            skipped = skipped,
            items = items,
        )
    }

    private fun importOne(ctx: Context, name: String, bytes: ByteArray): ImportItemDto {
        val gpx = !FitActivityParser.looksLikeFit(bytes)
        val sha = sha256(bytes)
        activities.findActiveIdBySha(ctx.userId, sha)?.let { return duplicate(name, it, ALREADY_IMPORTED) }

        val parsed = try {
            if (gpx) GpxParser.parse(bytes) else FitActivityParser.parse(bytes)
        } catch (e: FitFileException) {
            return ImportItemDto(name, ImportStatus.FAILED, message = e.message)
        } catch (e: RuntimeException) {
            log.warn("Parsing failed for an upload of user {}", ctx.userId, e)
            return ImportItemDto(name, ImportStatus.FAILED, message = "The file could not be read.")
        }
        val source = if (gpx || ctx.source == ActivitySource.FIT_UPLOAD && madeUp(ctx.userId, parsed)) ActivitySource.MANUAL else ctx.source
        // A watch and the phone along on the same run: the watch's counts, it knows more; and either more than what was
        // added by hand. Unless there are words or photos with the other: then that one stays.
        val recorder = Recorder.of(source, parsed.device?.let { DeviceDto(it.manufacturer, it.product) })
        val overlapping = parsed.elapsedS?.takeIf { it > 0 }?.let { activities.findOverlapping(ctx.userId, parsed.sport, parsed.startAt, it) }.orEmpty()
        overlapping.firstOrNull { if (it.recorder < recorder) it.hasStory else recorder != Recorder.WATCH }?.let { return duplicate(name, it.id, SAME_TIME) }
        val replaced = overlapping.filter { it.recorder < recorder }.map { it.id }
        activities.findActiveIdNear(ctx.userId, parsed.sport, parsed.startAt, SAME_START_TOLERANCE_S)?.takeIf { it !in replaced }
            ?.let { return duplicate(name, it, "You already have a ${parsed.sport.label()} that started at the same time.") }

        val id = Uuid7.next()
        val key = "fit/${ctx.userId}/$id.${if (gpx) "gpx" else "fit"}"
        val activity = build(ctx, source, id, key, sha, name, parsed)
        blobs.put(key, bytes)
        try {
            activities.insert(activity)
        } catch (e: DuplicateKeyException) {
            // The same file arrived twice at once; the other request stored it.
            blobs.delete(key)
            return duplicate(name, activities.findActiveIdBySha(ctx.userId, sha), ALREADY_IMPORTED)
        } catch (e: Exception) {
            blobs.delete(key)
            throw e
        }
        // Gone before anyone hears of the new one, so a planned workout is free for it.
        replaced.forEach { service.delete(ctx.userId, it) }
        events.publishEvent(ActivityImported(ctx.userId, id))
        return ImportItemDto(name, ImportStatus.IMPORTED, activityId = id.toString())
    }

    /**
     * What anyone can make without running: someone else's file, a run that hasn't been yet, a distance without the way
     * there. It is kept like one typed in, and earns no points or streets. Whoever forges a whole run, second by second,
     * gets past this.
     */
    private fun madeUp(userId: UUID, p: ParsedActivity): Boolean {
        if (p.sport != Sport.RUNNING) return false
        if (p.startAt > clock.instant().toKotlinInstant() + CLOCKS_DIFFER) return true
        val measured = p.samples[StreamMetric.DISTANCE]?.count(Double::isFinite) ?: 0
        val indoor = p.subSport in INDOORS
        if (!indoor && (p.distanceM ?: 0.0) > 0 && measured * LONGEST_GAP_S < (p.timerS ?: p.elapsedS ?: 0.0)) return true
        return activities.othersHave(userId, p.startAt, p.elapsedS, p.distanceM)
    }

    private fun build(ctx: Context, source: ActivitySource, id: UUID, key: String, sha: ByteArray, fileName: String, p: ParsedActivity): NewActivity {
        val s = p.samples
        val distance = s[StreamMetric.DISTANCE]
        val moving = ActivityMetrics.movingTimeline(s.time, distance, s[StreamMetric.SPEED])
        val lat = s[StreamMetric.LAT]
        val lng = s[StreamMetric.LNG]
        val firstFix = lat?.indices?.firstOrNull { lat[it].isFinite() && lng!![it].isFinite() }
        val trainingLoad = ActivityMetrics.edwardsTrimp(s.time, s[StreamMetric.HR], ctx.maxHr)
        fun splits(length: Double) =
            ActivityMetrics.splits(s.time, moving, distance, s[StreamMetric.ALTITUDE], s[StreamMetric.HR], length)
        return NewActivity(
            id = id,
            userId = ctx.userId,
            source = source,
            fitFileKey = key,
            fitSha256 = sha,
            originalFileName = fileName.takeLast(255),
            parsed = p,
            name = defaultName(p.sport, p.subSport, p.startAt, p.utcOffsetS, ctx.zone),
            // Without a distance along the way, on a treadmill, nobody stood: the watch or the phone was paused then.
            movingS = (moving?.lastOrNull() ?: p.timerS?.takeIf { distance == null && p.sport in ON_FOOT })?.let(ActivityMetrics::round1),
            trainingLoad = trainingLoad,
            trainingLoadMaxHr = trainingLoad?.let { ctx.maxHr },
            startLat = firstFix?.let { lat[it] },
            startLng = firstFix?.let { lng!![it] },
            polyline = ActivityMetrics.simplifiedPolyline(lat, lng),
            splitsKm = splits(Units.METERS_PER_KM),
            splitsMile = splits(Units.METERS_PER_MILE),
            bestEfforts = if (p.sport == Sport.RUNNING) ActivityMetrics.bestEfforts(s.time, distance) else emptyList(),
            now = clock.instant().toKotlinInstant(),
        )
    }

    private class ZipBudget(var entries: Int = 0, var bytes: Long = 0)

    /** One file of a ZIP as it unpacks. All of it counts, also what nobody keeps: a small ZIP can unpack for hours. */
    private inner class Unpacked(private val zip: InputStream, private val budget: ZipBudget) : InputStream() {
        private fun count(n: Int) {
            budget.bytes += n
            if (budget.bytes > MAX_UNZIPPED_BYTES) throw unsupported("The ZIP unpacks to more than ${MAX_UNZIPPED_BYTES / MIB} MB. Import it in parts.")
        }

        override fun read(): Int = zip.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = zip.read(b, off, len).also { if (it > 0) count(it) }

        /** The ZIP goes on with its next file. */
        override fun close() = Unit
    }

    /**
     * Calls [onFit] for every FIT or GPX file, descending into ZIPs inside the ZIP. Returns the count of other files. Only
     * one file is in memory at a time, and none larger than [MAX_FILE_BYTES].
     */
    private fun walkZip(
        zip: InputStream,
        prefix: String,
        depth: Int,
        budget: ZipBudget,
        onFit: (String, ByteArray) -> Unit,
    ): Int {
        var skipped = 0
        try {
            ZipInputStream(zip).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    if (++budget.entries > MAX_ZIP_ENTRIES) throw unsupported("The ZIP has more than $MAX_ZIP_ENTRIES files.")
                    val unpacked = Unpacked(input, budget)
                    val start = unpacked.readNBytes(HEAD_BYTES)
                    val whole = SequenceInputStream(ByteArrayInputStream(start), unpacked)
                    val name = prefix + entry.name
                    when {
                        entry.isDirectory -> Unit
                        isZip(start) && depth < MAX_ZIP_DEPTH -> skipped += walkZip(whole, "$name/", depth + 1, budget, onFit)
                        !FitActivityParser.looksLikeFit(start) && !GpxParser.looksLikeGpx(start) -> skipped++
                        else -> whole.readNBytes(MAX_FILE_BYTES + 1).let { if (it.size > MAX_FILE_BYTES) skipped++ else onFit(name, it) }
                    }
                    unpacked.transferTo(OutputStream.nullOutputStream())
                }
            }
        } catch (e: ZipException) {
            throw unsupported("The ZIP file could not be read: ${e.message}")
        } catch (e: IllegalArgumentException) {
            throw unsupported("The ZIP file could not be read (unsupported file-name encoding).")
        }
        return skipped
    }

    private fun duplicate(name: String, existing: UUID?, message: String) =
        ImportItemDto(name, ImportStatus.DUPLICATE, existing?.toString(), message)

    private fun unsupported(detail: String) =
        ApiException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodes.UNSUPPORTED_FILE, "File not supported", detail)

    companion object {
        const val SAME_START_TOLERANCE_S = 60
        private val CLOCKS_DIFFER = 5.minutes
        private val INDOORS = setOf("TREADMILL", "INDOOR_RUNNING", "VIRTUAL_ACTIVITY")

        /** Watches that save space write a point at least this often. */
        private const val LONGEST_GAP_S = 60
        private val ON_FOOT = setOf(Sport.RUNNING, Sport.WALKING)
        private const val SAME_TIME = "You already have an activity from that time."
        private const val ALREADY_IMPORTED = "You already imported this file."
        private const val MIB = 1024 * 1024

        /** A day of running at a point a second is a fraction of it. */
        private const val MAX_FILE_BYTES = 32 * MIB

        /** Enough to see what kind of file it is. */
        private const val HEAD_BYTES = 4096
        private const val MAX_UNZIPPED_BYTES = 1024L * MIB
        private const val MAX_ZIP_ENTRIES = 20_000
        private const val MAX_ZIP_DEPTH = 2

        private fun isZip(bytes: ByteArray) =
            bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

        /** Strava-style default name from the local time of day, e.g. "Morning Run". */
        fun defaultName(sport: Sport, subSport: String?, startAt: Instant, utcOffsetS: Int?, fallbackZone: ZoneId): String {
            val start = startAt.toJavaInstant()
            val hour = if (utcOffsetS != null) {
                start.atOffset(ZoneOffset.ofTotalSeconds(utcOffsetS)).hour
            } else {
                start.atZone(fallbackZone).hour
            }
            val partOfDay = when (hour) {
                in 5..10 -> "Morning"
                in 11..13 -> "Lunch"
                in 14..16 -> "Afternoon"
                in 17..20 -> "Evening"
                else -> "Night"
            }
            val what = when (sport) {
                Sport.RUNNING -> when (subSport) {
                    "TRAIL" -> "Trail Run"
                    "TREADMILL" -> "Treadmill Run"
                    else -> "Run"
                }
                Sport.CYCLING -> if (subSport == "INDOOR_CYCLING" || subSport == "VIRTUAL_ACTIVITY") "Indoor Ride" else "Ride"
                Sport.SWIMMING -> "Swim"
                Sport.WALKING -> "Walk"
                Sport.HIKING -> "Hike"
                Sport.STRENGTH -> "Strength Training"
                Sport.MULTISPORT -> "Multisport"
                Sport.OTHER -> "Activity"
            }
            return "$partOfDay $what"
        }

        private fun Sport.label() = name.lowercase().let { if (this == Sport.OTHER) "activity" else "$it activity" }
    }
}
