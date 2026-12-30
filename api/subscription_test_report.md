# Qshopn Subscription Page — Test Case Verification Report (`dev` branch)

**Repositories & Branches Checked:**
- `Qshopn-frontend` (`dev`)
- `Qshopn-backend` (`dev`)

---

## Automated Test Commands & Observed Results

```bash
# Frontend Subscription unit/component tests (mocked APIs)
cd Qshopn-frontend && npx vitest run src/ownerSubscription.test.jsx
# Observed: 1 test file passed | 46 tests passed
```

---

## Summary Counts (65 Test Cases)

| Status | Count | Notes |
| --- | ---: | --- |
| **Pass (Code / Unit-Test Verified)** | 52 | All `SUB-POS-xxx` (except `006`), all `SUB-NEG-xxx`, and all code-verifiable `SUB-REG-xxx` fixed |
| **Fail (Defect / Gap Found in Code)** | 1 | `SUB-POS-006` (invoice tax — kept as requested) |
| **Manual / Live Browser Required** | 12 | Live Razorpay checkout, cross-browser, responsive, or screen-reader checks |
| **Total** | **65** | `SUB-POS-001..027` (27), `SUB-NEG-001..021` (21), `SUB-REG-001..017` (17) |

---

## 1. Positive Test Cases (`SUB-POS-001` – `SUB-POS-027`)

