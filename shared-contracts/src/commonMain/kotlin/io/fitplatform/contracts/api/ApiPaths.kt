package io.fitplatform.contracts.api

/** Paths shared by the backend controllers and the mobile API client. */
object ApiPaths {
    const val BASE = "/api/v1"

    const val AUTH_REGISTER = "$BASE/auth/register"
    const val AUTH_LOGIN = "$BASE/auth/login"
    const val AUTH_REFRESH = "$BASE/auth/refresh"
    const val AUTH_LOGOUT = "$BASE/auth/logout"

    /** Emails a code for a new password. */
    const val AUTH_FORGOT_PASSWORD = "$BASE/auth/password/forgot"
    const val AUTH_RESET_PASSWORD = "$BASE/auth/password/reset"

    /** What the phone's health app has of you: `PUT` days and activities, `DELETE` the days. */
    const val ME_HEALTH = "$BASE/me/health"

    const val ME_PROFILE = "$BASE/me/profile"
    const val ME_RECORDS = "$BASE/me/records"
    /** Who you are signed in as: `GET` an `AccountDto`, `PUT` an `UpdateAccountRequest`. */
    const val ME_ACCOUNT = "$BASE/me/account"
    /** Your profile picture, a JPEG: `GET` it, `POST` a new one as [IMPORT_FILE_PART], or `DELETE`. */
    const val ME_PHOTO = "$BASE/me/photo"
    const val PHOTO_MAX_SIDE = 2048
    /** `POST` a `ChangePasswordRequest`. */
    const val ME_PASSWORD = "$BASE/me/password"
    const val ME_TERMS = "$BASE/me/terms"
    /** Reports go to the server's admins; blocks hide two people from each other. */
    const val SAFETY_REPORTS = "$BASE/safety/reports"
    const val SAFETY_LINK = "$BASE/safety/link"
    const val SAFETY_RUN = "$BASE/safety/run"

    /** Web pages, open to whoever has the address. */
    const val WATCH_PAGE = "/watch/{token}"
    fun watchPage(token: String) = "/watch/$token"
    const val INVITE_PAGE = "/invite/{code}"
    fun invitePage(code: String) = "/invite/$code"
    const val SAFETY_BLOCKS = "$BASE/safety/blocks"
    const val SAFETY_BLOCK = "$SAFETY_BLOCKS/{id}"
    fun safetyBlock(id: String) = "$SAFETY_BLOCKS/$id"
    /** A ZIP of everything stored about you: see `AccountExportDto`. */
    const val ME_EXPORT = "$BASE/me/export"
    /** Deletes the account and everything in it, files included. Asks for the password again. */
    const val ME_DELETE = "$BASE/me/delete"
    /** `PUT` a `PushDeviceDto`: this phone receives silent pushes that tell the app to refresh. */
    const val ME_PUSH_DEVICES = "$BASE/me/push-devices"
    /** Running shoes: `GET` the list, `POST` a `NewShoeRequest`. */
    const val ME_SHOES = "$BASE/me/shoes"
    /** `PATCH` a `ShoeChangeRequest`, or `DELETE`. */
    const val ME_SHOE = "$ME_SHOES/{id}"

    const val ACTIVITIES = "$BASE/activities"
    /** `multipart/form-data` with one part named [IMPORT_FILE_PART]: a `.fit` file or a `.zip` of them. */
    const val ACTIVITIES_IMPORT = "$ACTIVITIES/import"
    const val IMPORT_FILE_PART = "file"
    const val ACTIVITY = "$ACTIVITIES/{id}"
    const val ACTIVITY_STREAMS = "$ACTIVITIES/{id}/streams"
    /** `GET` your own run to race, both ends included. */
    const val ACTIVITY_REPLAYS = "$ACTIVITIES/{id}/replays"
    fun activityReplays(id: String) = "$ACTIVITIES/$id/replays"
    const val ACTIVITY_GHOST = "$ACTIVITIES/{id}/ghost"
    fun activityGhost(id: String) = "$ACTIVITIES/$id/ghost"
    /** `PUT` an `ActivityShoeDto`: the shoe the run was done in, or none. */
    /** `POST` a JPEG as [IMPORT_FILE_PART]; at most [ACTIVITY_MAX_PHOTOS]. */
    const val ACTIVITY_PHOTOS = "$ACTIVITIES/{id}/photos"
    const val ACTIVITY_PHOTO = "$ACTIVITIES/{id}/photos/{photo}"
    const val ACTIVITY_MAX_PHOTOS = 6
    const val ACTIVITY_SHOE = "$ACTIVITIES/{id}/shoe"
    /** `PUT` a `SaveGymSessionRequest`: what was lifted in a strength activity. */
    const val ACTIVITY_GYM = "$ACTIVITIES/{id}/gym"
    /** `GET` the sets the watch counted. */
    const val ACTIVITY_WATCH_SETS = "$ACTIVITIES/{id}/watch-sets"
    /** `GET` the streets of your town, and those you ran. */
    const val STREETS = "$BASE/streets"
    const val STREET = "$BASE/streets/street"
    const val RUN_STREETS = "$BASE/streets/runs/{id}"
    fun runStreets(id: String) = "$BASE/streets/runs/$id"
    const val STREETS_SHARING = "$BASE/streets/sharing"
    const val STREETS_PLAY = "$BASE/streets/play"
    const val STREET_SEGMENTS = "$BASE/streets/segments"
    const val STREET_SEGMENT = "$STREET_SEGMENTS/{id}"
    fun streetSegment(id: String) = "$STREET_SEGMENTS/$id"

