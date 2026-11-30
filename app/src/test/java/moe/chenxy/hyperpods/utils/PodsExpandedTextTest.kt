package moe.chenxy.hyperpods.utils

import moe.chenxy.hyperpods.utils.data.BatteryParams
import moe.chenxy.hyperpods.utils.data.PodBatteryParams
import org.junit.Assert.*
import org.junit.Test

/**
 * 超级岛电量文本的当前布局：两只耳机在前、充电盒在最后，三种读数并进同一行。
 * 分隔符是三个空格，改格式时这里要一起改。
 */
class PodsExpandedTextTest {
    private fun text(battery: BatteryParams, warning: String = "") =
        PodsIslandData.expandedText(battery, "左", "右", "充电盒", warning)

    private fun battery(leftInCase: Boolean = true, rightInCase: Boolean = false,
        case: PodBatteryParams? = PodBatteryParams(96, isConnected = true)) = BatteryParams(
        left = PodBatteryParams(100, isConnected = true, isInCase = leftInCase),
        right = PodBatteryParams(85, isConnected = true, isInCase = rightInCase), case = case)

    @Test fun caseBatteryAppendsToTheSameLineInsteadOfAddingARow() {
        val withoutCase = text(battery(case = null))
        assertEquals("左：100%   右：85%", withoutCase.title)
        for ((left, right) in listOf(true to false, false to true, true to true)) {
            val withCase = text(battery(left, right))
            assertEquals("左：100%   右：85%   充电盒：96%", withCase.title)
            assertEquals("", withCase.content)
            assertEquals("", withCase.hintContent)
            assertFalse(withCase.title.contains('\n'))
        }
    }

    @Test fun zeroAndFullCaseBatteryAndChargingStayOnOneLine() {
        for (level in listOf(0, 100)) {
            val result = text(battery(case = PodBatteryParams(level, isConnected = true, isCharging = true)))
            assertEquals("左：100%   右：85%   充电盒：$level% ⚡", result.title)
            assertEquals("", result.content)
        }
    }

    @Test fun absentStaleOrInvalidCaseReadingsDoNotLeakIntoTheCard() {
        val cases = listOf(battery(false, false), battery(case = null),
            battery(case = PodBatteryParams(96, isConnected = false)),
            battery(case = PodBatteryParams(255, isConnected = true)),
            battery(case = PodBatteryParams(-1, isConnected = true)))
        for (battery in cases) {
            val result = text(battery)
            assertEquals("左：100%   右：85%", result.title)
            assertEquals("", result.content)
            assertEquals("", result.hintContent)
        }
    }

    @Test fun warningAndIndependentEarLevelsAreNotLostWhenTheCaseAppears() {
        val result = text(battery(), "右耳电量低")
        assertEquals("左：100%   右：85%   充电盒：96%", result.title)
        assertEquals("右耳电量低", result.content)
        assertEquals("", result.hintContent)
    }

    @Test fun unknownEarsAndPerEarChargingKeepTheirExistingMeaning() {
        val result = text(BatteryParams(left = null,
            right = PodBatteryParams(0, isConnected = true, isCharging = true)))
        assertEquals("左：--   右：0% ⚡", result.title)
        assertEquals("", result.hintContent)
    }
}
