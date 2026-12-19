package com.chekofit.app

import com.chekofit.app.data.BodyMeasurement
import com.chekofit.app.data.BodyType
import org.junit.Assert.*
import org.junit.Test

class BodyPanelTest {
    @Test fun preciseInputAndBoundaries() {
        assertEquals(7205, parseBodyValue("72,05"))
        assertEquals(7210, parseBodyValue("72.1"))
        assertEquals(1, parseBodyValue("0,01"))
        for (bad in listOf("", "0", "-1", "1000", "1.111", "1e2", "1,2.3")) assertNull(parseBodyValue(bad))
    }

    @Test fun localDateAndTypeFiltering() {
        val row = BodyMeasurement(recordedAt = 20000, measurementType = BodyType.WEIGHT, value = 7350)
        val previous = row.copy(recordedAt = 19994)
        val older = row.copy(recordedAt = 19993)
        val values = listOf(previous, older, row.copy(recordedAt = 20001), row, row.copy(measurementType = BodyType.ARM))
        assertEquals(listOf(row, previous), bodyPeriod(values, BodyType.WEIGHT, 20000, 7))
        assertEquals(listOf(row, previous, older), bodyPeriod(values, BodyType.WEIGHT, 20000, 0))
    }
}
