package com.dailystrength.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.dailystrength.domain.repository.StreakRepository
import com.dailystrength.domain.streak.StreakCalculator
import com.dailystrength.domain.util.DateProvider
import com.dailystrength.notification.StreakNotifier
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * End-of-day streak reminders. Runs at two fixed local times — an evening nudge and a last call before
 * midnight — and only notifies when today's workout hasn't been completed yet, so it's never noise
 * (Never Zero, Duolingo-style "save your streak").
 */
@HiltWorker
class StreakReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val streakRepository: StreakRepository,
    private val dateProvider: DateProvider,
    private val notifier: StreakNotifier,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val today = dateProvider.todayEpochDay()
        val raw = streakRepository.getStreak()
        if (raw.isCompletedToday(today)) return Result.success()

        // If yesterday was completed the streak is still alive today; show the number at stake.
        val streak = StreakCalculator.reconcile(raw, today)
        val lastCall = inputData.getBoolean(KEY_LAST_CALL, false)
        notifier.notifyStreakAtRisk(streak.currentStreak, lastCall)
        return Result.success()
    }

    companion object {
        private const val KEY_LAST_CALL = "last_call"
        private const val LEGACY_WORK = "streak_reminder"
        private const val EVENING_WORK = "streak_reminder_evening"
        private const val LAST_CALL_WORK = "streak_reminder_last_call"
        private val EVENING = LocalTime.of(20, 0)
        private val LAST_CALL = LocalTime.of(22, 30)

        /**
         * Schedules both daily reminders aligned to local wall-clock time. Called on every app start;
         * re-enqueueing recomputes the delay so the reminders stay anchored to 20:00 and 22:30.
         */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY_WORK)
            enqueueDaily(wm, EVENING_WORK, EVENING, lastCall = false)
            enqueueDaily(wm, LAST_CALL_WORK, LAST_CALL, lastCall = true)
        }

        private fun enqueueDaily(wm: WorkManager, name: String, at: LocalTime, lastCall: Boolean) {
            val request = PeriodicWorkRequestBuilder<StreakReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(at).toMillis(), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(KEY_LAST_CALL to lastCall))
                .build()
            wm.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
        }

        private fun delayUntil(at: LocalTime): Duration {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(at)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next)
        }
    }
}
