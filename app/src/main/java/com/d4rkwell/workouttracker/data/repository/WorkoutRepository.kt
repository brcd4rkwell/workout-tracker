package com.d4rkwell.workouttracker.data.repository

import com.d4rkwell.workouttracker.data.local.dao.DayDao
import com.d4rkwell.workouttracker.data.local.dao.ExerciseDao
import com.d4rkwell.workouttracker.data.local.dao.LoggedSetDao
import com.d4rkwell.workouttracker.data.local.dao.WeekDao
import com.d4rkwell.workouttracker.data.local.dao.WeightEntryDao
import com.d4rkwell.workouttracker.data.local.dao.WorkoutSessionDao
import com.d4rkwell.workouttracker.data.local.entity.DayEntity
import com.d4rkwell.workouttracker.data.local.entity.DayWithExercises
import com.d4rkwell.workouttracker.data.local.entity.ExerciseEntity
import com.d4rkwell.workouttracker.data.local.entity.LoggedSetEntity
import com.d4rkwell.workouttracker.data.local.entity.SessionWithLoggedSets
import com.d4rkwell.workouttracker.data.local.entity.WeekEntity
import com.d4rkwell.workouttracker.data.local.entity.WeekWithDays
import com.d4rkwell.workouttracker.data.local.entity.WeightEntryEntity
import com.d4rkwell.workouttracker.data.local.entity.WorkoutSessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Single entry point the UI layer talks to. Keeps ViewModels free of
 * direct DAO wiring and gives one place to coordinate multi-table
 * operations (e.g. "start a session" or "reorder weeks").
 */
