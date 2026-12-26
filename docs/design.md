# Kadai: design

"Kadai" (கடை, shop) is a working name. It lives in one string, `app_name`.

## Why

Small Tamil Nadu grocery shops run on memory and a notebook. Typing stock in is painful, prices get
forgotten, goods expire unnoticed, and credit gets lost. The owners will not do billing or anything
that slows the counter. The app must give answers in a second and ask for almost nothing.

## Who

An owner and family sharing one cheap Android phone, more comfortable in Tamil than English, often
offline, usually with a customer waiting.

## Goals

1. Scan, speak or search: price, stock and expiry in under a second, offline.
2. New stock goes in by supplier bill photo, not typing.
3. Nothing expires unnoticed: return it, move it, offer it.
4. Credit given and money owed are never lost.
5. The day's sales are known without billing.
6. Each morning: at most three things worth doing, with the money at stake.

## Non-goals (this version)

GST invoices, printing, multiple counters or phones in sync, iPhone, web dashboard, home delivery.

## Anti-goals

- Any required step while a customer waits.
- A guess shown as a fact. Estimates say "about". Unknown is shown as unknown.
- A childish look: no cartoons, mascots, streaks, confetti.
- Silent changes to money or stock. Every action can be undone or removed.

## Approaches considered

| Approach | Trade-off |
|---|---|
| **Native Android, Kotlin and Compose (chosen)** | Best camera and offline speed; no iPhone |
| Flutter | One codebase, larger and heavier |
| Web app | Quick, weak scanning and offline use |

Bills are read **on the phone** (ML Kit text recognition), not on a server: works offline, costs
nothing, and purchase data never leaves the phone. Cost: English print only. Handwritten and Tamil
bills are not readable yet, so voice and tap entry must be good.

## Money rules

- Money is `Long` paise. Quantity is `Long` thousandths (1 piece = 1000, 1 kg = 1000, 250 g = 250).
- Tapping Sold is optional, so tapped sales are always "at least".
- Closing the day gives real sales without billing:
  `cash sales = counted - opening - credit received - owner added + supplier paid + expenses + owner took`
  (cash only), `UPI sales = UPI received today - credit received by UPI`,
  `total = cash sales + UPI sales + goods given on credit`.
- An old balance copied from the notebook is `OPENING`, never a sale.
- Party balance is always recomputed from its entries. Customer: positive means they owe the shop.
  Supplier: positive means the shop owes them.
- Profit is only shown for items whose cost is known, and labelled so.

## Stock rules

- Selling takes from the batch that expires first.
- Selling more than the recorded stock is allowed; stock stops at zero.
- A count correction downwards counts as sold when working out how fast an item sells.
- Expiry with only month and year means the last day of that month (Indian "best before" practice).

## Packs: saram, box, loose

One item is often bought one way and sold another. A shampoo comes as a box of 10 saram, each saram 16
sachets, and is sold by the sachet, the saram or the box. Rice comes as a 25 kg sack and sells loose.

- Stock, batches and cost are always in the smallest unit (one sachet, one kg, one litre).
- `Pack` rows describe the bigger packs: how much they hold, the price when sold whole, their barcode.
- Stock is shown the way the owner thinks: "3 saram + 4", "1 box + 2 saram", "12.5 kg".
- Scanning a box barcode means one box; scanning the packet means one packet.
- Loose goods sell by weight or by money ("₹20 worth").

## Advice order

Return to the supplier, then move to the front, then discount. Never suggest a return when the
supplier does not take them.

## Look

Approved on the phone: real photos of the goods on white cards, one deep peacock green, very few words.
The home screen shows photo groups (rice, dal, oil); a group opens its brands. An earlier look with drawn
packs on a steel shelf was rejected as fake-looking and must not come back. Amber means sell first, red means
finished or overdue, green means fine. Motion is quick, only answers a tap, and uses move, scale and fade
only, so it stays smooth on 2 GB phones.

## Targets

Android 8+ (API 26), 2 GB RAM, download under about 20 MB, 50,000 products.
