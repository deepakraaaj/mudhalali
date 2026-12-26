package com.kadai.app

import com.kadai.app.feature.setup.*
import org.junit.Assert.*
import org.junit.Test

class PinFlowTest {
    private val old = { pin: String -> pin == "1234" }

    @Test fun `a first PIN is asked twice`() {
        val once = PinFlow.start(PinTask.SET, false).entered("0000", old)
        assertEquals(PinStep.AGAIN, once.step)
        assertEquals(PinFlow(PinTask.SET, PinStep.DONE, "0000"), once.entered("0000", old))
        assertEquals(PinFlow(PinTask.SET, PinStep.NEW, null, PinProblem.DIFFERENT), once.entered("0001", old))
    }

    @Test fun `an existing PIN is needed for every task`() {
        for (task in PinTask.entries) {
            val start = PinFlow.start(task, true)
            assertEquals(PinStep.OLD, start.step)
            assertEquals(start.copy(problem = PinProblem.WRONG), start.entered("9999", old))
        }
        assertEquals(PinFlow(PinTask.REMOVE, PinStep.DONE), PinFlow.start(PinTask.REMOVE, true).entered("1234", old))
        assertEquals(PinFlow(PinTask.CHANGE, PinStep.NEW), PinFlow.start(PinTask.CHANGE, true).ownerProved())
    }
}
