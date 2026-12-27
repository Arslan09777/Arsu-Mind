package app.arsumind.android.core.tools

import java.math.BigDecimal
import java.math.RoundingMode

data class GstBreakdown(
    val taxableAmount: BigDecimal,
    val gstRatePercent: BigDecimal,
    val gstAmount: BigDecimal,
    val cgst: BigDecimal,
    val sgst: BigDecimal,
    val grandTotal: BigDecimal
)

data class NumericStats(
    val count: Int,
    val sum: BigDecimal,
    val average: BigDecimal,
    val min: BigDecimal,
    val max: BigDecimal,
    val duplicateCount: Int,
    val missingCount: Int
)

/**
 * Deterministic local BigDecimal financial & data analysis engine.
 * Never delegates currency arithmetic to LLMs.
 */
object FinanceCalculator {

    fun lineTotal(quantity: BigDecimal, unitPrice: BigDecimal): BigDecimal =
        quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP)

    fun applyDiscount(amount: BigDecimal, discountPercent: BigDecimal): BigDecimal {
        val factor = BigDecimal.ONE.subtract(
            discountPercent.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)
        )
        return amount.multiply(factor).setScale(2, RoundingMode.HALF_UP)
    }

    fun calculateGst(taxableAmount: BigDecimal, gstRatePercent: BigDecimal): GstBreakdown {
        val gst = taxableAmount.multiply(gstRatePercent)
            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
        val half = gst.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP)
        return GstBreakdown(
            taxableAmount = taxableAmount.setScale(2, RoundingMode.HALF_UP),
            gstRatePercent = gstRatePercent,
            gstAmount = gst,
            cgst = half,
            sgst = gst.subtract(half),
            grandTotal = taxableAmount.add(gst).setScale(2, RoundingMode.HALF_UP)
        )
    }

    fun profitAndMargin(costPrice: BigDecimal, sellingPrice: BigDecimal): Pair<BigDecimal, BigDecimal> {
        val profit = sellingPrice.subtract(costPrice).setScale(2, RoundingMode.HALF_UP)
        val marginPct = if (sellingPrice.compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal.ZERO
        } else {
            profit.multiply(BigDecimal.valueOf(100))
                .divide(sellingPrice, 2, RoundingMode.HALF_UP)
        }
        return profit to marginPct
    }

    fun analyzeColumn(rawValues: List<String>): NumericStats {
        val missing = rawValues.count { it.isBlank() }
        val nonBlank = rawValues.filter { it.isNotBlank() }
        val normalized = nonBlank.map { it.replace("₹", "").replace(",", "").trim() }
        val dupes = normalized.size - normalized.toSet().size
        val nums = normalized.mapNotNull { it.toBigDecimalOrNull() }
        if (nums.isEmpty()) {
            return NumericStats(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, dupes, missing)
        }
        val sum = nums.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }.setScale(2, RoundingMode.HALF_UP)
        val avg = sum.divide(BigDecimal.valueOf(nums.size.toLong()), 2, RoundingMode.HALF_UP)
        val min = nums.minOrNull()!!.setScale(2, RoundingMode.HALF_UP)
        val max = nums.maxOrNull()!!.setScale(2, RoundingMode.HALF_UP)
        return NumericStats(nums.size, sum, avg, min, max, dupes, missing)
    }

    fun formatInr(amount: BigDecimal): String = "₹${amount.setScale(2, RoundingMode.HALF_UP).toPlainString()}"
}
