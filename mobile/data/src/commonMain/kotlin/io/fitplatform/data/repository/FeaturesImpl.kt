package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.domain.Features

class FeaturesImpl(private val settings: Settings) : Features {
    override var firstPerson: Boolean
        get() = settings.getBoolean(FIRST_PERSON, false)
        set(value) = settings.putBoolean(FIRST_PERSON, value)

    private companion object {
        const val FIRST_PERSON = "feature_first_person"
    }
}
