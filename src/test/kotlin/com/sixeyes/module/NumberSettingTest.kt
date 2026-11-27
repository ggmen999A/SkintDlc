package com.sixeyes.module

import com.sixeyes.module.setting.NumberSetting
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Regression for the ClickGui crash: a percent unit used to be interpolated into
 * the format string, so `String.format("%.1f%")` threw
 * `UnknownFormatConversionException` as soon as a module with `unit = "%"` was
 * rendered.
 */
class NumberSettingTest {

    private fun setting(value: Double, unit: String, precision: Int) =
        NumberSetting(
            name = "Test",
            defaultValue = value,
            min = 0.0,
            max = 100.0,
            step = 0.1,
            precision = precision,
            unit = unit
        )

    @Test
    fun percentUnitIsNotTreatedAsAFormatConversion() {
        assertEquals("3.0%", setting(3.0, "%", 1).getFormattedValue())
        assertEquals("15%", setting(15.0, "%", 0).getFormattedValue())
        assertEquals("0.5%", setting(0.5, "%", 1).getFormattedValue())
    }

    @Test
    fun otherUnitsStillRender() {
        assertEquals("3.00m", setting(3.0, "m", 2).getFormattedValue())
        assertEquals("90°", setting(90.0, "°", 0).getFormattedValue())
        assertEquals("160ms", setting(160.0, "ms", 0).getFormattedValue())
        assertEquals("2.5", setting(2.5, "", 1).getFormattedValue())
    }

    @Test
    fun unitMayContainSeveralSpecialCharacters() {
        assertEquals("1.5%/t", setting(1.5, "%/t", 1).getFormattedValue())
    }
}