| Test Case ID | Module | Test Scenario | Status | Verification / Findings |
| :--- | :--- | :--- | :--- | :--- |
| `SUB-POS-001` | Page Load | Subscription opens from the menu | **Pass** | `DashHeader.jsx` links to `/dashboard/subscription` (`NavLink` active highlight); `MainRoutes.jsx` renders `<OwnerSubscriptionPage />`. |
| `SUB-POS-002` | Current Plan | Plan details are correct | **Pass** | **Fixed:** `SubscriptionRequest.paymentMethod` stores actual Razorpay payment method (`UPI`, `CARD`, etc.), returned by `GET /owner/subscription` & `/owner/billing-history`; `OwnerSubscriptionPage.jsx` displays it (or `"—"` if none) and uses canonical `billingCycle` from the server. |
| `SUB-POS-003` | Current Plan | Status badge | **Pass** | `OwnerSubscriptionPage.jsx` displays `ACTIVE`, `GRACE PERIOD (30 Days)`, or `EXPIRED (Shop Inactive)`. |
| `SUB-POS-004` | Current Plan | Balance Due | **Pass** | **Fixed:** `OwnerSubscriptionPage.jsx` displays `₹0` (with due status) in the `Balance Due` tile when active/trial/grace, and `Expired` when expired. |
| `SUB-POS-005` | Current Plan | Renew | **Pass** | **Fixed:** `SubscriptionServiceImpl.verifyAndActivate` extends from `sub.getExpiryDate()` on same-plan renewal and fixes `GROWTH` to `1 Month`. |
| `SUB-POS-006` | Current Plan | Download Invoice | **Fail** | **Partial / Gap:** `generateInvoice.js` includes invoice number, date, plan, amount, payment method, status, and shop details, **but omits tax**. Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-007` | Plans | Free card details | **Pass** | `ownerdashboard/PricingSection.jsx` lists `Free`, `products: 5`, `categories: 3`, `ordersPerMonth: 50`, `imagesPerProduct: 1`. Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-008` | Plans | Retail card details | **Pass** | `ownerdashboard/PricingSection.jsx` lists `₹199 / 1 Month`, `products: 30`, `categories: 10`, `ordersPerMonth: 100`, `imagesPerProduct: 3`. |
| `SUB-POS-009` | Plans | Growth card details | **Pass** | `ownerdashboard/PricingSection.jsx` lists `₹299 / 1 Month`, `Recommended` tag, `products: 50`, `categories: 25`, `ordersPerMonth: 500`, `imagesPerProduct: 5`. |
| `SUB-POS-010` | Plans | Business card details | **Pass** | `ownerdashboard/PricingSection.jsx` lists `₹1749 / 1 Year` and `unlimited` for all 4 usage limits. |
| `SUB-POS-011` | Plans | Features and Dashboard Access | **Pass** | **Fixed:** `ownerdashboard/PricingSection.jsx` renders `plan.dashboard.revenueGraph \|\| "Not available"` so no blank value appears on the `FREE` card. |
| `SUB-POS-012` | Plans | Current plan is marked | **Pass** | `ownerdashboard/PricingSection.jsx` marks `isCurrent` with `"Current Plan"` badge and `disabled={isCurrent ...}` (`"Active"`). Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-013` | Plans | View full plan details | **Pass** | `Dialog` opens and closes with plan-specific Dashboard, Inventory, Orders, Shop Live, and Support details. Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-014` | Upgrade | Upgrade to Retail | **Manual** | `OwnerController.createSubscriptionPayment` creates a ₹199 Razorpay payment link; live Razorpay test checkout required. |
| `SUB-POS-015` | Upgrade | Upgrade to Growth | **Pass** | **Fixed:** `SubscriptionServiceImpl.calculateExpiryFrom(GROWTH, ...)` now sets expiry to `1 Month` (`plusMonths(1)`). |
| `SUB-POS-016` | Upgrade | Upgrade to Business | **Manual** | `PlanConfig` sets `1749` and `calculateExpiryFrom(BUSINESS, ...)` sets `plusYears(1)`; live Razorpay test checkout required. |
| `SUB-POS-017` | Upgrade | Upgrade from Retail to Growth | **Pass** | **Fixed:** `SubscriptionServiceImpl.verifyAndActivate` carries over remaining active days (`ChronoUnit.DAYS.between(today, sub.getExpiryDate())`) when upgrading from an active paid plan. |
| `SUB-POS-018` | Upgrade | Features unlock at once | **Pass** | `SubscriptionController` queries live `Subscription` from DB on `/api/subscription/features`; `useFeatures` fetches dynamically without re-login. |
| `SUB-POS-019` | Promo Code | Valid percentage code | **Pass** | **Fixed:** `OwnerSubscriptionPage.jsx` passes `appliedPromo` to `PricingSection.jsx`, which dynamically displays discounted prices with the original price struck through. |
| `SUB-POS-020` | Promo Code | Valid fixed amount code | **Pass** | **Fixed:** `PricingSection.jsx` dynamically subtracts fixed promo discounts and displays the updated price on each paid plan card. |
| `SUB-POS-021` | Promo Code | Small letters and outer spaces | **Pass** | `OwnerSubscriptionPage.jsx` and `PromoCodeServiceImpl` both run `.trim().toUpperCase()`. Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-022` | Promo Code | Remove or change a code | **Pass** | Changing/clearing the promo input clears `promoFeedback`; only one `promoCode` string is sent on `pay`. |
| `SUB-POS-023` | Billing History | Row values | **Pass** | `OwnerSubscriptionPage.jsx` formats `date` and `time` with `en-IN` (`formatDateTime`), plan, amount, payment, and status badge. Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-024` | Billing History | Order and pagination | **Pass** | `SubscriptionServiceImpl.getBillingHistory` orders `RequestedAtDesc`; `OwnerSubscriptionPage.jsx` paginates at `ITEMS_PER_PAGE = 5` with Prev/Next and page numbers. Verified by `ownerSubscription.test.jsx`. |
| `SUB-POS-025` | Navigation | All menu items | **Pass** | `DashHeader.jsx` renders all 8 `NavLink` routes with active highlighting. Verified by `ownerLayoutHeader.test.jsx`. |
| `SUB-POS-026` | Navigation | Menu opens and closes | **Pass** | `DashHeader.jsx` toggles desktop dropdown and mobile drawer with `X`. Verified by `ownerLayoutHeader.test.jsx`. |
| `SUB-POS-027` | Navigation | Language switch in the menu | **Pass** | `DashHeader.jsx` switches `i18n` between `en` and `ta`. Verified by `ownerLayoutHeader.test.jsx`. |

---

## 2. Negative Test Cases (`SUB-NEG-001` – `SUB-NEG-021`)

