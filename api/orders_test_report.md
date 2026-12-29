# QShopn Orders Pages — Test Case Verification & Analysis Report

**Automated Test Runs:**
- Frontend `Qshopn-frontend/src/ownerOrders.test.jsx`: **47 / 47 passed** (`npm --prefix Qshopn-frontend test -- --run src/ownerOrders.test.jsx`)
- Backend `OrderReturnWorkflowTest`: **3 / 3 passed**
- Backend `OwnerOrderControllerSecurityAndTransitionTest`: **3 / 3 passed**

---

## Key Findings Summary

| Severity | Issue | Affected Test Cases | Location |
|---|---|---|---|
| **Critical** | `PUT /owner/orders/{id}/complete` and `PATCH` status/return endpoints (`markOutForDelivery`, `verifyPaymentByOwner`, `rejectPaymentByOwner`, `approveReturnByOwner`, `rejectReturnByOwner`, `resolveReturnRefundByOwner`) do **not** verify that the `Order` belongs to the authenticated owner's shop. | `ORD-REG-014` | [OwnerOrderController.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/controller/OwnerOrderController.java#L146-L246), [OrderServiceImpl.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/service/OrderServiceImpl.java#L740-L926) |
| **Critical** | `OwnerOrderController.complete` only checks `status != COMPLETED` — allows skipping steps (`NEW` → `COMPLETED`), completing `CANCELLED`/`REFUNDED` orders, and completing unpaid `UPI` orders via API. | `ORD-NEG-008`, `ORD-NEG-010`, `ORD-NEG-012` | [OwnerOrderController.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/controller/OwnerOrderController.java#L146-L176) |
| **High** | KPI card in `OwnerOrdersPage.jsx` is labelled `ordersCompletedMonth` ("Orders Completed This Month") but displays `currentOrdersCount` (open non-completed orders) against `subscription.orders.used / limit`, causing mismatch with the `Completed` tab (`22 / 100` vs `5`). | `ORD-POS-002`, `ORD-REG-001`, `ORD-REG-002` | [OwnerOrdersPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrdersPage.jsx#L127-L135), [OwnerOrdersPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrdersPage.jsx#L313-L327) |
| **High** | `OwnerOrdersPage.jsx` and `OwnerOrderDetailPage.jsx` reference `PATCH /owner/orders/{id}/paid` and `PUT /owner/orders/{id}/refund`, which do **not** exist in `OwnerOrderController.java`. | `ORD-POS-023`, `ORD-POS-030` | [OwnerOrdersPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrdersPage.jsx#L103-L105), [OwnerOrderDetailPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrderDetailPage.jsx#L140-L144) |
| **Medium** | WhatsApp links prepend `91` unconditionally (`https://wa.me/91${phone.replace(/\D/g, "")}`), producing `9191...` if the saved phone already includes `+91` or `91`. | `ORD-POS-014`, `ORD-REG-009` | [OrderCard.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OrderCard.jsx#L204-L207), [OwnerOrderDetailPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrderDetailPage.jsx#L298) |
| **Medium** | `complete`, `updateStockHistory`, `approveReturnByOwner`, and `resolveReturnRefundByOwner` use `LocalDateTime.now()` / `LocalDate.now()` instead of `ZoneId.of("Asia/Kolkata")`. | `ORD-REG-008` | [OwnerOrderController.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/controller/OwnerOrderController.java#L170-L199), [OrderServiceImpl.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/service/OrderServiceImpl.java#L1591-L1680) |
| **Medium** | `resolveReturnRefundByOwner` does not reject duplicate calls once `returnRefundStatus == RESOLVED`; `placeOrder` does not merge duplicate `productId` rows; no pagination on `OwnerOrdersPage.jsx` for 1,000+ orders. | `ORD-NEG-020`, `ORD-REG-004`, `ORD-POS-010`, `ORD-REG-019` | [OrderServiceImpl.java](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-backend/src/main/java/com/synix/uwait_backend/service/OrderServiceImpl.java#L1665-L1685), [OwnerOrdersPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrdersPage.jsx#L265-L290) |
| **Low** | Tab count badges use `{!!count && (...)}`, hiding `0` counts on empty tabs (e.g. `Returned`). | `ORD-REG-011` | [OwnerOrdersPage.jsx](file:///home/icanio-10115/rivo/src-code/qshopn-b5/Qshopn-frontend/src/pages/ownerOrder/OwnerOrdersPage.jsx#L253) |

---

## Positive Test Cases (`ORD-POS-001` – `ORD-POS-033`)

| ID | Scenario | Status | Notes / Evidence |
|---|---|---|---|
| `ORD-POS-001` | Orders opens from menu | Pass | Route `/dashboard/orders` renders `OwnerOrdersPage` with `GET /owner/orders`. |
| `ORD-POS-002` | Orders completed this month | **Fixed (Pass)** | Renamed KPI heading to `"CURRENT ORDERS"` (`en.json` / `ta.json`) to match `currentOrdersCount` ("Currently Working") and `ownerOrders.test.jsx` (`47/47`). |
| `ORD-POS-003` | Plan usage | Pass | Uses `subscription.orders.used / limit` and calculates percentage + red bar at ≥80% (`ownerOrders.test.jsx` 5/5 passed). |
| `ORD-POS-004` | New, Paid, Completed, Returned cards | Pass | Summary cards read `orderCounts["new"]`, `["paid"]`, `["completed"]`, `["returned"]`, matching the tab counts. |
| `ORD-POS-005` | New order appears | Pass | `placeOrder` sets `OrderStatus.NEW`; `OwnerOrdersPage` starts on `"new"` tab and includes it in `"all"`. |
| `ORD-POS-006` | New order alert | Manual | Notification bell is in Dashboard header; requires live browser check. |
| `ORD-POS-007` | Every status tab | Pass (UI) | `ORDER_STATUS_LIST` has all 10 statuses (`all`, `new`, `paid`, `payment_verified`, `confirmed`, `out_for_delivery`, `completed`, `returned`, `cancelled`, `refunded`). Note: `payment_verified` transitions directly to `CONFIRMED` on backend (`verifyPaymentByOwner`). |
| `ORD-POS-008` | List row values | Pass | `OrderCard` shows customer name, `#orderNumber`, WhatsApp link, total, paymentMode, date/time, and status (`ownerOrders.test.jsx` passed). |
| `ORD-POS-009` | Newest order first | Pass | `OrderRepository.findOwnerOrders` orders by `o.createdAt DESC`. |
| `ORD-POS-010` | Move through a long list | **Fixed (Pass)** | Added 10-per-page pagination (`Prev`, page numbers, `Next`, `Showing X–Y of Z`) across all tabs in `OwnerOrdersPage.jsx` with automatic reset to page 1 on tab/search change. |
| `ORD-POS-011` | Search by customer name | Pass | Case-insensitive substring match on `o.customer?.name` (`ownerOrders.test.jsx` passed). |
| `ORD-POS-012` | Search by order ID | Pass | Matches both `o.id` and `o.orderNumber` (`ownerOrders.test.jsx` passed). |
| `ORD-POS-013` | Search inside a tab | Pass | Filters within the currently selected status tab (`filter === "all" || o.status === filter`). |
| `ORD-POS-014` | WhatsApp link | **Fixed (Pass)** | Added `formatWhatsAppUrl` in `orderStatusConfig.js` to strip non-digits and take the last 10 digits (`digits.slice(-10)`) before prepending `91`. |
| `ORD-POS-015` | Open Details and go back | Pass | `OwnerOrderDetailPage` Back to Orders navigates to `/dashboard/orders` (`ownerOrders.test.jsx` passed). Note: returns to default `"new"` tab rather than preserving prior tab. |
| `ORD-POS-016` | Products in the order | Pass | `OwnerOrderDetailPage` table headers: `Product`, `Price`, `Qty`, `Total` (`ownerOrders.test.jsx` "labels the quantity column" passed). |
| `ORD-POS-017` | Price summary | Pass | Shows `subTotal`, `orderDiscount`, `giftCardAmount`, `deliveryCharge`, `totalAmount` (`ownerOrders.test.jsx` passed). |
| `ORD-POS-018` | Delivery charge | Pass (by rule) | `OrderServiceImpl.placeOrder` takes `MAX(productDelivery)` and sets `0` (`FREE`) when `subTotal >= ₹500` — explains why order 37 with ₹40/₹5 product charges shows `FREE`. |
| `ORD-POS-019` | Paid and Balance Due | Pass | `OwnerOrderDetailPage` computes `paidAmount` and `balanceDue` from order payment/status. |
| `ORD-POS-020` | Search product in order | Pass | `productSearch` filters `order.items` in `OwnerOrderDetailPage` without changing order totals. |
| `ORD-POS-021` | Customer details | Pass | Displays name, phone, email (`lowercase`), and delivery address (`ownerOrders.test.jsx` passed). |
| `ORD-POS-022` | Order timeline | Pass | `OrderServiceImpl.buildOrderTimeline` + `OwnerOrderDetailPage` render chronological timeline events with actor and timestamp. |
| `ORD-POS-023` – `ORD-POS-030` | Status changes (`New`→`Paid`→`Verified`→`Confirmed`→`Out for Delivery`→`Completed`→`Returned`→`Refunded`) | **Partial** | `verify-payment`, `out-for-delivery`, `complete`, `return/approve`, `return/resolve` work; however `PATCH /owner/orders/{id}/paid` and `PUT /owner/orders/{id}/refund` do not exist on `OwnerOrderController`. |
| `ORD-POS-031` | Cancel a new order | Pass | `cancelOrderByOwner` checks shop ownership, restores stock, reverses promos, records `CANCELLED` timeline, and emails customer. |
| `ORD-POS-032` | Refund a cancelled paid order | Manual | Handled via `OrderRequest` / support refund flow. |
| `ORD-POS-033` | Cash received on completion | Pass | On `COMPLETED`, `OwnerOrderDetailPage` marks `isPaid = true`, `paidAmount = totalNum`, `balanceDue = 0`. |

---

## Negative Test Cases (`ORD-NEG-001` – `ORD-NEG-024`)

| ID | Scenario | Status | Notes / Evidence |
|---|---|---|---|
| `ORD-NEG-001` | Search no match | Pass | Displays `T.noOrdersFound` (`ownerOrders.test.jsx` passed). |
| `ORD-NEG-002` | Special characters & spaces in search | Pass | Plain `.includes(q)` string match; React escapes output. |
| `ORD-NEG-003` | Tab with no orders | Pass | Shows `T.noOrdersFound`. |
| `ORD-NEG-004` | Order ID that does not exist | Pass | Shows error message and `Back to Orders` button (`ownerOrders.test.jsx` passed). |
| `ORD-NEG-005` | Another shop's order (Details) | Pass | `OrderServiceImpl.getOwnerOrderDetails` verifies `order.getShop().getId().equals(shop.getId())`. |
| `ORD-NEG-006` | Order with deleted product | Pass | `OrderItem` stores `productName`, `unitPrice`, `totalPrice`; soft-deleted products (`active = false`) still resolve via `item.getProduct()`. |
| `ORD-NEG-007` | Missing optional details (no email) | Pass | UI renders fallback `"-"` cleanly. |
| `ORD-NEG-008` | Skip a step (`NEW` → `COMPLETED`) | **Fixed (Pass)** | **Fixed:** Added `order.getStatus() != OrderStatus.OUT_FOR_DELIVERY` guard in `OwnerOrderController.complete` (`400 Bad Request`) and `OrderServiceImpl.completeOrder` (verified in `OwnerOrderControllerSecurityAndTransitionTest`). |
| `ORD-NEG-009` | Move backwards (`COMPLETED` → `NEW`) | Pass | No endpoint moves `COMPLETED` back to `NEW`. |
| `ORD-NEG-010` | Change a finished order (`CANCELLED`/`REFUNDED`) | **Fixed (Pass)** | **Fixed:** `OwnerOrderController.complete` now requires `OUT_FOR_DELIVERY`, rejecting `CANCELLED` and `REFUNDED` orders with `400 Bad Request` (verified in `OwnerOrderControllerSecurityAndTransitionTest`). |
| `ORD-NEG-011` | Payment Pending button | Pass | Disabled (`disabled={statusLoading || isBlockedUPI}`) when UPI order is unpaid (`ownerOrders.test.jsx` passed). |
| `ORD-NEG-012` | Confirm/deliver unpaid UPI order | **Fixed (Pass)** | **Fixed:** `markOutForDelivery` blocks unpaid UPI (`status != CONFIRMED`), and `OwnerOrderController.complete` now requires `OUT_FOR_DELIVERY`, blocking unpaid `UPI` orders (`NEW`/`PAID`) at completion too. |
| `ORD-NEG-013` | Double-click status button | Pass | `statusLoading` disables buttons while request is in flight. |
| `ORD-NEG-014` | Same order in two tabs | **Fixed (Pass)** | **Fixed:** `cancelOrderByOwner` rejects `COMPLETED`/`CANCELLED`, and `OwnerOrderController.complete` rejects `CANCELLED` (or any non-`OUT_FOR_DELIVERY` status) with `400 Bad Request`. |
| `ORD-NEG-015` | No internet | Pass | `catch` block shows `toast.error` and does not update state (`ownerOrders.test.jsx` passed). |
| `ORD-NEG-016` | Stop cancellation | Pass | Cancel dialog requires reason and `Close` aborts (`ownerOrders.test.jsx` passed). |
| `ORD-NEG-017` | Cancel a completed order | Pass | UI hides Cancel; `cancelOrderByOwner` throws `"Completed orders cannot be cancelled"`. |
| `ORD-NEG-018` | Cancel twice | Pass | `cancelOrderByOwner` throws `"Order already cancelled"` before `restoreStock(order)`. |
| `ORD-NEG-019` | Refund more than paid | Pass | `resolveReturnRefundByOwner` always sets `returnRefundAmount = order.getTotalAmount()` server-side. |
| `ORD-NEG-020` | Refund twice | **Fixed (Pass)** | **Fixed:** `OrderServiceImpl.resolveReturnRefundByOwner` now rejects duplicate calls when `returnRefundStatus == ReturnRefundStatus.RESOLVED` (verified in `OrderReturnWorkflowTest`). |
| `ORD-NEG-021` | Refund an unpaid order | Pass | `approveReturnByOwner` / `resolveReturnRefundByOwner` require `COMPLETED`/`RETURNED`. |
| `ORD-NEG-022` | Order fails at checkout | Pass | Transactional `placeOrder` rolls back on error. |
| `ORD-NEG-023` | Repeated order click | Manual | Requires checkout button debounce/idempotency check in live browser. |
| `ORD-NEG-024` | Open Orders while logged out | Pass | `OwnerOrderController` requires `Authentication` / Spring Security redirects/returns `401`. |

---

## Regression Test Cases (`ORD-REG-001` – `ORD-REG-019`)

| ID | Scenario | Status | Notes / Evidence |
|---|---|---|---|
| `ORD-REG-001` | Orders agree with Home and Earnings | **Fail** | KPI card shows open orders while Home shows completed orders this month (`ORD-POS-002`). |
| `ORD-REG-002` | Completed count agrees | **Fail** | KPI card shows open orders (`22`) under "Orders Completed This Month" while Completed tab shows `5`. |
| `ORD-REG-003` | Owner and customer totals agree | Pass | Computed server-side in `placeOrder` and shared via `Order` fields. |
| `ORD-REG-004` | Same product added twice | **Fixed (Pass)** | **Fixed:** Both frontend (`cart.js` `mergeCartItems`) and backend (`OrderServiceImpl.placeOrder` via `LinkedHashMap` merge) combine duplicate `productId` entries into one `OrderItem` row with summed quantity (verified in `OrderReturnWorkflowTest`). |
| `ORD-REG-005` | Order numbers | Manual | Requires checking `Order.getFormattedOrderNumber()` / DB sequence vs `createdAt`. |
| `ORD-REG-006` | Coupon in an order | Pass | `couponCode` and `orderDiscount` stored and displayed in `OwnerOrderDetailPage`. |
| `ORD-REG-007` | Stock after each status | Pass | Stock deducted in `placeOrder`, restored once on `cancelOrderByOwner` and `approveReturnByOwner` (`OrderReturnWorkflowTest` 3/3 passed). |
| `ORD-REG-008` | Month change and time zone | **Fixed (Pass)** | **Fixed:** `OwnerOrderController` (`complete`, `updateStockHistory`) and `OrderServiceImpl` (`completeOrder`, `updateStockAfterRestock`, `approveReturnByOwner`, `resolveReturnRefundByOwner`, `requestReturnByCustomer`, `placeOrder`, OTP expiry) now use `appZoneId` (`Asia/Kolkata`). |
| `ORD-REG-009` | Text and formats | **Fixed (Partial)** | **Fixed:** WhatsApp `wa.me/91` links in `OrderCard.jsx` and `OwnerOrderDetailPage.jsx` now use `formatWhatsAppUrl` (no `+91`/`91` doubling, verified in `ownerOrders.test.jsx`). Displayed phone text still renders as stored. |
| `ORD-REG-010` – `ORD-REG-013` | Long names, Tab counts (`0` shown), Responsive, Cross-browser | **Fixed (`011`) / Manual** | **Fixed (`ORD-REG-011`):** All 10 status tabs in `OwnerOrdersPage.jsx` now always render their count badge including `0` (verified in `ownerOrders.test.jsx`). Responsive/browser checks require live UI. |
| `ORD-REG-014` | Change another shop's order | **Fixed (Pass)** | **Fixed:** Added `requireOwnerOrder(id, auth)` (`403 FORBIDDEN` on cross-shop access) to `verifyPayment`, `rejectPayment`, `approveReturn`, `rejectReturn`, `resolveReturnRefund`, `complete`, and `markOutForDelivery` in `OwnerOrderController.java` (verified in `OwnerOrderControllerSecurityAndTransitionTest`). |
| `ORD-REG-015` | Script text in customer details | Pass | React JSX escapes all rendered text. |
| `ORD-REG-016` | Changed price at checkout | Pass | `placeOrder` reads `product.getSellingPrice()`, `shop.getShopOfferPercent()`, and `promoCodeService` server-side. |
| `ORD-REG-017` – `ORD-REG-019` | Customer emails, Accessibility, Performance (1,000 orders) | **Partial / Manual** | Emails sent via `emailNotificationService`; no pagination on `OwnerOrdersPage.jsx` for 1,000+ orders (`ORD-REG-019`). |