    /** `GET` whether Plus is unlocked, `POST` a purchase. */
    const val ME_PLUS = "$BASE/me/plus"
    const val ME_PLUS_GIFTS = "$ME_PLUS/gifts"
    const val NEWS = "$BASE/news"
    /** `GET` the ranking of your town's runners, `PUT` to join or leave it. */
    const val RANK_TOWN = "$BASE/rank/town"

    /** `GET` you and your friends by points, `POST` a friend's code to become friends. */
    const val FRIENDS = "$BASE/friends"
    const val FRIEND = "$FRIENDS/{id}"
    fun friend(id: String) = "$FRIENDS/$id"

    /** `POST` for a code to send to someone. */
    const val FRIENDS_INVITES = "$FRIENDS/invites"

    /** `GET ?q=`: people by a part of their name. */
    const val PEOPLE = "$BASE/people"
    const val PEOPLE_PRIVACY = "$PEOPLE/privacy"

    /** Those who ask to follow you: `PUT` says yes to one, `DELETE` no. */
    const val PEOPLE_REQUESTS = "$PEOPLE/requests"
    const val PEOPLE_REQUEST = "$PEOPLE_REQUESTS/{id}"
    fun peopleRequest(id: String) = "$PEOPLE_REQUESTS/$id"
    const val PERSON = "$PEOPLE/{id}"
    fun person(id: String) = "$PEOPLE/$id"
    const val PERSON_PHOTO = "$PERSON/photo"
    fun personPhoto(id: String) = "$PEOPLE/$id/photo"
    const val PERSON_FOLLOW = "$PERSON/follow"
    fun personFollow(id: String) = "$PEOPLE/$id/follow"

    /** `DELETE`: they no longer follow you. */
    const val PERSON_FOLLOWER = "$PERSON/follower"
    fun personFollower(id: String) = "$PEOPLE/$id/follower"
    const val PERSON_FOLLOWERS = "$PERSON/followers"
    fun personFollowers(id: String) = "$PEOPLE/$id/followers"
    const val PERSON_FOLLOWING = "$PERSON/following"
    fun personFollowing(id: String) = "$PEOPLE/$id/following"
    const val CRASHES = "$BASE/crashes"
    const val FRIENDS_RIVAL = "$FRIENDS/rival"
    const val FRIENDS_SHARING = "$FRIENDS/sharing"
    const val FRIENDS_SEASON = "$FRIENDS/season"
    const val FRIENDS_CREW = "$FRIENDS/crew"
    const val FRIENDS_CHEER = "$FRIENDS/runs/{id}/cheer"
    fun friendsCheer(id: String) = "$FRIENDS/runs/$id/cheer"
    const val FRIENDS_RUN_COMMENTS = "$FRIENDS/runs/{id}/comments"
    fun friendsRunComments(id: String) = "$FRIENDS/runs/$id/comments"
    const val FRIENDS_COMMENT = "$FRIENDS/comments/{id}"
    fun friendsComment(id: String) = "$FRIENDS/comments/$id"

    /** `GET` a friend's run to race. */
    const val FRIENDS_GHOST = "$FRIENDS/runs/{id}/ghost"
    fun friendsGhost(id: String) = "$FRIENDS/runs/$id/ghost"
    const val FRIENDS_BATTLES = "$FRIENDS_CREW/battles"
    const val FRIENDS_BATTLE = "$FRIENDS_BATTLES/{id}"
    fun friendsBattle(id: String) = "$FRIENDS_BATTLES/$id"
    const val FRIENDS_AWARDS = "$FRIENDS/awards"
    const val FRIENDS_LIVE = "$FRIENDS/live"
    const val FRIENDS_LIVE_CHEERS = "$FRIENDS_LIVE/{id}/cheers"
    fun friendsLiveCheers(id: String) = "$FRIENDS_LIVE/$id/cheers"
    const val FRIENDS_RELAY = "$FRIENDS_CREW/relay"

