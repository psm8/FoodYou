package io.github.psm8.kcalibi.shopreceipts

import io.github.psm8.kcalibi.assumedeating.food
import io.github.psm8.kcalibi.assumedeating.grams
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ReceiptFoodTest {
    private val at = Instant.parse("2026-01-10T18:00:00Z")
    private val yoghurt = ShopProduct.Public(Barcode("5900000000001"))
    private val pack = food("Yoghurt", grams(400.0))
    private val rest = food("Yoghurt", grams(150.0))
    private val added = LineOutcome.Added(BatchId(), pack)

    @Test
    fun decide_leavesOutLinesThatAreDecided() {
        val before = listOf(decided("1", 0 to added))

        val both = decide("1", 0 to LineOutcome.NoFood, 1 to LineOutcome.NoFood)
        assertEquals(listOf(decided("1", 1 to LineOutcome.NoFood)), before.handle(both))
        assertEquals(emptyList(), before.handle(decide("1", 0 to LineOutcome.NoFood)))
        // The same number on another receipt is another line.
        assertEquals(listOf(decided("2", 0 to added)), before.handle(decide("2", 0 to added)))
    }

    @Test
    fun confirm_worksOnlyOnUnconfirmedLines() {
        val unconfirmed = LineOutcome.Unconfirmed(pack)
        val outcomes = arrayOf(0 to unconfirmed, 1 to LineOutcome.NotMine(pack), 2 to unconfirmed)
        val before = listOf(decided("1", *outcomes))
        fun confirm(vararg numbers: Int) =
            before.handle(
                ReceiptFoodCommand.Confirm(
                    ReceiptId(Shop.Biedronka, "1"),
                    numbers.map { DecidedLine(it, yoghurt, added) },
                    at,
                )
            )

        val confirmed = confirm(0, 1, 3).single() as ReceiptLinesConfirmedEvent
        assertEquals(listOf(0), confirmed.lines.map { it.number })
        assertEquals(emptyList(), confirm(1, 3))
    }

    @Test
    fun sameMatchAgain_storesNothing() {
        val notFood = ReceiptFoodCommand.Match(yoghurt, ProductMatch.NotFood, line(0), at)

        val stored = emptyList<ReceiptFoodEvent>().handle(notFood)

        assertEquals(1, stored.size)
        assertEquals(emptyList(), stored.handle(notFood))
    }

    @Test
    fun markNotMine_worksOnlyOnAnAddedLine() {
        val outcomes = arrayOf(0 to added, 1 to LineOutcome.NoFood, 2 to LineOutcome.NotMine(pack))
        val before = listOf(decided("1", *outcomes))
        fun mark(number: Int) = before.handle(ReceiptFoodCommand.MarkNotMine(line(number), rest))

        assertEquals(
            listOf<ReceiptFoodEvent>(ReceiptLineNotMineEvent(line(0), rest)),
            mark(0),
        )
        assertEquals(emptyList(), mark(1) + mark(2) + mark(3))
    }

    @Test
    fun takeBack_worksOnlyOnALineThatIsNotMine() {
        val outcomes = arrayOf(0 to LineOutcome.NotMine(pack), 1 to LineOutcome.NoFood, 2 to added)
        val before = listOf(decided("1", *outcomes))
        fun takeBack(number: Int) = before.handle(ReceiptFoodCommand.TakeBack(line(number), added))

        assertEquals(listOf<ReceiptFoodEvent>(ReceiptLineMineEvent(line(0), added)), takeBack(0))
        assertEquals(emptyList(), takeBack(1) + takeBack(2) + takeBack(3))
    }

    @Test
    fun notMineAndMine_changeTheLineAndWhatLaterLinesOfTheProductStartAs() {
        val events = mutableListOf<ReceiptFoodEvent>(decided("1", 0 to added))

        events += ReceiptLineNotMineEvent(line(0), rest)
        assertEquals(
            ReceiptFood(
                mapOf(
                    line(0) to
                        KnownLine(yoghurt, LineOutcome.NotMine(pack), at, rest, wasInStash = true)
                ),
                notMine = setOf(yoghurt),
            ),
            events.toReceiptFood(),
        )

        val addedAgain = LineOutcome.Added(BatchId(), rest)
        events += ReceiptLineMineEvent(line(0), addedAgain)
        assertEquals(
            ReceiptFood(
                mapOf(line(0) to KnownLine(yoghurt, addedAgain, at, wasInStash = true)),
                notMine = emptySet(),
            ),
            events.toReceiptFood(),
        )
    }

    private fun List<ReceiptFoodEvent>.handle(command: ReceiptFoodCommand) =
        receiptFoodDecider.decide(command, toReceiptFood())

    private fun line(number: Int) = ReceiptLineId(ReceiptId(Shop.Biedronka, "1"), number)

    private fun decide(receipt: String, vararg outcomes: Pair<Int, LineOutcome.Decided>) =
        ReceiptFoodCommand.Decide(ReceiptId(Shop.Biedronka, receipt), outcomes.lines(), at)

    private fun decided(receipt: String, vararg outcomes: Pair<Int, LineOutcome.Decided>) =
        ReceiptLinesDecidedEvent(ReceiptId(Shop.Biedronka, receipt), outcomes.lines(), at)

    private fun Array<out Pair<Int, LineOutcome.Decided>>.lines() = map { (number, outcome) ->
        DecidedLine(number, yoghurt, outcome)
    }
}
