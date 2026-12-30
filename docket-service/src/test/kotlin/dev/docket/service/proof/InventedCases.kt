package dev.docket.service.proof

import dev.docket.domain.duty.Approval
import dev.docket.domain.duty.Invoice
import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.money.Pence
import dev.docket.domain.tariff.CommodityCode
import dev.docket.domain.tariff.DocumentCode
import dev.docket.domain.tariff.Origin
import kotlin.random.Random

/** Goods with a saved tariff file, and the documents that make their duty clear. */
private enum class Goods(val code: String, vararg val documents: String) {
    TUBES("7612100000", "Y053", "Y956", "Y976"),
    COATED_GARMENTS("6113009000"),
    RUBBER_GARMENTS("6113001000"),

    /** No document makes these two clear: one has a duty by weight, the other one an unknown measure. */
    POULTRY("0207541000"),
    LOUDSPEAKERS("8518290010"),
}

private val CLEAR = listOf(Goods.TUBES, Goods.COATED_GARMENTS, Goods.RUBBER_GARMENTS)
private val UNCLEAR = listOf(Goods.POULTRY, Goods.LOUDSPEAKERS)

/** One invoice, and what a person approves for it, in this order. */
internal class Case(val invoice: Invoice, val approvals: List<Pair<Int, Approval>>)

/** The same [random] gives the same invoices. About one in ten can never be filed without a broker. */
internal class InventedCases(private val random: Random) {
    fun next(number: Int): Case {
        val goods = List(random.nextInt(1, 4)) { CLEAR.random(random) }.toMutableList()
        if (random.nextInt(10) == 0) goods[random.nextInt(goods.size)] = UNCLEAR.random(random)
        val lines = goods.mapIndexed { index, item ->
            InvoiceLine(index + 1, item.name.lowercase(), Pence(random.nextLong(100, 1_000_000)), Origin("US"))
        }
        val approvals = goods.mapIndexed { index, item -> index + 1 to approval(item, item.documents.toList()) }
        // Sometimes the documents are named only with the second try.
        val firstTry = goods.indexOf(Goods.TUBES).takeIf { it >= 0 && random.nextInt(4) == 0 }
            ?.let { listOf(it + 1 to approval(Goods.TUBES, emptyList())) }.orEmpty()
        val invoice = Invoice("INV-$number", lines, costs(), costs())
        return Case(invoice, firstTry + approvals.shuffled(random))
    }

    private fun costs() = Pence(random.nextLong(0, 50_000))

    private fun approval(goods: Goods, documents: List<String>) =
        Approval(CommodityCode(goods.code), documents.map(::DocumentCode).toSet(), "Alex Example")
}