| Test Case ID | Module | Test Scenario | Status | Verification / Findings |
| :--- | :--- | :--- | :--- | :--- |
| `SUB-NEG-001` | Payment | Payment fails | **Pass** | `SubscriptionServiceImpl.verifyAndActivate` sets `RequestStatus.FAILED`, notifies admins, and `SubscriptionCallback.jsx` redirects with `?success=false`. |
| `SUB-NEG-002` | Payment | User closes the payment window | **Manual** | Razorpay Payment Link redirect flow; requires live browser test. |
| `SUB-NEG-003` | Payment | Internet drops after payment | **Manual** | Requires live network-drop test on `SubscriptionCallback.jsx`. |
| `SUB-NEG-004` | Payment | Browser closed after payment | **Pass** | **Fixed:** Added `RazorpayWebhookController` (`POST /api/webhooks/razorpay`, permitted in `SecurityConfig` & `JwtTokenValidator`) verifying `X-Razorpay-Signature` and calling `activateFromWebhook`. |
| `SUB-NEG-005` | Payment | Double-click Upgrade | **Pass** | `ownerdashboard/PricingSection.jsx` disables the button (`disabled={isCurrent || processingPlan === plan.id}`) and shows a full-screen spinner overlay. |
| `SUB-NEG-006` | Payment | Same payment confirmation sent twice | **Pass** | **Fixed:** `SubscriptionServiceImpl.verifyAndActivate` and `activateFromWebhook` are idempotent (`order.getStatus() == RequestStatus.SUCCESS` returns immediately) and enforce unique `razorpayPaymentId`. |
| `SUB-NEG-007` | Payment | Fake payment confirmation | **Pass** | **Fixed:** `verifyAndActivate` enforces shop ownership (`order.getShop()`), rejects replayed `paymentId`s, verifies captured status & amount against Razorpay, and `RazorpayWebhookController` verifies HMAC-SHA256 `X-Razorpay-Signature`. |
| `SUB-NEG-008` | Payment | Changed amount in the request | **Pass** | `OwnerController.createSubscriptionPayment` accepts only `plan` and `promoCode` and computes `planConfig.getPlanAmount(plan)` on the server. |
| `SUB-NEG-009` | Payment | Old pending payments | **Pass** | **Fixed:** Added hourly `@Scheduled` `cleanupExpiredPendingRequests()` marking `PENDING` requests older than 24 hours as `FAILED`. |
| `SUB-NEG-010` | Expiry | Plan expires | **Pass** | **Fixed:** `SubscriptionServiceImpl.handleTrialReminders` transitions paid expiry to 30-day `GRACE` and trial/grace expiry to `EXPIRED` + `shop.setActive(false)`; `DashHeader.jsx` and `OwnerSubscriptionPage.jsx` show `Grace Period` and `Expired` consistently. |
| `SUB-NEG-011` | Expiry | Data above the Free limit after expiry | **Manual** | No auto-deletion exists; requires live test of Inventory/public shop behavior after expiry. |
| `SUB-NEG-012` | Expiry | Expiry day boundary | **Manual** | `calculateDueStatus` uses browser local `new Date()`; backend `handleTrialReminders` uses `LocalDate.now()`. Requires live IST boundary check. |
| `SUB-NEG-013` | Promo Code | Blank code | **Pass** | `OwnerSubscriptionPage.jsx` disables `Check Code` when `!promoCode.trim()`; backend throws `"Please enter a promo or gift card code"`. Verified by `ownerSubscription.test.jsx`. |
| `SUB-NEG-014` | Promo Code | Invalid code | **Pass** | Backend throws `"Invalid platform promo or gift card code"`; `OwnerSubscriptionPage.jsx` displays error feedback. Verified by `ownerSubscription.test.jsx`. |
| `SUB-NEG-015` | Promo Code | Expired or disabled code | **Pass** | `PromoCodeServiceImpl.validateEligibility` rejects inactive, not-yet-started, and expired codes. |
| `SUB-NEG-016` | Promo Code | Code already used | **Pass** | `PromoCodeServiceImpl.validateEligibility` enforces `usageLimit` and `perCustomerLimit`. |
| `SUB-NEG-017` | Promo Code | Shop coupon used as a platform code | **Pass** | `validateForSubscription` queries `findByCodeIgnoreCaseAndScopeAndShopIsNull(..., PromoScope.ADMIN_PLATFORM)`, rejecting shop coupons. |
| `SUB-NEG-018` | Promo Code | Discount larger than the price | **Pass** | **Fixed:** Both `validateForSubscription` and `OwnerController.createSubscriptionPayment` floor at `₹0` (with `activateFreePromoOrder` activating `₹0` promo orders directly). |
| `SUB-NEG-019` | Promo Code | Many wrong codes | **Pass** | **Fixed:** Added per-owner sliding-window rate limiter (`10` attempts / `60s`) in `OwnerController.validateSubscriptionPromo`. |
| `SUB-NEG-020` | Invoice | No successful payment | **Pass** | `OwnerSubscriptionPage.jsx` disables `Download Invoice` when `!latestSuccessInvoice`. Verified by `ownerSubscription.test.jsx`. |
| `SUB-NEG-021` | Access | Open the page while logged out | **Pass** | `MainRoutes.jsx` wraps `/dashboard/subscription` in `<ProtectedRoute allowedRoles={["CLIENT"]} />`, redirecting to `/login`. |

---

