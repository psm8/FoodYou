package io.github.psm8.kcalibi.shopreceipts

import io.github.psm8.kcalibi.assumedeating.food
import io.github.psm8.kcalibi.assumedeating.grams
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ReceiptFoodTest {
    private val at = Instant.parse("2026-01-10T18:00:00Z")
    private val yoghurt = Barcode("5900000000001")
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
    fun markNotMine_worksOnlyOnAnAddedLine() {
        val outcomes = arrayOf(0 to added, 1 to LineOutcome.NoFood, 2 to LineOutcome.NotMine(pack))
        val before = listOf(decided("1", *outcomes))
        fun mark(number: Int) =
            before.handle(ReceiptFoodCommand.MarkNotMine(line(number), rest, isPartGone = true))

        assertEquals(
            listOf<ReceiptFoodEvent>(ReceiptLineNotMineEvent(line(0), rest, isPartGone = true)),
            mark(0),
        )
        assertEquals(emptyList(), mark(1) + mark(2) + mark(3))
    }

    @Test
    fun takeBack_worksOnlyOnALineThatIsNotMine() {
        val outcomes = arrayOf(0 to LineOutcome.NotMine(pack), 1 to LineOutcome.NoFood, 2 to added)
        val before = listOf(decided("1", *outcomes))
        val batchId = BatchId()
        fun takeBack(number: Int) =
            before.handle(ReceiptFoodCommand.TakeBack(line(number), batchId))

        assertEquals(listOf<ReceiptFoodEvent>(ReceiptLineMineEvent(line(0), batchId)), takeBack(0))
        assertEquals(emptyList(), takeBack(1) + takeBack(2) + takeBack(3))
    }

    @Test
    fun notMineAndMine_changeTheLineAndWhatLaterLinesOfTheProductStartAs() {
        val events = mutableListOf<ReceiptFoodEvent>(decided("1", 0 to added))

        events += ReceiptLineNotMineEvent(line(0), rest, isPartGone = true)
        assertEquals(
            ReceiptFood(
                mapOf(
                    line(0) to
                        KnownLine(yoghurt, LineOutcome.NotMine(pack), at, rest, isPartGone = true)
                ),
                notMine = setOf(yoghurt),
            ),
            events.toReceiptFood(),
        )

        val batchId = BatchId()
        events += ReceiptLineMineEvent(line(0), batchId)
        assertEquals(
            ReceiptFood(
                mapOf(
                    line(0) to
                        KnownLine(yoghurt, LineOutcome.Added(batchId, pack), at, isPartGone = true)
                ),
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
