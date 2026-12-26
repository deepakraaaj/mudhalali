package com.kadai.app.feature.brain

import com.kadai.app.data.PartyKind
import com.kadai.app.data.Shop
import com.kadai.app.domain.decodeTaken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Reads everything the engine needs in one go. */
suspend fun Shop.look(): Snapshot = withContext(Dispatchers.Default) {
    val dao = db.brain()
    val today = today()
    val batches = dao.batches().groupBy { it.productId }
    val packs = dao.packs().groupBy { it.productId }
    val moves = dao.moves(startOf(today - WINDOW_DAYS + 1)).groupBy({ it.productId }) { m ->
        Move(dayOf(m.at), m.type, m.qtyMilli, decodeTaken(m.taken))
    }
    val lastOut = dao.lastOut().associate { it.productId to dayOf(it.at) }
    val offers = dao.offers(today).mapTo(HashSet()) { it.productId }
    val items = dao.stocked().map { p ->
        Item(p, batches[p.id].orEmpty(), packs[p.id].orEmpty(), moves[p.id].orEmpty(), lastOut[p.id], p.countedAt?.let(::dayOf), p.id in offers)
    }
    val lines = dao.openLines().map { Line(it, dayOf(it.at)) }.groupBy { it.entry.partyId }
    val yesterday = today - 1
    Snapshot(
        today, items, people(PartyKind.SUPPLIER).first(), people(PartyKind.CUSTOMER).first(), lines,
        yesterdayOpen = !dao.isClosed(yesterday) && dao.wasOpen(yesterday, startOf(yesterday), startOf(today)),
        noData = dao.productCount() == 0,
    )
}