    /** The map's tiles and letters, for anyone: `{z}/{x}/{y}.pbf` and `fonts/{fontstack}/{range}.pbf`. */
    const val MAP = "$BASE/map"
    /** `GET /{z}/{x}/{y}.pbf`: the same map in the Shortbread layout, which only OpenStreetMap has to be named for. */
    const val MAP_STREETS = "$MAP/streets"
    /** `GET ?lat=42.8&lng=21.0&zone=Europe/Belgrade`: the forecast for about there, to a tenth of a degree. */
    const val WEATHER = "$BASE/weather"
    /** `GET ?meters=8000`: loops through streets not run yet. */
    const val STREET_ROUTES = "$BASE/streets/routes"
    /** `GET` every session with a log. */
    const val GYM = "$BASE/gym"

    const val SYNC_CHANGES = "$BASE/sync/changes"

    const val PLANS = "$BASE/plans"
    const val PLAN_DRAFTS = "$PLANS/drafts"
    const val PLAN = "$PLANS/{id}"
    /** Your heart rate zones, and the paces your recent runs show. */
    const val RUNNING_ZONES = "$BASE/me/running-zones"
    /** How long to train for a race, by your recent runs. */
    const val PLAN_LENGTH = "$BASE/plan-length"
    /** A plan that is over. Apart from [PLAN], so that stopping a plan twice never deletes it. */
    const val PAST_PLAN = "$BASE/plan-history/{id}"
    /** A letter to yourself, read on race day. */
    const val PLAN_LETTER = "$PLANS/{id}/letter"
    /** Running to a real city; [CITIES] are the ones to pick from. */
    const val JOURNEYS = "$BASE/journeys"
    const val JOURNEY = "$JOURNEYS/{id}"
    const val CITIES = "$BASE/cities"
    const val PLAN_APPROVE = "$PLANS/{id}/approve"
    const val PLAN_PAUSE = "$PLANS/{id}/pause"
    const val PLAN_STRENGTH = "$PLANS/{id}/strength"
    const val PLAN_RESUME = "$PLANS/{id}/resume"
    /** Builds the rest of an active plan anew: `POST` a `ReshapePlanRequest`. */
    const val PLAN_RESHAPE = "$PLANS/{id}/reshape"

    /** What the plan suggests changing, if anything: `GET` a `PlanAdviceDto`; the answers are `POST`s of an `AdviceAnswerRequest`.
     * `?reshape=true` from apps that know the suggestions which build the plan anew. */
    const val PLAN_ADVICE = "$BASE/plan-advice"
    const val PLAN_ADVICE_ACCEPT = "$PLAN_ADVICE/accept"
    const val PLAN_ADVICE_DECLINE = "$PLAN_ADVICE/decline"
    /** `POST` a `CreatePlanBreakRequest`; `DELETE` one to end it early. */
    const val PLAN_BREAKS = "$BASE/plan-breaks"
    const val PLAN_BREAK = "$PLAN_BREAKS/{id}"

    const val CALENDAR = "$BASE/calendar"

    const val SCHEDULED_WORKOUTS = "$BASE/scheduled-workouts"
    const val SCHEDULED_WORKOUT = "$SCHEDULED_WORKOUTS/{id}"
    const val SCHEDULED_WORKOUT_FEELING = "$SCHEDULED_WORKOUTS/{id}/feeling"
    const val SCHEDULED_WORKOUT_SKIP = "$SCHEDULED_WORKOUTS/{id}/skip"
    const val SCHEDULED_WORKOUT_UNSKIP = "$SCHEDULED_WORKOUTS/{id}/unskip"
    const val SCHEDULED_WORKOUT_MATCH = "$SCHEDULED_WORKOUTS/{id}/match"
    const val SCHEDULED_WORKOUT_UNMATCH = "$SCHEDULED_WORKOUTS/{id}/unmatch"
    const val SCHEDULED_WORKOUT_DECLINE = "$SCHEDULED_WORKOUTS/{id}/decline"
    const val SCHEDULED_WORKOUT_COMPARISON = "$SCHEDULED_WORKOUTS/{id}/comparison"

    /** The workout as a FIT file, for a Garmin watch or bike computer. */
    const val SCHEDULED_WORKOUT_FIT = "$SCHEDULED_WORKOUTS/{id}/fit"

    const val COACH_SNAPSHOT = "$BASE/coach/snapshot"
    const val PROGRESS = "$BASE/progress"
    const val PROGRESS_GARMIN_PREDICTIONS = "$PROGRESS/garmin-predictions"
    const val COACH_ADAPTATIONS_RUN = "$BASE/coach/adaptations/run"
    const val COACH_PROPOSALS = "$BASE/coach/proposals"
    const val COACH_PROPOSAL_APPLY = "$COACH_PROPOSALS/{id}/apply"
    const val COACH_PROPOSAL_DISMISS = "$COACH_PROPOSALS/{id}/dismiss"

