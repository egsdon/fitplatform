package io.fitplatform.shared.ui

/**
 * Stable names for the elements the UI smoke tests use, set with `Modifier.testTag`. On Android the
 * Compose tests find them by tag; on iOS Compose passes them on as the accessibility identifier that
 * XCUITest queries. Renaming one means changing it in mobile/iosApp/iosAppUITests/SmokeUITests.swift too.
 */
object TestTags {
    const val EMAIL = "auth-email"
    const val PASSWORD = "auth-password"
    const val SIGN_IN = "auth-sign-in"
    const val SCREEN_TITLE = "screen-title"
    const val ACTIVITY_CARD = "activity-card"
    const val SPLITS = "detail-splits"
    const val ROUTE_MAP = "detail-map"
    const val MAP_EXPAND = "map-expand"
    const val MAP_CLOSE = "map-close"
    const val BACK = "back"
    const val WEIGHT = "profile-weight"
    const val SAVE_PROFILE = "profile-save"
    const val MESSAGE = "message"
    const val SIGN_OUT = "sign-out"
    const val CALENDAR_WEEK = "calendar-week"
    const val HOME_TODAY = "home-today"
    const val HOME_WEEK = "home-week"
    const val PROGRESS_RUNNING = "progress-running"
    const val PROGRESS_LOAD = "progress-load"
    const val PROGRESS_FITNESS = "progress-fitness"
    const val PROGRESS_RECORDS = "progress-records"

    fun progressRange(weeks: Int) = "progress-range-$weeks"
    const val CALENDAR_DAY = "calendar-day"
    const val CALENDAR_MONTH = "calendar-month"
    const val MODE_WEEK = "calendar-mode-week"
    const val MODE_MONTH = "calendar-mode-month"
    const val ADD_WORKOUT = "add-workout"
    const val EDIT_WORKOUT = "edit-workout"
    const val WORKOUT_NAME = "workout-name"
    const val ADD_STEP = "add-step"
    const val SAVE_WORKOUT = "save-workout"
    const val COACH_SNAPSHOT = "coach-snapshot"
    const val COACH_REVIEW_CARD = "coach-review-card"
    const val COACH_REVIEW = "coach-review"
    const val COACH_APPLY = "coach-apply"
    const val COACH_DISMISS = "coach-dismiss"
    const val WORKOUT_CARD = "workout-card"
    const val PREVIOUS_WEEK = "previous-week"
    const val NEXT_WEEK = "next-week"
    const val NEW_PLAN = "new-plan"
    const val CREATE_DRAFT = "create-draft"
    const val APPROVE_PLAN = "approve-plan"

    fun tab(label: String) = "tab-$label"
}
