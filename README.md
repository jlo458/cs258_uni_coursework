# CS258 Coursework: Gig System

## Design Choices

If the tables could be changed, I would:

- **Add a `customer` table** (`email` primary key, `name`). `ticket` repeats name and email on every row, so one-name-per-email needs a trigger; a key would enforce it structurally, and tickets would reference the customer.
- **Add a `ticket_type` lookup table** so `pricetype` values are controlled, and remove `ticket.cost`. Store a `refunded` flag instead, so the cost is derived from `gig_ticket.price` and cannot drift from it.
- **Give `act_gig` its own surrogate `performanceid`** and store `actgigfee` in a separate `act_gig_fee(actid, gigid, fee)` table. Fees are per gig (BR-4), so storing them per performance duplicates data and needs a consistency check. A `headliner` could also be derived through a view instead of recomputed in every query.
- **Store `offtime`** (or use a `tsrange` with an exclusion constraint) so BR-1 is declarative and BR-2/BR-9 become simple comparisons, with no interval arithmetic in Task 1.
- **Drop `gigdatetime`**, which duplicates the first `ontime` (BR-7), or make the first `ontime` the source of truth.

## Implementation Decisions

**Business rules.** `check_gig_rules(gigid)` validates BR-1 to BR-7, BR-9 and BR-10 in one function. It is called by *deferred constraint triggers* on `act_gig` and `gig`, which fire at `COMMIT`. A multi-row line-up is therefore only judged once complete, so rows can be inserted or shifted in any order. Rules that are plain per-row checks use `CHECK` constraints (non-negative fees, `duration BETWEEN 15 AND 90`, adult price > 0, status in `C/G`). BR-8 is a `BEFORE INSERT` trigger on `ticket`. It locks the gig row first so concurrent buyers cannot oversell. Cancelled gigs are exempt from the line-up rules, so cancellation can never be blocked by them.

**Headliner** is the performance with the latest end time in the gig.

**Keys.** `act_gig` is keyed on (`actid`, `gigid`, `ontime`) so an act can perform twice in a gig (BR-4). `ticket` has a composite foreign key to `gig_ticket`, so tickets only exist for price types the gig offers.

**Transactions.** Tasks 2 to 4 run with auto-commit off. Any exception triggers `rollback()`, so a rejected request leaves no trace.

## Task Design Comments

**Task 1.** Joins `act_gig` to `act` for one gig, derives the off time as `ontime + duration` minutes, formats both as `HH24:MI` and orders by `ontime`.

$\tau_{ontime}(\pi_{actname,\,ontime,\,offtime}(\sigma_{gigid=g}(ACT\_GIG \bowtie ACT)))$

where `offtime` is the computed column.

**Task 2.** The gig's start is the earliest `ontime`, computed in SQL (`MIN` over the unnested performance times) inside an `INSERT ... SELECT` that also looks up the venue by name, so an unknown venue inserts nothing and raises an error. `gigStart` is ignored, as the specification says to use the earliest performance. Then it inserts the `'A'` ticket price and every performance, and commits. The deferred triggers validate the whole gig at commit, and any violation rolls everything back. I chose triggers over Java checks so the rules hold for any writer, not only this program.

**Task 3.** A single `INSERT ... SELECT` from `gig_ticket` joined to `gig`. It yields a row only if the gig exists, is not cancelled, and offers that price type. Inconsistent requests insert 0 rows. The cost is copied from `gig_ticket.price`, so it cannot disagree. The trigger enforces capacity and one name per email.

**Task 4.** Locks the gig. The whole gig is cancelled if it is already cancelled, if the act is the headliner, or if removing the act breaks a rule. Otherwise, within a savepoint, each remaining performance is shifted earlier by the summed duration of the removed act's performances before it, and then the act's rows are deleted. Intervals are not touched, so neighbouring intervals merge naturally. `SET CONSTRAINTS ALL IMMEDIATE` makes the triggers fire straight away. If they throw, I roll back to the savepoint and cancel the whole gig instead. Otherwise the updated line-up is returned via the Task 1 query. If the next act starts immediately after the opening act, it moves back onto `gigdatetime`, so BR-7 holds. The shifted line-up must still pass every other rule, and any failure cancels the whole gig: for example BR-9 (the gig is now under 60 minutes) or BR-5 (removing A from back-to-back A, C, A, C leaves C performing twice in a row). A gap after the first act fails BR-7. A solo act is always the headliner, so it cancels the gig before any shifting. Whole-gig cancellation sets `gigstatus='C'`, sets `ticket.cost=0` (leaving `gig_ticket.price` alone) and returns the distinct affected customers.

$\tau_{customername,\,customeremail}(\delta(\pi_{customername,customeremail}(\sigma_{gigid=g}(TICKET))))$

**Task 5.** `FEES` counts each act once per gig (BR-4); `MINP` is the cheapest non-zero price; `REV` is revenue so far:

$FEES=\gamma_{gigid;\,SUM(actgigfee)}(\delta(\pi_{gigid,actid,actgigfee}(ACT\_GIG)))$

$MINP=\gamma_{gigid;\,MIN(price)}(\sigma_{price>0}(GIG\_TICKET))$

$REV=\gamma_{gigid;\,SUM(cost)}(TICKET)$

$\pi_{gigid,\,\lceil (hirecost+fees-revenue)/minprice \rceil}(\sigma_{gigstatus\neq 'C'}((GIG \bowtie VENUE \bowtie MINP) ⟕ FEES ⟕ REV))$

Outer joins keep gigs with no tickets. `COALESCE` turns missing values into 0 and `GREATEST(0, ...)` floors the result at 0 for gigs already in profit.

**Task 6.** `HEAD` holds one `act_gig` row per gig (the latest-ending performance), chosen with `DISTINCT ON` and an `ORDER BY`:

$SOLD=\gamma_{actname,\,year;\,COUNT(*)\to n}(\sigma_{gigstatus\neq 'C'}(HEAD \bowtie GIG \bowtie ACT \bowtie TICKET))$

$ROLLED = SOLD \cup \gamma_{actname,\,'Total';\,SUM(n)}(SOLD)$

`ROLLED` is then ordered by each act's total (window `SUM` over the act), then act name, with `Total` after the years.

**Task 7.** With `HG` as headlined, non-cancelled gigs and their years:

$YEARS=\gamma_{actid;\,COUNT(DISTINCT year)\to ny}(HG)$

$CUST=\gamma_{actid,customeremail;\,COUNT(*)\to tickets,\,COUNT(DISTINCT year)\to ya}(HG \bowtie TICKET)$

$\pi_{actname,\,customername}(YEARS \bowtie ACT ⟕_{actid\,\wedge\,ya=ny} CUST)$

I read "for each calendar year" as: the customer attended a headlined gig in *every* year the act headlined. The left join gives `[None]` (via `COALESCE`) when nobody qualifies. Ordering is by act name, then tickets descending.

**Task 8.** `AVGP` is the rounded average ticket cost over non-cancelled gigs:

$AVGP=\gamma_{ROUND(AVG(cost))\to price}(\sigma_{gigstatus\neq 'C'}(TICKET \bowtie GIG))$

$\pi_{venuename,\,actname,\,needed}(\sigma_{needed\leq capacity}(\rho(VENUE \times ACT \times AVGP)))$

`needed` is $\lceil (hirecost+standardfee)/price \rceil$, rounded up because tickets are whole. Pairs needing more tickets than the venue's capacity are excluded as unachievable. Results are ordered by venue, then `needed` descending. Tasks 6 to 8 break remaining ties by act or customer name so output is deterministic.