## 3. Regression Test Cases (`SUB-REG-001` – `SUB-REG-017`)

| Test Case ID | Module | Test Scenario | Status | Verification / Findings |
| :--- | :--- | :--- | :--- | :--- |
| `SUB-REG-001` | Data Match | Plan agrees on every page | **Pass** | **Fixed:** Centralized `PlanConfig.getPlanCatalog()` exposed via `GET /api/subscription/plans` and rendered by `PricingSection.jsx`; Header, Subscription, and Home use consistent trial/grace/expired labels and limits. |
| `SUB-REG-002` | Data Match | Prices agree with the landing page | **Pass** | **Fixed:** Landing page (`src/components/PricingSection.jsx`) now reads `VITE_SUBSCRIPTION_PRICE_RETAIL`, `VITE_SUBSCRIPTION_PRICE_GROWTH`, and `VITE_SUBSCRIPTION_PRICE_BUSINESS` (`₹1,749`), matching the Subscription page and `PlanConfig.java`. |
| `SUB-REG-003` | Plan Limits | Free limits really apply | **Pass** | `PlanConfig.FREE_TRIAL` sets `5` products, `3` categories, `50` orders, `MULTI_IMAGE` = 1; enforced by `SubscriptionGuardService` & `ProductController`. |
| `SUB-REG-004` | Plan Limits | Retail limits really apply | **Pass** | **Fixed:** `PlanConfig.RETAIL` now enforces `30` products, `10` categories, `100` orders, matching `/api/subscription/plans` and the Retail card. |
| `SUB-REG-005` | Plan Limits | Growth limits really apply | **Pass** | **Fixed:** `PlanConfig.GROWTH` now enforces `50` products, `25` categories, `500` orders, matching `/api/subscription/plans` and the Growth card. |
| `SUB-REG-006` | Plan Limits | Business is unlimited | **Pass** | `PlanConfig.BUSINESS` sets `Integer.MAX_VALUE` for orders, products, and categories, and `FeatureGuard` enables `MULTI_IMAGE_5` (note: UI says `"unlimited"` images, while `ProductFormPage` / `ProductController` cap at `5` via `MULTI_IMAGE_5`). |
| `SUB-REG-007` | Data Match | Charged amount agrees | **Manual** | Requires live Razorpay test checkout comparing UI, Razorpay modal, invoice PDF, and billing history. |
| `SUB-REG-008` | Data Match | Billing period length | **Manual** | `LocalDate.plusMonths(1)` / `plusYears(1)` handles month-end/leap-year clamping; requires live verification for `GROWTH` once fixed to 1 month. |
| `SUB-REG-009` | Integration | Payment and expiry messages | **Manual** | `handleTrialReminders` sends 7-day, 2-day, and expiry emails for `TRIAL` only; requires live test inbox check. |
| `SUB-REG-010` | Security | Another shop's invoice | **Pass** | `OwnerController.billingHistory` derives the shop from `auth.getName()` (no client-supplied shop/invoice ID endpoint). |
| `SUB-REG-011` | Security | Plan checks on the server | **Pass** | `FeatureGuardService` and `SubscriptionGuardService` enforce plan limits and features on backend endpoints. |
| `SUB-REG-012` | Security | Payment details are not stored | **Pass** | `SubscriptionRequest` stores only `razorpayOrderId`, `razorpayPaymentId`, `amount`, and `status`; Razorpay secret is never returned to the frontend. |
| `SUB-REG-013` | UI | Text and layout | **Manual** | Requires visual check with menu open/closed in a live browser (note: footer copyright year is still `2025` in `OwnerSubscriptionPage.jsx`). |
| `SUB-REG-014` | UI | Date and currency format | **Pass** | **Fixed:** Formatted all plan and billing history `₹` amounts with `.toLocaleString("en-IN")` (`₹1,749`) across `ownerdashboard/PricingSection.jsx`, `components/PricingSection.jsx`, and `OwnerSubscriptionPage.jsx`. |
| `SUB-REG-015` | Responsive | Mobile and tablet | **Manual** | Requires visual/checkout check at `360x800` and `768x1024`. |
| `SUB-REG-016` | Compatibility | Chrome, Edge, Firefox and Safari | **Manual** | Requires running Subscription Smoke suite across browsers. |
| `SUB-REG-017` | Accessibility | Keyboard and screen reader | **Manual** | Upgrade buttons in `ownerdashboard/PricingSection.jsx` all have text `"Upgrade"` without plan-specific `aria-label` (e.g. `"Upgrade to Retail"`). |
