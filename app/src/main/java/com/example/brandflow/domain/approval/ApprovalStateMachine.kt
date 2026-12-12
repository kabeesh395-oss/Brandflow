package com.example.brandflow.domain.approval

import com.example.brandflow.domain.model.AuditAction
import com.example.brandflow.domain.model.DraftStatus

sealed interface TransitionValidationResult {
    data class Allowed(val auditAction: AuditAction) : TransitionValidationResult
    data class Rejected(val reason: String) : TransitionValidationResult
}

sealed interface ConcurrencyValidationResult {
    data object Valid : ConcurrencyValidationResult
    data class StaleVersion(
        val expectedVersion: Long,
        val actualVersion: Long,
        val message: String
    ) : ConcurrencyValidationResult
}

/**
 * Pure-Kotlin approval workflow state machine and universal optimistic concurrency validator.
 *
 * Security invariants:
 * - Mirrors firestore.rules transition graph 1:1.
 * - Approval NEVER triggers autonomous social publishing as a side effect.
 * - Every content edit AND every approval transition must supply exact expectedVersion.
 */
object ApprovalStateMachine {

    const val AUTONOMOUS_PUBLISHING_SIDE_EFFECT_ENABLED: Boolean = false

    private val allowedTransitions: Map<DraftStatus, Set<DraftStatus>> = mapOf(
        DraftStatus.DRAFT to setOf(DraftStatus.PENDING_APPROVAL),
        DraftStatus.PENDING_APPROVAL to setOf(DraftStatus.APPROVED, DraftStatus.CHANGES_REQUESTED),
        DraftStatus.CHANGES_REQUESTED to setOf(DraftStatus.PENDING_APPROVAL, DraftStatus.DRAFT),
        DraftStatus.APPROVED to setOf(DraftStatus.CHANGES_REQUESTED)
    )

    fun allowedNextStatuses(current: DraftStatus): Set<DraftStatus> =
        allowedTransitions[current].orEmpty()

    fun canEditContent(status: DraftStatus): Boolean =
        status == DraftStatus.DRAFT || status == DraftStatus.CHANGES_REQUESTED

    fun canDeleteDraft(status: DraftStatus): Boolean =
        status == DraftStatus.DRAFT || status == DraftStatus.CHANGES_REQUESTED

    fun validateExpectedVersion(
        expectedVersion: Long,
        actualVersion: Long
    ): ConcurrencyValidationResult {
        if (expectedVersion < 1L || actualVersion < 1L) {
            return ConcurrencyValidationResult.StaleVersion(
                expectedVersion = expectedVersion,
                actualVersion = actualVersion,
                message = "Invalid draft version detected. Reload the draft before retrying."
            )
        }
        return if (expectedVersion == actualVersion) {
            ConcurrencyValidationResult.Valid
        } else {
            ConcurrencyValidationResult.StaleVersion(
                expectedVersion = expectedVersion,
                actualVersion = actualVersion,
                message = "Draft changed concurrently (reviewed v$expectedVersion, latest is v$actualVersion). Reload before editing or approving."
            )
        }
    }

    fun validateTransition(
        from: DraftStatus,
        to: DraftStatus
    ): TransitionValidationResult {
        if (from == to) {
            return TransitionValidationResult.Rejected("Draft is already in ${from.displayName} state.")
        }
        val permitted = allowedTransitions[from].orEmpty()
        if (to !in permitted) {
            return TransitionValidationResult.Rejected(
                "Transition from ${from.displayName} to ${to.displayName} is not allowed."
            )
        }
        val action = when (to) {
            DraftStatus.PENDING_APPROVAL -> AuditAction.DRAFT_SUBMITTED
            DraftStatus.APPROVED -> AuditAction.DRAFT_APPROVED
            DraftStatus.CHANGES_REQUESTED -> {
                if (from == DraftStatus.APPROVED) AuditAction.DRAFT_REOPENED
                else AuditAction.DRAFT_CHANGES_REQUESTED
            }
            DraftStatus.DRAFT -> AuditAction.DRAFT_REOPENED
        }
        return TransitionValidationResult.Allowed(action)
    }

    fun validateContentEdit(
        currentStatus: DraftStatus,
        expectedVersion: Long,
        actualVersion: Long
    ): Result<Long> {
        if (!canEditContent(currentStatus)) {
            return Result.failure(
                IllegalStateException(
                    "Draft in ${currentStatus.displayName} cannot be edited directly. Request changes first."
                )
            )
        }
        return when (val versionCheck = validateExpectedVersion(expectedVersion, actualVersion)) {
            ConcurrencyValidationResult.Valid -> Result.success(actualVersion + 1L)
            is ConcurrencyValidationResult.StaleVersion ->
                Result.failure(StaleDraftVersionException(versionCheck.expectedVersion, versionCheck.actualVersion, versionCheck.message))
        }
    }
}

class StaleDraftVersionException(
    val expectedVersion: Long,
    val actualVersion: Long,
    override val message: String
) : IllegalStateException(message)
