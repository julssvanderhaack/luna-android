package io.github.julssvanderhaack.luna

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.julssvanderhaack.luna.fs.Answer
import io.github.julssvanderhaack.luna.fs.Conflict
import io.github.julssvanderhaack.luna.fs.Progress
import io.github.julssvanderhaack.luna.fs.Rates
import io.github.julssvanderhaack.luna.fs.Undo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something Luna is doing with files right now. Any number go on at the same time. [window]: the one that started it, while it's open. */
class Operation(val id: Int, window: Any? = null) {
    var window by mutableStateOf(window)
        internal set
    val progress = MutableStateFlow(Progress(""))
    val rates = Rates()
    val started = SystemClock.elapsedRealtime()

    /** «Cancelar» was tapped; it may take a moment to let go. */
    @Volatile
    var cancelling = false
        private set
    internal var job: Job? = null
    internal var question: Question? = null

    /** Milliseconds it's been going for. */
    val age get() = SystemClock.elapsedRealtime() - started

    /** On the main thread, when it ends, however it ends. */
    fun whenOver(then: () -> Unit) {
        job?.invokeOnCompletion { then() } ?: then()
    }

    fun cancel() {
        cancelling = true
        question?.answer?.cancel()
        job?.cancel()
    }

    /** Quick ones finish before there's anything to look at. */
    val shown get() = age >= 500
}

/** A name that's taken, waiting for the user to say what to do with it. */
class Question(val operation: Operation, val conflict: Conflict, val answer: CompletableDeferred<Answer>)

/** A finished one, for the history. */
data class Finished(
    val id: Int,
    val time: Long,
    val title: String,
    val ending: Ending,
    /** What was done, from → to; the same path twice for what didn't go anywhere. */
    val paths: List<Pair<String, String>>,
    val errors: List<String>,
) {
    enum class Ending(val label: String) { DONE(tr("Terminado")), CANCELLED(tr("Cancelado")), PROBLEMS(tr("Hubo problemas")) }
}

/** All of them together, for the ring in the toolbar and the notification. */
data class Overall(val count: Int, val fraction: Float?, val speed: Double, val left: Double?)

/**
 * Every file operation, running or finished. They belong to the app, not to a screen: they
 * go on when you leave Luna, with [OperationsService] keeping it alive meanwhile.
 */
class Operations(private val luna: LunaApp, private val scope: CoroutineScope) {
    /** What can be undone, and what has been undone, the last thing at the end. */
    val undos = mutableStateListOf<Undo>()
    val redos = mutableStateListOf<Undo>()

    /** Goes up with every change to files, so what's on screen is read again. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    fun changed() {
        _changes.value++
    }

    private val _running = MutableStateFlow<List<Operation>>(emptyList())
    val running: StateFlow<List<Operation>> = _running

    private val _questions = MutableStateFlow<List<Question>>(emptyList())
    val questions: StateFlow<List<Question>> = _questions

    private val _history = MutableStateFlow<List<Finished>>(emptyList())
    /** Newest first. */
    val history: StateFlow<List<Finished>> = _history

    /** Ticks four times a second while something is running: speeds and times are read again then. */
    private val _beat = MutableStateFlow(0)
    val beat: StateFlow<Int> = _beat

    private var next = 1
    private var clock: Job? = null

    /** On the main thread. */
    fun start(window: Any? = null, block: suspend (Operation) -> Unit): Operation {
        val op = Operation(next++, window)
        _running.update { it + op }
        op.job = scope.launch {
            try {
                block(op)
            } finally {
                _running.update { list -> list.filter { it !== op } }
                _beat.value++
            }
        }
        if (clock?.isActive != true) clock = scope.launch { tick() }
        return op
    }

    private suspend fun tick() {
        while (_running.value.isNotEmpty()) {
            val now = SystemClock.elapsedRealtime()
            for (op in _running.value) if (op.progress.value.bytes) op.rates.sample(now, op.progress.value.done)
            _beat.value++
            // long enough for you to leave: from here on it holds a notification
            if (luna.visible && _running.value.any { it.age > 1_000 }) OperationsService.start(luna)
            delay(Rates.STEP)
        }
    }

    suspend fun ask(op: Operation, c: Conflict): Answer = withContext(Dispatchers.Main) {
        val q = Question(op, c, CompletableDeferred())
        op.question = q
        _questions.update { it + q }
        try {
            q.answer.await()
        } finally {
            op.question = null
            _questions.update { list -> list.filter { it !== q } }
        }
    }

    fun record(title: String, ending: Finished.Ending, paths: List<Pair<String, String>>, errors: List<String>) {
        _history.update { list ->
            (listOf(Finished((list.firstOrNull()?.id ?: 0) + 1, System.currentTimeMillis(), title, ending, paths, errors)) + list).take(100)
        }
    }

    fun forgetHistory() {
        _history.value = emptyList()
    }

    fun cancelAll() = _running.value.forEach { it.cancel() }

    /** That window has been closed: what it had started goes on, and the others answer for it. */
    fun leave(window: Any) = _running.value.forEach { if (it.window === window) it.window = null }

    fun overall(ops: List<Operation> = _running.value.filter { it.shown }): Overall = overall(ops.map { it.progress.value to it.rates })

    companion object {
        /** They go on at once: speeds add up, the bar is by bytes, and the last one to finish sets the time. */
        fun overall(ops: List<Pair<Progress, Rates>>): Overall {
            val copies = ops.filter { it.first.bytes }
            var fraction: Float? = null
            var left: Double? = null
            if (copies.isNotEmpty() && copies.none { it.first.counting || it.first.total <= 0 }) {
                fraction = (copies.sumOf { it.first.done.coerceAtMost(it.first.total).toDouble() } / copies.sumOf { it.first.total.toDouble() }).toFloat()
                val each = copies.map { it.second.left(it.first) }
                left = if (each.any { it == null }) null else each.maxOf { it!! }
            } else if (copies.isEmpty() && ops.size == 1) fraction = ops[0].first.fraction
            return Overall(ops.size, fraction, copies.sumOf { it.second.speed }, left)
        }
    }
}
