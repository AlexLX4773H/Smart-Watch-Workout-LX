package com.reppulse.wear.feedback

sealed interface FeedbackEvent {
    data class RepCounted(val currentRep: Int, val targetReps: Int) : FeedbackEvent
    data class HalfwayCompleted(val currentRep: Int, val targetReps: Int) : FeedbackEvent
    data class FinalRepWarning(
        val remainingReps: Int,
        val currentRep: Int,
        val targetReps: Int,
    ) : FeedbackEvent

    data class SetCompleted(val setNumber: Int, val restSeconds: Int) : FeedbackEvent
    data object Rest10sWarning : FeedbackEvent
    data class RestCountdown(val secondsRemaining: Int) : FeedbackEvent
    data class RestCompleteGo(
        val nextSetNumber: Int,
        val nextTargetReps: Int,
        val exerciseName: String,
    ) : FeedbackEvent

    data class WorkoutComplete(val totalReps: Int) : FeedbackEvent
}
