package duit.server.domain.assistant.support

import duit.server.domain.assistant.runtime.TurnEvent
import duit.server.domain.assistant.runtime.TurnSubscriber
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 차례 이벤트를 모으고 끝날 때까지 기다린다 */
class RecordingSubscriber : TurnSubscriber {
    @Volatile
    var snapshot: TurnEvent? = null
    val events: MutableList<TurnEvent> = CopyOnWriteArrayList()
    private val completed = CountDownLatch(1)

    override fun open(snapshot: TurnEvent): Boolean {
        this.snapshot = snapshot
        return true
    }

    override fun send(event: TurnEvent): Boolean {
        events.add(event)
        return true
    }

    override fun heartbeat() = true

    override fun complete() = completed.countDown()

    fun await(seconds: Long = 30): RecordingSubscriber {
        check(completed.await(seconds, TimeUnit.SECONDS)) { "차례가 ${seconds}초 안에 끝나지 않았다. 받은 이벤트: ${events.map { it.name }}" }
        return this
    }

    fun terminal(): TurnEvent = events.last { it.name == "done" || it.name == "error" }

    fun names(): List<String> = events.map { it.name }
}
