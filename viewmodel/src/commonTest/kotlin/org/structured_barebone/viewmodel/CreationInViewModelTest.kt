package org.structured_barebone.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.structured_barebone.data.client.IdempotentCreation
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.Result
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** A form that creates something, the way `data/README.md` describes. */
@OptIn(ExperimentalCoroutinesApi::class)
class CreationInViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class FormViewModel(private val create: suspend (name: String, key: String) -> Result<Unit>) : ViewModel() {
        private val creation = IdempotentCreation()
        var name = ""

        fun submit() {
            val content = name
            viewModelScope.launch { creation.run(content) { key -> create(content, key) } }
        }
    }

    @Test
    fun a_second_press_after_a_lost_answer_does_not_create_a_second_record() = runTest {
        val created = mutableMapOf<String, String>()
        var answerArrives = false
        val model = FormViewModel { name, key ->
            created[key] = name
            if (answerArrives) Result.Success(Unit) else Result.Error(AppError(ErrorKind.TIMEOUT))
        }
        model.name = "lamp"

        model.submit()
        answerArrives = true
        model.submit()
        assertEquals(listOf("lamp"), created.values.toList())

        // The answer has arrived: the same name again is a new wish.
        model.submit()
        assertEquals(listOf("lamp", "lamp"), created.values.toList())
    }

    @Test
    fun a_press_while_the_first_request_is_running_sends_the_same_key_and_other_content_another() = runTest {
        val keys = mutableListOf<String>()
        val answer = CompletableDeferred<Result<Unit>>()
        val model = FormViewModel { _, key ->
            keys += key
            answer.await()
        }
        model.name = "lamp"
        model.submit()
        model.submit()
        model.name = "desk"
        model.submit()

        assertEquals(keys[0], keys[1])
        assertNotEquals(keys[1], keys[2])
    }
}