class WorkoutRepository(
    private val weekDao: WeekDao,
    private val dayDao: DayDao,
    private val exerciseDao: ExerciseDao,
    private val sessionDao: WorkoutSessionDao,
    private val loggedSetDao: LoggedSetDao,
    private val weightEntryDao: WeightEntryDao
) {
    // ---------- Weeks ----------

    // Room's @Relation does not guarantee child ordering, so we sort days by
    // orderIndex here — this is what keeps "Day 1, Day 2, ..." in the right
    // order and keeps weeks showing in the order they were added.
    fun observeAllWeeksWithDays(): Flow<List<WeekWithDays>> =
        weekDao.observeAllWeeksWithDays().map { list ->
            list.map { it.copy(days = it.days.sortedBy { day -> day.orderIndex }) }
        }

    fun observeWeekWithDays(weekId: Long): Flow<WeekWithDays?> =
        weekDao.observeWeekWithDays(weekId).map { week ->
            week?.copy(days = week.days.sortedBy { day -> day.orderIndex })
        }

    suspend fun addWeek(title: String, note: String = ""): Long {
        val nextIndex = weekDao.getMaxOrderIndex() + 1
        return weekDao.insert(WeekEntity(orderIndex = nextIndex, title = title, note = note))
    }

    /**
     * Which week to highlight as "current" on the home screen: the
     * user's manual pin if they've set one, otherwise the week containing
     * the most recently started workout session (auto-detected). Returns
     * null if there's no pin and no logged session yet to infer from.
     *
     * This does the day→week lookup in Kotlin rather than a SQL join,
     * since WorkoutSessionEntity.dayId is deliberately not a foreign key
     * (history must survive the user editing/deleting the plan — see
     * WorkoutSessionEntity's own doc comment) and so can't be joined
     * reliably; the lookup here is just a plain, null-safe map read.
     */
    fun observeCurrentWeekId(): Flow<Long?> =
        kotlinx.coroutines.flow.combine(
            weekDao.observeManuallyCurrentWeek(),
            sessionDao.observeCompletedSessions()
        ) { manuallyPinned, sessions ->
            if (manuallyPinned != null) return@combine manuallyPinned.weekId
            val mostRecentSession = sessions.maxByOrNull { it.startedAtEpochMillis } ?: return@combine null
            val day = dayDao.getDay(mostRecentSession.dayId) ?: return@combine null
            day.weekId
        }

    /** Pins [weekId] as the manually-chosen current week, clearing any previous pin. */
    suspend fun setCurrentWeek(weekId: Long) {
        weekDao.clearManuallyCurrentWeek()
        weekDao.setManuallyCurrentWeek(weekId)
    }

    /** Clears the manual pin, reverting to automatic detection. */
    suspend fun clearCurrentWeekPin() {
        weekDao.clearManuallyCurrentWeek()
    }

    suspend fun updateWeek(week: WeekEntity) = weekDao.update(week)

    suspend fun deleteWeek(week: WeekEntity) = weekDao.delete(week)

    /**
     * Deep-copies a week — its days, and each day's exercises — into a new
     * week appended at the end of the list. Lets the user build "Week 1"
     * once and reuse it for weeks that repeat the same routine. The copy
     * gets its own title (e.g. "Week 1 (copy)"); the original is untouched.
     * Returns the new week's id.
     */
    suspend fun duplicateWeek(weekId: Long): Long? {
        val source = weekDao.getWeek(weekId) ?: return null
        val sourceDays = dayDao.observeDaysForWeek(weekId).first()

        val newWeekId = weekDao.insert(
            WeekEntity(
                orderIndex = weekDao.getMaxOrderIndex() + 1,
                title = "${source.title} (copy)",
                note = source.note
            )
        )

        for (day in sourceDays.sortedBy { it.orderIndex }) {
            val newDayId = dayDao.insert(
                DayEntity(
                    weekId = newWeekId,
                    orderIndex = day.orderIndex,
                    title = day.title,
                    warmupMinutes = day.warmupMinutes,
                    note = day.note
                )
            )
            val sourceExercises = exerciseDao.observeExercisesForDay(day.dayId).first()
            for (exercise in sourceExercises.sortedBy { it.orderIndex }) {
                exerciseDao.insert(
                    exercise.copy(
                        exerciseId = 0,
                        dayId = newDayId
                    )
                )
            }
        }

        return newWeekId
    }

    /**
     * Persists a full new ordering for all weeks at once — used after a
     * drag-to-reorder gesture, where the UI already knows the final order
     * and just needs it saved. [orderedWeekIds] must contain every
     * existing week id, in its new desired order.
     */
    suspend fun reorderWeeks(orderedWeekIds: List<Long>) {
        orderedWeekIds.forEachIndexed { index, weekId ->
            val week = weekDao.getWeek(weekId) ?: return@forEachIndexed
            if (week.orderIndex != index) {
                weekDao.update(week.copy(orderIndex = index))
            }
        }
    }

    // ---------- Days ----------

    fun observeDayWithExercises(dayId: Long): Flow<DayWithExercises?> =
        dayDao.observeDayWithExercises(dayId).map { day ->
            day?.copy(exercises = day.exercises.sortedBy { ex -> ex.orderIndex })
        }

    suspend fun addDay(weekId: Long, title: String, warmupMinutes: Int = 5, note: String = ""): Long {
        val nextIndex = dayDao.getMaxOrderIndex(weekId) + 1
        return dayDao.insert(
            DayEntity(
                weekId = weekId,
                orderIndex = nextIndex,
                title = title,
                warmupMinutes = warmupMinutes,
                note = note
            )
        )
    }

    suspend fun updateDay(day: DayEntity) = dayDao.update(day)

    suspend fun deleteDay(day: DayEntity) = dayDao.delete(day)

    /** Persists a full new ordering for days within one week; see [reorderWeeks]. */
    suspend fun reorderDays(orderedDayIds: List<Long>) {
        orderedDayIds.forEachIndexed { index, dayId ->
            val day = dayDao.getDay(dayId) ?: return@forEachIndexed
            if (day.orderIndex != index) {
                dayDao.update(day.copy(orderIndex = index))
            }
        }
    }

    // ---------- Exercises ----------

    suspend fun addExercise(
        dayId: Long,
        name: String,
        warmupSets: Int,
        workingSets: Int,
        targetRepsLow: Int,
        targetRepsHigh: Int,
        restSeconds: Int,
        note: String = "",
        videoUrl: String = ""
    ): Long {
        val nextIndex = exerciseDao.getMaxOrderIndex(dayId) + 1
        return exerciseDao.insert(
            ExerciseEntity(
                dayId = dayId,
                orderIndex = nextIndex,
                name = name,
                warmupSets = warmupSets,
                workingSets = workingSets,
                targetRepsLow = targetRepsLow,
                targetRepsHigh = targetRepsHigh,
                restSeconds = restSeconds,
                note = note,
                videoUrl = videoUrl
            )
        )
    }

    suspend fun updateExercise(exercise: ExerciseEntity) = exerciseDao.update(exercise)

    suspend fun deleteExercise(exercise: ExerciseEntity) = exerciseDao.delete(exercise)

    suspend fun getExercise(exerciseId: Long): ExerciseEntity? = exerciseDao.getExercise(exerciseId)

    fun observeExercise(exerciseId: Long): Flow<ExerciseEntity?> = exerciseDao.observeExercise(exerciseId)

    /** Persists a full new ordering for exercises within one day; see [reorderWeeks]. */
    suspend fun reorderExercises(orderedExerciseIds: List<Long>) {
        orderedExerciseIds.forEachIndexed { index, exerciseId ->
            val exercise = exerciseDao.getExercise(exerciseId) ?: return@forEachIndexed
            if (exercise.orderIndex != index) {
                exerciseDao.update(exercise.copy(orderIndex = index))
            }
        }
    }

    // ---------- Sessions ----------

    /** Resumes an in-progress session for this day if one exists, else starts a new one. */
    suspend fun startOrResumeSession(dayId: Long): Long {
        val existing = sessionDao.getInProgressSessionForDay(dayId)
        if (existing != null) return existing.sessionId
        val dayTitle = dayDao.getDay(dayId)?.title ?: ""
        return sessionDao.insert(
            WorkoutSessionEntity(
                dayId = dayId,
                dayTitle = dayTitle,
                startedAtEpochMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun completeSession(sessionId: Long) {
        val session = sessionDao.getSession(sessionId) ?: return
        sessionDao.update(
            session.copy(
                endedAtEpochMillis = System.currentTimeMillis(),
                isCompleted = true
            )
        )
    }

    suspend fun discardSession(session: WorkoutSessionEntity) = sessionDao.delete(session)

    suspend fun getSession(sessionId: Long): WorkoutSessionEntity? = sessionDao.getSession(sessionId)

    /** Parses a session's persisted skipped-warmup exerciseIds into a usable set. */
    private fun parseSkippedWarmupIds(session: WorkoutSessionEntity): Set<Long> =
        session.skippedWarmupExerciseIds
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .toSet()

    suspend fun getSkippedWarmupExerciseIds(sessionId: Long): Set<Long> {
        val session = sessionDao.getSession(sessionId) ?: return emptySet()
        return parseSkippedWarmupIds(session)
    }

    /**
     * Persists that the warmup for [exerciseId] was skipped in this
     * session, so the decision survives the user backing out of the live
     * workout screen and resuming it later.
     */
    suspend fun markWarmupSkipped(sessionId: Long, exerciseId: Long) {
        val session = sessionDao.getSession(sessionId) ?: return
        val current = parseSkippedWarmupIds(session)
        if (exerciseId in current) return
        sessionDao.update(session.copy(skippedWarmupExerciseIds = (current + exerciseId).joinToString(",")))
    }

    fun observeCompletedSessions(): Flow<List<WorkoutSessionEntity>> = sessionDao.observeCompletedSessions()

    fun observeCompletedSessionsForDay(dayId: Long): Flow<List<WorkoutSessionEntity>> =
        sessionDao.observeCompletedSessionsForDay(dayId)

    fun observeSessionWithLoggedSets(sessionId: Long): Flow<SessionWithLoggedSets?> =
        sessionDao.observeSessionWithLoggedSets(sessionId)

    // ---------- Logged sets ----------

    fun observeSetsForExerciseInSession(sessionId: Long, exerciseId: Long): Flow<List<LoggedSetEntity>> =
        loggedSetDao.observeSetsForExerciseInSession(sessionId, exerciseId)

    fun observeHistoryForExercise(exerciseId: Long): Flow<List<LoggedSetEntity>> =
        loggedSetDao.observeHistoryForExercise(exerciseId)

    /** Working-set history matched by exercise name, across every week it appears in. */
    fun observeWorkingHistoryForExerciseName(exerciseName: String): Flow<List<LoggedSetEntity>> =
        loggedSetDao.observeWorkingHistoryForExerciseName(exerciseName)

    suspend fun getMostRecentSetBeforeSession(exerciseId: Long, excludingSessionId: Long): LoggedSetEntity? =
        loggedSetDao.getMostRecentSetBeforeSession(exerciseId, excludingSessionId)

    /**
     * Your heaviest working set from the last time you did this exercise —
     * used to show "Last used: 80kg x 8" on an exercise's plan card, so
     * when you start a new week you can see what weight to aim for before
     * you even begin a live workout.
     *
     * Matches by [exerciseName] rather than exerciseId, so this carries
     * across every week that has an exercise with that name — e.g. the
     * same "Bench Press" added separately to Week 1 and Week 2 shares one
     * history, which is what a multi-week program with a repeating
     * routine needs. [excludingSessionId], when >= 0, leaves out that one
     * session (used during a live workout so "last time" never shows a
     * set you just logged a moment ago in the current session).
     */
    suspend fun getLastTopWorkingSet(exerciseName: String, excludingSessionId: Long = -1): LoggedSetEntity? {
        if (exerciseName.isBlank()) return null
        val sessionId = loggedSetDao.getMostRecentSessionIdForExerciseName(exerciseName, excludingSessionId)
            ?: return null
        return loggedSetDao.getHeaviestWorkingSetInSessionByName(exerciseName, sessionId)
    }

    suspend fun logSet(
        sessionId: Long,
        exerciseId: Long,
        isWarmup: Boolean,
        setNumber: Int,
        weight: Double,
        reps: Int,
        note: String = "",
        extraParts: String = ""
    ): Long {
        val exerciseName = exerciseDao.getExercise(exerciseId)?.name ?: ""
        return loggedSetDao.insert(
            LoggedSetEntity(
                sessionId = sessionId,
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                isWarmup = isWarmup,
                setNumber = setNumber,
                weight = weight,
                reps = reps,
                note = note,
                loggedAtEpochMillis = System.currentTimeMillis(),
                extraParts = extraParts
            )
        )
    }

    suspend fun updateLoggedSet(loggedSet: LoggedSetEntity) = loggedSetDao.update(loggedSet)

    suspend fun deleteLoggedSet(loggedSet: LoggedSetEntity) = loggedSetDao.delete(loggedSet)

    // ---------- Bodyweight tracking ----------

    fun observeAllWeightEntries(): Flow<List<WeightEntryEntity>> = weightEntryDao.observeAllEntries()

    fun observeLatestWeightEntry(): Flow<WeightEntryEntity?> = weightEntryDao.observeLatestEntry()

    suspend fun logWeightEntry(weight: Double, note: String = "", loggedAtEpochMillis: Long = System.currentTimeMillis()): Long =
        weightEntryDao.insert(WeightEntryEntity(weight = weight, note = note, loggedAtEpochMillis = loggedAtEpochMillis))

    suspend fun updateWeightEntry(entry: WeightEntryEntity) = weightEntryDao.update(entry)

    suspend fun deleteWeightEntry(entry: WeightEntryEntity) = weightEntryDao.delete(entry)
}
