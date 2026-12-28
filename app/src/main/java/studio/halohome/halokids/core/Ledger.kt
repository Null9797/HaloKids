package studio.halohome.halokids.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.time.ZoneId

// Versioned, bounded representation. The rules, temporary progress and reward counter share one
// record.
object BookCodec {
    private fun DataOutputStream.quiz(q: QuizRules) {
        writeBoolean(q.enabled)
        writeUTF(q.band.name)
        writeUTF(q.subject.name)
        writeInt(q.count)
        writeInt(q.target)
        writeInt(q.bonus)
        writeInt(q.perDay)
    }

    private fun DataInputStream.quiz() =
        QuizRules(
            readBoolean(),
            Band.valueOf(readUTF()),
            Subject.valueOf(readUTF()),
            readInt(),
            readInt(),
            readInt(),
            readInt(),
        )

    fun encode(b: Book): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { o ->
            with(o) {
                writeInt(9)
                with(b.rules) {
                    writeInt(session)
                    writeInt(rest)
                    writeInt(daily)
                    writeBoolean(window)
                    writeInt(from)
                    writeInt(to)
                    quiz(quiz)
                }
                writeLong(b.day)
                writeLong(b.used)
                writeBoolean(b.run != null)
                b.run?.let {
                    writeLong(it.start)
                    writeLong(it.end)
                    writeLong(it.earlierUse)
                }
                writeLong(b.restUntil)
                writeBoolean(b.attempted)
                writeLong(b.reserve)
                writeLong(b.reserveUntil)
                writeInt(b.awards)
                writeLong(b.serial)
                writeBoolean(b.challenge != null)
                b.challenge?.let {
                    writeLong(it.id)
                    writeLong(it.seed)
                    quiz(it.settings)
                    writeInt(it.index)
                    writeInt(it.score)
                    writeInt(it.selected)
                    writeInt(it.questionVersion)
                }
                writeBoolean(b.receipt != null)
                b.receipt?.let {
                    writeLong(it.id)
                    writeInt(it.score)
                    writeInt(it.count)
                    writeInt(it.target)
                    writeLong(it.awarded)
                }
                writeBoolean(b.anchor != null)
                b.anchor?.let {
                    writeLong(it.wall)
                    writeLong(it.elapsed)
                    writeInt(it.boot)
                    writeUTF(it.zone?.id.orEmpty())
                    writeLong(it.reportedWall)
                    writeLong(it.wallRevision)
                    writeBoolean(it.disputed)
                }
                writeBoolean(b.paused != null)
                b.paused?.let {
                    writeLong(it.remaining)
                    writeLong(it.used)
                    writeLong(it.until)
                }
                writeInt(b.todayExtraMinutes)
                writeInt(b.nextRestExtraMinutes)
                writeBoolean(b.parentSession)
                writeUTF(b.sessionApp.orEmpty())
            }
        }
        return bytes.toByteArray()
    }

    fun decode(raw: ByteArray): Book =
        DataInputStream(ByteArrayInputStream(raw)).use {
            with(it) {
                val version = readInt()
                require(version in 1..9) { "Unsupported ledger format" }
                val rules =
                    Rules(
                        readInt(),
                        readInt(),
                        readInt(),
                        readBoolean(),
                        readInt(),
                        readInt(),
                        quiz(),
                    )
                val day = readLong()
                val used = readLong()
                val run =
                    if (readBoolean())
                        Run(readLong(), readLong(), if (version >= 2) readLong() else 0)
                    else null
                val rest = readLong()
                val attempted = readBoolean()
                val reserve = readLong()
                val until = readLong()
                val awards = readInt()
                val serial = readLong()
                val challenge =
                    if (readBoolean())
                        Challenge(
                            readLong(),
                            readLong(),
                            quiz(),
                            readInt(),
                            readInt(),
                            readInt(),
                            if (version >= 3) readInt() else 1,
                        )
                    else null
                val receipt =
                    if (readBoolean())
                        Receipt(readLong(), readInt(), readInt(), readInt(), readLong())
                    else null
                val anchor =
                    if (readBoolean()) {
                        val wall = readLong()
                        val elapsed = readLong()
                        val boot = readInt()
                        val zone = if (version >= 8) readUTF().ifEmpty { null }?.let(ZoneId::of) else null
                        if (version >= 9)
                            Anchor(wall, elapsed, boot, zone, readLong(), readLong(), readBoolean())
                        else Anchor(wall, elapsed, boot, zone)
                    } else null
                val paused =
                    if (version >= 2 && readBoolean()) PausedRun(readLong(), readLong(), readLong())
                    else null
                val todayExtra = if (version >= 4) readInt() else 0
                val restExtra = if (version >= 5) readInt() else 0
                val parentSession = version >= 6 && readBoolean()
                val sessionApp = if (version >= 7) readUTF().ifEmpty { null } else null
                require(
                    available() == 0 &&
                        todayExtra >= 0 &&
                        restExtra >= 0 &&
                        used >= 0 &&
                        reserve >= 0 &&
                        awards >= 0 &&
                        (run == null || run.end >= run.start && run.earlierUse >= 0) &&
                        (paused == null || run == null && paused.remaining > 0 && paused.used >= 0)
                )
                if (challenge != null)
                    require(
                        challenge.index in 0 until challenge.settings.count &&
                            challenge.score in 0..challenge.settings.count &&
                            challenge.selected in -1..2 &&
                            challenge.questionVersion in 1..PracticeBank.VERSION
                    )
                Book(
                    rules,
                    day,
                    used,
                    run,
                    rest,
                    attempted,
                    reserve,
                    until,
                    awards,
                    serial,
                    challenge,
                    receipt,
                    anchor,
                    paused,
                    todayExtra,
                    restExtra,
                    parentSession,
                    sessionApp,
                )
            }
        }
}

interface Record {
    fun load(): ByteArray?

    fun save(bytes: ByteArray)
}

class Ledger(private val clock: Clock, private val record: Record) {
    private var stored = record.load()?.let(BookCodec::decode) ?: Book()

    @Synchronized
    fun transact(edit: ((Reading) -> Book)? = null): Reading {
        val moment = clock.now()
        val previous = stored.anchor
        val anchor = Policy.clockAnchor(stored, moment)
        val current = Policy.settle(stored.copy(anchor = anchor), moment)
        val reading = Policy.read(current, moment)
        val next = if (edit == null) current else Policy.settle(edit(reading), moment)
        if (next.copy(anchor = previous) != stored ||
            previous?.zone == null || !previous.sameBoot(moment) ||
            previous.disputed != anchor.disputed || previous.wallRevision != anchor.wallRevision ||
            moment.elapsed - previous.elapsed >= MINUTE
        ) {
            val anchored = next.copy(anchor = anchor)
            record.save(BookCodec.encode(anchored))
            stored = anchored
        }
        return Reading(stored, anchor.wall, anchor.zone ?: moment.zone)
    }
}
