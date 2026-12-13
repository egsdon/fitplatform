package io.fitplatform.backend.profile

import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.profile.ValueSource
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID
import kotlin.time.Instant

@Repository
class ProfileRepository(private val jdbc: JdbcClient) {

    fun insertDefault(userId: UUID, displayName: String, timezone: String, now: Instant) {
        jdbc.sql(
            """
            insert into user_profile (user_id, display_name, timezone, unit_system, sex, preferred_rest_days, version, updated_at)
            values (:id, :name, :tz, 'METRIC', 'UNSPECIFIED', '{}', 0, :now)
            """,
        ).param("id", userId).param("name", displayName).param("tz", timezone)
            .param("now", now.toOffsetDateTime()).update()
    }

    fun find(userId: UUID, forUpdate: Boolean = false): ProfileDto? =
        jdbc.sql(
            """
            select p.*, u.email from user_profile p join user_account u on u.id = p.user_id
            where p.user_id = :id ${if (forUpdate) "for update of p" else ""}
            """,
        ).param("id", userId).query { rs, _ -> rs.toProfile() }.optional().orElse(null)

    /** Returns false when [expectedVersion] is stale (someone else updated first). */
    fun update(
        userId: UUID,
        expectedVersion: Long,
        req: UpdateProfileRequest,
        maxHrSource: ValueSource?,
        restingHrSource: ValueSource?,
        now: Instant,
    ): Boolean = jdbc.sql(
        """
        update user_profile set
          display_name = :name, timezone = :tz, unit_system = :units, birth_date = :birth, sex = :sex,
          height_cm = :height, weight_kg = :weight,
          max_hr = :maxHr, max_hr_source = :maxHrSource, resting_hr = :restingHr, resting_hr_source = :restingHrSource,
          preferred_rest_days = cast(:restDays as smallint[]),
          version = version + 1, updated_at = :now
        where user_id = :id and version = :version
        """,
    )
        .param("id", userId).param("version", expectedVersion)
        .param("name", req.displayName.trim()).param("tz", req.timezone).param("units", req.unitSystem.name)
        .param("birth", req.birthDate?.toJavaLocalDate()).param("sex", req.sex.name)
        .param("height", req.heightCm).param("weight", req.weightKg)
        .param("maxHr", req.maxHr).param("maxHrSource", maxHrSource?.name)
        .param("restingHr", req.restingHr).param("restingHrSource", restingHrSource?.name)
        .param("restDays", req.preferredRestDays.sorted().joinToString(",", "{", "}"))
        .param("now", now.toOffsetDateTime())
        .update() == 1

    private fun ResultSet.toProfile() = ProfileDto(
        userId = uuid("user_id").toString(),
        email = getString("email"),
        displayName = getString("display_name"),
        timezone = getString("timezone"),
        unitSystem = UnitSystem.valueOf(getString("unit_system")),
        birthDate = getObject("birth_date", LocalDate::class.java)?.toKotlinLocalDate(),
        sex = Sex.valueOf(getString("sex")),
        heightCm = getNullableDouble("height_cm"),
        weightKg = getNullableDouble("weight_kg"),
        maxHr = getNullableInt("max_hr"),
        maxHrSource = getString("max_hr_source")?.let(ValueSource::valueOf),
        restingHr = getNullableInt("resting_hr"),
        restingHrSource = getString("resting_hr_source")?.let(ValueSource::valueOf),
        preferredRestDays = (getArray("preferred_rest_days")?.array as? Array<*>)
            ?.map { (it as Number).toInt() } ?: emptyList(),
        version = getLong("version"),
        updatedAt = instant("updated_at"),
    )

    private fun ResultSet.getNullableDouble(c: String): Double? = getDouble(c).takeUnless { wasNull() }

    private fun ResultSet.getNullableInt(c: String): Int? = getInt(c).takeUnless { wasNull() }
}
