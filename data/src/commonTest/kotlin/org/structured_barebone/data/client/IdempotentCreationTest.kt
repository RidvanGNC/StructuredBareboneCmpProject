package org.structured_barebone.data.client

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class IdempotentCreationTest {
    private data class NewItem(val name: String)

    private val item = NewItem("lamp")
    private val creation = IdempotentCreation(waitLimit = 10.seconds)
    private val keys = mutableListOf<String>()

    private fun refusal(status: Int?, code: String? = null, retryAfter: Long? = null) =
        Result.Error(AppError(ErrorKind.UNEXPECTED, code = code, status = status, retryAfterSeconds = retryAfter))

    private val inProgress = refusal(409, ErrorCodes.IDEMPOTENCY_IN_PROGRESS, retryAfter = 2)

    private suspend fun press(content: NewItem = item, vararg answers: Result<Unit>): Result<Unit> {
        val remaining = answers.toMutableList()
        return creation.run(content) { key ->
            keys += key
            remaining.removeAt(0)
        }
    }

    @Test
    fun pressing_again_after_a_lost_answer_sends_the_same_key() = runTest {
        // Without a status no answer arrived; the others say nothing about whether the first attempt was carried out.
        val undecided = listOf(null, 401, 408, 425, 426, 429, 500, 502, 503, 504)
        undecided.forEach { press(item, refusal(it)) }
        press(item, Result.Success(Unit))

        assertEquals(1, keys.toSet().size)
        assertTrue(Regex("[!-~]{1,128}").matches(keys.first()), "the format the backend accepts: ${keys.first()}")
    }

    @Test
    fun a_definite_answer_ends_the_key() = runTest {
        val definite = listOf(Result.Success(Unit), refusal(400), refusal(403), refusal(409, "catalog.item.sku_conflict"), refusal(422))
        definite.forEach { press(item, it) }

        assertEquals(definite.size, keys.toSet().size)
    }

    @Test
    fun other_content_gets_another_key() = runTest {
        press(item, refusal(null))
        press(NewItem("desk"), refusal(null))
        press(NewItem("desk"), refusal(null))

        assertNotEquals(keys[0], keys[1])
        assertEquals(keys[1], keys[2])
    }

    @Test
    fun a_creation_still_in_progress_is_awaited_with_the_same_key() = runTest {
        val result = press(item, inProgress, inProgress, Result.Success(Unit))

        assertIs<Result.Success<Unit>>(result)
        assertEquals(4_000, currentTime)
        assertEquals(3, keys.size)
        assertEquals(1, keys.toSet().size)
    }

    @Test
    fun waiting_has_a_limit_and_keeps_the_key() = runTest {
        val answers = Array<Result<Unit>>(20) { inProgress }
        assertEquals(inProgress, press(item, *answers))
        assertEquals(10_000, currentTime)

        press(item, Result.Success(Unit))
        assertEquals(1, keys.toSet().size)
    }

    @Test
    fun leaving_the_screen_while_waiting_keeps_the_key() = runTest {
        val first = launch { press(item, inProgress, Result.Success(Unit)) }
        runCurrent()
        first.cancel()
        advanceTimeBy(5_000)
        press(item, Result.Success(Unit))

        assertEquals(2, keys.size)
        assertEquals(keys[0], keys[1])
    }
}
