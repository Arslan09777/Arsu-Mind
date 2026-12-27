package app.arsumind.android.core.export

import java.math.BigDecimal
import java.math.RoundingMode

/** Local input only. No model-supplied formulas or inferred tax rates. */
data class BillDraft(
    val seller: String, val client: String, val reference: String,
    val date: String, val lines: String, val tax: String
) {
    fun render(hl: Boolean): String {
        fun money(n: BigDecimal) = n.setScale(2, RoundingMode.HALF_UP)
        fun amount(n: BigDecimal) = "₹" + money(n).toPlainString()
        fun safe(input: String): String {
            val s = input.trim()
            require(s.isNotEmpty() && s.none { it == '|' || it == '\n' || it == '\r' })
            return s
        }
        fun decimal(input: String): BigDecimal {
            val s = input.trim()
            require(Regex("""[0-9]{1,12}(\.[0-9]{1,2})?""").matches(s))
            return BigDecimal(s)
        }
        val rate = decimal(tax.ifBlank { "0" })
        require(rate <= BigDecimal(100))
        val items = lines.lineSequence().filter { it.isNotBlank() }.toList()
        require(items.isNotEmpty())
        var subtotal = BigDecimal.ZERO
        return buildString {
            appendLine("## " + safe(seller))
            appendLine("No. " + safe(reference) + "    ·    " + safe(date))
            appendLine((if (hl) "Client" else "Bill to") + " — " + safe(client))
            appendLine()
            appendLine("| Item | Qty | Unit price | Amount |")
            appendLine("| --- | ---: | ---: | ---: |")
            for (line in items) {
                val parts = line.split('|')
                require(parts.size == 3)
                val name = safe(parts[0])
                val qty = decimal(parts[1])
                require(qty.signum() > 0)
                val price = decimal(parts[2])
                val lineTotal = money(qty * price)
                subtotal += lineTotal
                appendLine("| $name | $qty | ${amount(price)} | ${amount(lineTotal)} |")
            }
            val gst = money((subtotal * rate).movePointLeft(2))
            appendLine()
            appendLine("Subtotal    " + amount(subtotal))
            if (rate.signum() > 0) appendLine("GST ($rate%)    " + amount(gst))
            appendLine("## Grand total    " + amount(subtotal + gst))
        }
    }
}
