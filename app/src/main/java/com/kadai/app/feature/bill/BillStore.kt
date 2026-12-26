package com.kadai.app.feature.bill

import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.SellUnit
import org.json.JSONArray
import org.json.JSONObject

/** An unfinished bill as one small file, so nothing is lost when the owner goes to serve a customer. */
fun Draft.toJson(): String = JSONObject().apply {
    put("id", id); put("state", state.name); put("pages", JSONArray(pages)); put("supplier", supplierName); putOpt("supplierId", supplierId)
    put("billNo", billNo); putOpt("day", day); putOpt("total", totalPaise); putOpt("tax", taxPaise); putOpt("less", discountPaise)
    put("lines", JSONArray(lines.map { it.json() }))
}.toString()

fun draftOf(text: String): Draft = JSONObject(text).run {
    Draft(
        getLong("id"), DraftState.valueOf(getString("state")), getJSONArray("pages").let { a -> List(a.length()) { a.getString(it) } }, getString("supplier"), long("supplierId"),
        getString("billNo"), long("day"), long("total"), long("tax"), long("less"), getJSONArray("lines").let { a -> List(a.length()) { line(a.getJSONObject(it)) } },
    )
}

private fun DraftLine.json() = JSONObject().apply {
    put("key", key); put("guesses", JSONArray(guesses)); putOpt("productId", productId); putOpt("qty", qtyMilli); putOpt("unit", unit?.name)
    putOpt("holds", holdsMilli); putOpt("freeHolds", freeHoldsMilli); putOpt("newPack", newPack?.name); putOpt("amount", amountPaise); putOpt("rate", ratePaise)
    putOpt("received", receivedMilli); putOpt("newPrice", newPricePaise); put("answered", JSONArray(answered.map { it.name })); putOpt("redo", redo?.name); put("dropped", dropped)
    fresh?.let { f ->
        put("fresh", JSONObject().apply { put("en", f.nameEn); put("ta", f.nameTa); put("size", f.sizeLabel); put("unit", f.unit.name); put("shape", f.shape.name); put("price", f.pricePaise) })
    }
    put("read", JSONObject().apply {
        val r = read
        put("name", r.name); putOpt("qty", r.qtyMilli); putOpt("unit", r.unit?.name); putOpt("free", r.freeMilli); putOpt("freeUnit", r.freeUnit?.name); put("freeSame", r.freeSame)
        putOpt("rate", r.ratePaise); putOpt("amount", r.amountPaise); putOpt("mrp", r.mrpPaise); putOpt("gst", r.gst); putOpt("packOf", r.packOf)
        r.scheme?.let { put("scheme", JSONArray(listOf(it.buy, it.free))) }
        put("doubts", JSONArray(r.doubts.map { it.name })); put("page", r.page)
        r.area?.let { put("area", JSONArray(listOf(it.left, it.top, it.right, it.bottom))) }
    })
}

private fun line(o: JSONObject): DraftLine {
    val r = o.getJSONObject("read")
    val read = ReadLine(
        r.getString("name"), r.long("qty"), r.word("unit")?.let(BillUnit::valueOf), r.long("free"), r.word("freeUnit")?.let(BillUnit::valueOf), r.getBoolean("freeSame"),
        r.long("rate"), r.long("amount"), r.long("mrp"), r.long("gst")?.toInt(), r.long("packOf")?.toInt(), r.optJSONArray("scheme")?.let { Scheme(it.getInt(0), it.getInt(1)) },
        r.getJSONArray("doubts").words().map(Doubt::valueOf).toSet(), r.getInt("page"), r.optJSONArray("area")?.let { Area(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)) },
    )
    val fresh = o.optJSONObject("fresh")?.let { f ->
        NewItem(f.getString("en"), f.getString("ta"), f.getString("size"), SellUnit.valueOf(f.getString("unit")), PackShape.valueOf(f.getString("shape")), f.getLong("price"))
    }
    return DraftLine(
        o.getInt("key"), read, o.getJSONArray("guesses").let { a -> List(a.length()) { a.getLong(it) } }, o.long("productId"), fresh, o.long("qty"),
        o.word("unit")?.let(BillUnit::valueOf), o.long("holds"), o.long("freeHolds"), o.word("newPack")?.let(PackKind::valueOf), o.long("amount"), o.long("rate"),
        o.long("received"), o.long("newPrice"), o.getJSONArray("answered").words().map(Step::valueOf).toSet(), o.word("redo")?.let(Step::valueOf), o.getBoolean("dropped"),
    )
}

private fun JSONObject.long(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JSONObject.word(key: String): String? = if (isNull(key)) null else getString(key)
private fun JSONArray.words(): List<String> = List(length()) { getString(it) }
