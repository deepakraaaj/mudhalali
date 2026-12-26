package com.kadai.app.feature.setup

enum class PinTask { SET, CHANGE, REMOVE }
enum class PinStep { OLD, NEW, AGAIN, DONE }
enum class PinProblem { WRONG, DIFFERENT }

/** Setting, changing or removing the money PIN, one four-digit entry at a time. */
data class PinFlow(val task: PinTask, val step: PinStep, val newPin: String? = null, val problem: PinProblem? = null) {

    fun entered(pin: String, isOld: (String) -> Boolean): PinFlow = when (step) {
        PinStep.OLD -> if (isOld(pin)) ownerProved() else copy(problem = PinProblem.WRONG)
        PinStep.NEW -> copy(step = PinStep.AGAIN, newPin = pin, problem = null)
        PinStep.AGAIN -> if (pin == newPin) copy(step = PinStep.DONE, problem = null) else copy(step = PinStep.NEW, newPin = null, problem = PinProblem.DIFFERENT)
        PinStep.DONE -> this
    }

    /** The old PIN was right, or the phone's own lock was opened instead. */
    fun ownerProved(): PinFlow = copy(step = if (task == PinTask.REMOVE) PinStep.DONE else PinStep.NEW, problem = null)

    companion object {
        /** An existing PIN is always asked for first, whatever the task. */
        fun start(task: PinTask, hasPin: Boolean) = PinFlow(task, if (hasPin) PinStep.OLD else PinStep.NEW)
    }
}
