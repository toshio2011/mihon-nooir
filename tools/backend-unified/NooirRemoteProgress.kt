package suwayomi.tachidesk.manga.impl.sync

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import suwayomi.tachidesk.manga.model.table.ChapterTable

/** Snapshot before network IO, not after. The remote service has no CAS API;
 * this prevents a stale remote response from overwriting a changed local row. */
internal object NooirRemoteProgress {
    data class Snapshot(
        val id: Int, val mangaId: Int, val order: Int, val count: Int,
        val page: Int, val timestamp: Long, val syncing: Boolean,
    )

    fun snapshot(chapterId: Int): Snapshot? = transaction {
        ChapterTable.selectAll().where { ChapterTable.id eq chapterId }.firstOrNull()?.let {
            Snapshot(chapterId, it[ChapterTable.manga].value, it[ChapterTable.sourceOrder],
                it[ChapterTable.pageCount], it[ChapterTable.lastPageRead], it[ChapterTable.lastReadAt],
                it[ChapterTable.isSyncing])
        }
    }

    fun valid(expected: Snapshot, page: Int, timestamp: Long): Boolean =
        !expected.syncing && expected.count in 1..5000 &&
            page in 0 until expected.count && timestamp >= 0

    fun apply(expected: Snapshot, page: Int, timestamp: Long): Boolean {
        if (!valid(expected, page, timestamp)) return false
        return transaction {
            ChapterTable.update({
                (ChapterTable.id eq expected.id) and
                    (ChapterTable.manga eq expected.mangaId) and
                    (ChapterTable.sourceOrder eq expected.order) and
                    (ChapterTable.pageCount eq expected.count) and
                    (ChapterTable.lastPageRead eq expected.page) and
                    (ChapterTable.lastReadAt eq expected.timestamp) and
                    (ChapterTable.isSyncing eq false)
            }) {
                it[ChapterTable.lastPageRead] = page
                it[ChapterTable.lastReadAt] = timestamp
            } == 1
        }
    }
}
