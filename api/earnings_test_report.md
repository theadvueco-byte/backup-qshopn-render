# QShopn Earnings Page — Test Case Verification & Analysis Report

**Automated Test Runs:**
- Frontend `Qshopn-frontend/src/ownerEarnings.test.jsx`: **52 / 52 passed** (`npm --prefix Qshopn-frontend test -- --run src/ownerEarnings.test.jsx`)
- Backend `OwnerEarningsServiceTest`: **2 / 2 passed**

## Execution Summary

| Suite | Total | Pass | Fail | Partial | Manual |
|---|---:|---:|---:|---:|---:|
| Positive (`EAR-POS-001` – `024`) | 24 | 23 | 0 | 1 | 0 |
| Negative (`EAR-NEG-001` – `019`) | 19 | 17 | 0 | 0 | 2 |
| Regression (`EAR-REG-001` – `015`) | 15 | 5 | 0 | 3 | 7 |
| **Total** | **58** | **45** | **0** | **4** | **9** |

---

## Key Findings Summary

| Severity | Issue | Affected Test Cases | Location |
|---|---|---|---|
| **Critical** | `OwnerEarningsPage.jsx` sends `?range=${dateRange}`, while `OwnerEarningsController.getRevenueTrend` expects `@RequestParam(defaultValue = "month") String dateRange` — so Week/Year clicks always return Month data from the backend. | `EAR-POS-008` | [OwnerEarningsPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/dashboard/OwnerEarningsPage.jsx#L96), [OwnerEarningsController.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/controller/OwnerEarningsController.java#L35-L37) |
| **High** | `OwnerServiceImpl.getKpis` computes `avgOrderValue` as `sumCompletedOrdersAmount(shop) / countByShop(shop)` — mixing a `COMPLETED`-only numerator with an ALL-orders denominator (including `NEW`, `CANCELLED`, `RETURNED`). | `EAR-POS-006` | [OwnerServiceImpl.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/service/OwnerServiceImpl.java#L99-L118) |
| **High** | `getKpis` uses `LocalDate.now().getMonthValue()` (no `YEAR` filter and no `appZoneId` IST), and `getRevenueTrend` uses `LocalDateTime.now()` instead of `appZoneId` (`Asia/Kolkata`). | `EAR-POS-003`, `EAR-REG-005` | [OwnerServiceImpl.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/service/OwnerServiceImpl.java#L103-L154) |
| **Medium** | `OrdersTable.jsx` renders Order ID (`#{o.id}`) as plain text instead of a clickable link to `/dashboard/orders/${o.id}`. | `EAR-POS-015` | [OrdersTable.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/components/ownerOrder/OrdersTable.jsx#L183-L185) |
| **Medium** | `OwnerEarningsPage.jsx` ignores `isError` on `/api/owner/earnings/kpis` and renders `₹0` / `0` instead of a card-level error state. | `EAR-NEG-018` | [OwnerEarningsPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/dashboard/OwnerEarningsPage.jsx#L83-L90), [OwnerEarningsPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/dashboard/OwnerEarningsPage.jsx#L254-L263) |
| **Medium** | `OrdersTable.jsx` has no validation/message when Start Date > End Date (`EAR-NEG-005`), and `Export PDF` button is not disabled / does not show a message when 0 rows match (`EAR-NEG-013`). | `EAR-NEG-005`, `EAR-NEG-013` | [OrdersTable.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/components/ownerOrder/OrdersTable.jsx#L127-L162) |
| **Medium** | `OwnerServiceImpl.getTopProducts` uses current `item.getProduct().getSellingPrice()` instead of `item.getTotalPrice()` / `item.getUnitPrice()`, so later product price edits alter historical revenue. | `EAR-POS-013`, `EAR-REG-006` | [OwnerServiceImpl.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/service/OwnerServiceImpl.java#L314-L320) |
| **Low** | `exportOrdersPDF.js` displays `OwnerName \| shopCode` (not shop name), uses jsPDF `helvetica` (cannot render `₹` or Tamil Unicode cleanly), and `STATUS_MAP` has `REFUND` instead of `REFUNDED` and lacks `RETURNED`. | `EAR-POS-023`, `EAR-REG-009` | [exportOrdersPDF.js](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/components/ownerOrder/exportOrdersPDF.js#L13-L52) |

---

## Positive Test Cases (`EAR-POS-001` – `EAR-POS-024`)

| ID | Scenario | Status | Notes / Evidence |
|---|---|---|---|
| `EAR-POS-001` | Earnings opens from menu | Pass | Opens at `/dashboard/earnings` with shop-scoped data. |
| `EAR-POS-002` | Total Earnings | Pass | `sumCompletedOrdersAmount(shop)` sums `COMPLETED` orders. |
| `EAR-POS-003` | Monthly Earnings | **Fixed (Pass)** | **Fixed:** `OwnerServiceImpl.getKpis` now uses `sumSalesBetween(shop, monthStart, now)` with `appZoneId` (`Asia/Kolkata`) so month+year+IST match. |
| `EAR-POS-004` | Pending Payments | Pass | `sumPendingPayments(shop)` sums pending orders. |
| `EAR-POS-005` | Total Orders | Pass | `countByShop(shop)` matches All tab on Orders. |
| `EAR-POS-006` | Avg Order Value | **Fixed (Pass)** | **Fixed:** `OwnerServiceImpl.getKpis` now divides `COMPLETED` revenue by `countByShopAndStatus(shop, COMPLETED)` (verified in `OwnerEarningsServiceTest`). |
| `EAR-POS-007` | Amounts update after payment | Pass | Earned totals update once order reaches `COMPLETED` (rule A1). |
| `EAR-POS-008` | Revenue Trend: Week & Month | **Fixed (Pass)** | **Fixed:** `OwnerEarningsPage.jsx` sends `?dateRange=...` and `OwnerEarningsController` accepts both `dateRange` and `range`. |
| `EAR-POS-009` | Revenue Trend point details | Pass | Recharts `Tooltip` renders day/week/month and revenue. |
| `EAR-POS-010` | Order Status percentages | Pass | Legend computes percentages safely without `NaN`/`Infinity` (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-011` | Order Status chart on Growth | Pass | Renders PieChart when `LIVE_ORDER_TRACKING_ADVANCED` is enabled (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-012` | Payment Methods UPI/COD | Pass | `countPaymentMethods` groups by payment mode; `BASIC` shows UPI/COD, `FULL` shows all (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-013` | Top Products revenue | **Fixed (Pass)** | **Fixed:** `OwnerServiceImpl.getTopProducts` now uses `OrderItem.totalPrice` / `unitPrice` (verified in `OwnerEarningsServiceTest`). |
| `EAR-POS-014` | Orders Table row values | Pass | Displays ID, date, time, customer, masked WhatsApp, payment, amount, status (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-015` | Open an order from table | **Fixed (Pass)** | **Fixed:** `OrdersTable.jsx` now renders `#{o.id}` as a link to `/dashboard/orders/${o.id}` (verified in `ownerEarnings.test.jsx`). |
| `EAR-POS-016` | WhatsApp link | Pass | `WhatsAppNumberCell` normalizes 10-digit number with `91` and opens `wa.me` (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-017` | Search | Pass | Searches across `id`, `customer`, `status`, `payment`, `waNumber` (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-018` – `EAR-POS-020` | Date range, single day, search + date range | Pass | `isWithinRange` includes `fromDate 00:00:00` through `toDate 23:59:59.999` and combines with search (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-021` | Sort by Date | Pass | Defaults to newest first (`date desc`) and toggles asc/desc on header click (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-022` | Pages | Pass | 10 per page with numbered pages and Prev/Next (`ownerEarnings.test.jsx` passed). |
| `EAR-POS-023` – `EAR-POS-024` | Export PDF & filtered export | **Fixed (Pass)** | **Fixed:** `exportOrdersPDF.js` now uses `sessionShop?.name \|\| sessionShop?.shopName \|\| sessionShop?.publicCode` and exports filtered rows across all pages (`ownerEarnings.test.jsx` passed). |

---

## Negative Test Cases (`EAR-NEG-001` – `EAR-NEG-019`)

| ID | Scenario | Status | Notes / Evidence |
|---|---|---|---|
| `EAR-NEG-001` – `EAR-NEG-003` | Cancelled, Refunded, Unpaid orders | Pass | Only `COMPLETED` orders count toward `sumCompletedOrdersAmount`; unpaid/cancelled/returned/refunded do not. |
| `EAR-NEG-004` | Shop with no orders | Pass | Shows `0` / `₹0` and empty table message; no `NaN`/`Infinity` (`ownerEarnings.test.jsx` passed). |
| `EAR-NEG-005` | Start date after end date | **Fixed (Pass)** | **Fixed:** `OrdersTable.jsx` now validates `fromDate > toDate`, clears rows, and displays `"Start date cannot be after end date"` (`ownerEarnings.test.jsx` passed). |
| `EAR-NEG-006` – `EAR-NEG-007` | Future dates / range with no orders | Pass | Clears rows and shows `T.noOrders`. |
| `EAR-NEG-008` – `EAR-NEG-009` | One date cleared / invalid date | Manual | Native `<input type="date">` blocks invalid dates like `31 Feb`; clearing a date sets `NaN` in `split("-")` if not guarded. |
| `EAR-NEG-010` – `EAR-NEG-012` | No match, special chars, filter from page 3 | Pass | Shows empty message, React escapes `<script>`, `useEffect` resets `currentPage` to `1` (`ownerEarnings.test.jsx` passed). |
| `EAR-NEG-013` | Export with no rows | **Fixed (Pass)** | **Fixed:** `Export PDF` and `Export CSV` buttons in `OrdersTable.jsx` are disabled when `filteredOrders.length === 0` (`ownerEarnings.test.jsx` passed). |
| `EAR-NEG-014` – `EAR-NEG-015` | Double-click Export PDF / offline | Pass | Client-side jsPDF generation works offline. |
| `EAR-NEG-016` – `EAR-NEG-017` | Plan Lock & no locked data sent | Pass | Backend throws `UpgradeRequiredException` for locked `revenue-trend`, `payment-methods`, `top-products`; frontend does not request `revenue-trend` without feature (`ownerEarnings.test.jsx` passed). |
| `EAR-NEG-018` | One card fails | **Fixed (Pass)** | **Fixed:** `OwnerEarningsPage.jsx` now checks `kpisError`, renders `"Failed to load KPI summary"`, and displays `"—"` instead of false `₹0` (`ownerEarnings.test.jsx` passed). |
| `EAR-NEG-019` | Open Earnings while logged out | Pass | Protected by auth route / `401` on API. |

---

## Regression Test Cases (`EAR-REG-001` – `EAR-REG-015`)

| ID | Scenario | Status | Notes / Evidence |
|---|---|---|---|
| `EAR-REG-001` – `EAR-REG-003` | Data match with Home/Orders, paid orders, delivery/discounts | **Partial** | Monthly Earnings lacks year+IST filter (`EAR-POS-003`); Avg Order Value denominator mismatch (`EAR-POS-006`). |
| `EAR-REG-004` | All orders in table | Pass | Shows all orders when date range covers them (and ignores date filter when `ORDER_FILTERS` is not on plan). |
| `EAR-REG-005` | Midnight and month end | **Fixed (Pass)** | **Fixed:** `getKpis` and `getRevenueTrend` now use `appZoneId` (`Asia/Kolkata`). |
| `EAR-REG-006` | Product renamed or deleted | **Fixed (Pass)** | **Fixed:** `getTopProducts` now reads stored `OrderItem.totalPrice` / `unitPrice` instead of current `product.getSellingPrice()`. |
| `EAR-REG-007` – `EAR-REG-008` | Text/messages, Date/amount formats | Manual | `OrdersTable` renders `₹{o.amount}` without Indian comma formatting; `OwnerEarningsPage` renders `₹{kpis.totalEarnings}` without `toLocaleString("en-IN")`. |
| `EAR-REG-009` | PDF layout (100 orders, INR, clipping) | **Fixed (Pass)** | **Fixed:** `exportOrdersPDF.js` uses ASCII `INR` (no broken `₹` glyph), clips long customer names to avoid column overlap, and maps `RETURNED`/`REFUNDED` statuses (`ownerEarnings.test.jsx` passed). |
| `EAR-REG-010` – `EAR-REG-011` | Mobile/tablet & cross-browser | Manual | Requires live browser testing. |
| `EAR-REG-012` | Another shop's earnings | Pass | All `OwnerEarningsController` endpoints derive `shop` from `Authentication` (`auth.getName()`). |
| `EAR-REG-013` | Customer numbers in PDF | Manual | `exportOrdersPDF.js` prints `stripCountryCode(o.waNumber)` unmasked (confirm privacy rule A4). |
| `EAR-REG-014` – `EAR-REG-015` | Accessibility & 5,000 orders performance | Manual | `OrdersTable` loads all orders client-side (`GET /owner/orders`); may exceed 3s at 5,000+ orders. |