    const val INTEGRATIONS = "$BASE/integrations"
    const val INTEGRATION_GARMIN = "$INTEGRATIONS/garmin"
    const val GARMIN_CONNECT = "$INTEGRATION_GARMIN/connect"
    /** The owner's Personal API key, given in the app (POST). */
    const val GARMIN_KEY = "$INTEGRATION_GARMIN/key"
    const val GARMIN_SYNC = "$INTEGRATION_GARMIN/sync"
    /** Where Garmin sends the browser after sign-in; not called by the apps. Public: the state ties it to an account. */
    const val GARMIN_CALLBACK = "$INTEGRATION_GARMIN/callback"
    /** intervals.icu, which sends planned workouts on to Garmin: its status (GET) and disconnecting (DELETE). */
    const val INTEGRATION_INTERVALS = "$INTEGRATIONS/intervals"
    const val INTERVALS_CONNECT = "$INTEGRATION_INTERVALS/connect"
    /** Asks intervals.icu now whether it passes workouts on to Garmin (POST). */
    const val INTERVALS_CHECK = "$INTEGRATION_INTERVALS/check"
    /** A plan, or a single workout, to send to Garmin (PUT) or to take off again (DELETE). */
    const val INTERVALS_PLAN = "$INTEGRATION_INTERVALS/plans/{id}"
    const val INTERVALS_WORKOUT = "$INTEGRATION_INTERVALS/workouts/{id}"

    fun intervalsPlan(id: String) = "$INTEGRATION_INTERVALS/plans/$id"
    fun intervalsWorkout(id: String) = "$INTEGRATION_INTERVALS/workouts/$id"

    fun activity(id: String) = "$ACTIVITIES/$id"
    fun activityStreams(id: String) = "$ACTIVITIES/$id/streams"
    fun activityPhotos(id: String) = "$ACTIVITIES/$id/photos"
    fun activityPhoto(id: String, photo: String) = "$ACTIVITIES/$id/photos/$photo"
    fun activityGym(id: String) = "$ACTIVITIES/$id/gym"
    fun activityWatchSets(id: String) = "$ACTIVITIES/$id/watch-sets"
    fun activityShoe(id: String) = "$ACTIVITIES/$id/shoe"
    fun shoe(id: String) = "$ME_SHOES/$id"
    fun plan(id: String) = "$PLANS/$id"
    fun pastPlan(id: String) = "$BASE/plan-history/$id"
    fun planLetter(id: String) = "$PLANS/$id/letter"
    fun journey(id: String) = "$JOURNEYS/$id"
    fun planApprove(id: String) = "$PLANS/$id/approve"
    fun planPause(id: String) = "$PLANS/$id/pause"
    fun planStrength(id: String) = "$PLANS/$id/strength"
    fun planResume(id: String) = "$PLANS/$id/resume"
    fun planReshape(id: String) = "$PLANS/$id/reshape"
    fun planBreak(id: String) = "$PLAN_BREAKS/$id"
    fun coachProposalApply(id: String) = "$COACH_PROPOSALS/$id/apply"
    fun coachProposalDismiss(id: String) = "$COACH_PROPOSALS/$id/dismiss"
    fun scheduledWorkout(id: String) = "$SCHEDULED_WORKOUTS/$id"
    fun scheduledWorkoutFeeling(id: String) = "$SCHEDULED_WORKOUTS/$id/feeling"
    fun scheduledWorkoutSkip(id: String) = "$SCHEDULED_WORKOUTS/$id/skip"
    fun scheduledWorkoutUnskip(id: String) = "$SCHEDULED_WORKOUTS/$id/unskip"
    fun scheduledWorkoutMatch(id: String) = "$SCHEDULED_WORKOUTS/$id/match"
    fun scheduledWorkoutUnmatch(id: String) = "$SCHEDULED_WORKOUTS/$id/unmatch"
    fun scheduledWorkoutDecline(id: String) = "$SCHEDULED_WORKOUTS/$id/decline"
    fun scheduledWorkoutFit(id: String) = "$SCHEDULED_WORKOUTS/$id/fit"
    fun scheduledWorkoutComparison(id: String) = "$SCHEDULED_WORKOUTS/$id/comparison"

    const val HEADER_IDEMPOTENCY_KEY = "Idempotency-Key"
    const val HEADER_IF_MATCH = "If-Match"

    const val PROBLEM_CONTENT_TYPE = "application/problem+json"
}
