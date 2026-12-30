# Subscription Payment Verification & Failed Log Runbook

Guide for verifying **"User paid in Razorpay, but subscription did not activate"**, checking **failed payment logs**, and testing **webhook / idempotency / cron reconciliation** APIs.

---

## 1. Where Logs Are Stored

Configured in `src/main/resources/logback-spring.xml`:
- **All INFO/WARN/ERROR logs:** `Qshopn-backend/logs/app.log` (daily archive: `logs/app-YYYY-MM-DD.log`)
- **ERROR-only logs:** `Qshopn-backend/logs/error.log` (daily archive: `logs/error-YYYY-MM-DD.log`)
- Every line includes `[corrId=<id> user=<email>]`.

### Quick Log Search Commands

```bash
cd Qshopn-backend

# 1. Check all subscription payment failures
grep -ni "Subscription payment\|payment\.failed\|reconciliation error\|Invalid webhook" logs/error.log logs/app.log

# 2. Check webhook activations & 5-minute cron activity
grep -ni "Activating subscription via webhook\|5-min payment reconciliation\|Rejected Razorpay webhook" logs/app.log

# 3. Trace a specific shop or Razorpay reference (plink_... / order_... / pay_...)
grep -ni "SHOP01\|plink_\|pay_" logs/app.log logs/error.log
```

---

## 2. Case A: User Paid in Razorpay, Subscription Not Activated

Follow these steps in order:

### Step 1 — Check Database (`subscription_request` & `subscription`)

```sql
-- 1. Find the latest payment attempts for the shop
SELECT sr.id,
       s.public_code,
       sr.requested_plan,
       sr.amount,
       sr.status,
       sr.razorpay_order_id,
       sr.razorpay_payment_id,
       sr.payment_method,
       sr.failure_reason,
       sr.requested_at,
       sr.approved_at
FROM subscription_request sr
JOIN shops s ON s.id = sr.shop_id
WHERE s.public_code = '<SHOP_CODE>'
ORDER BY sr.requested_at DESC
LIMIT 10;

-- 2. Check current subscription & shop active flag
SELECT s.public_code,
       s.active AS shop_active,
       sub.plan,
       sub.status,
       sub.start_date,
       sub.expiry_date
FROM subscription sub
JOIN shops s ON s.id = sub.shop_id
WHERE s.public_code = '<SHOP_CODE>';
```

**What to look for:**
- `status = 'PENDING'` → Callback didn't complete and webhook hasn't arrived yet. Wait up to **5 minutes** for `reconcilePendingPayments()` (`@Scheduled(cron = "0 */5 * * * ?")`) to query Razorpay and activate it automatically.
- `status = 'FAILED'` → Check `failure_reason` and `logs/error.log`.
- `status = 'SUCCESS'` but `shop_active = false` → Check if `expiry_date` already passed (`handleTrialReminders()`).

### Step 2 — Check Razorpay Dashboard Webhook Delivery
1. Open **Razorpay Dashboard → Account & Settings → Webhooks → Select your webhook → Webhook Logs**.
2. Confirm `payment_link.paid` or `payment.captured` was sent to `https://<your-domain>/api/webhooks/razorpay` and returned `200 OK`.
3. If it returned **`401 Unauthorized`**:
   - Check `logs/app.log` for `Rejected Razorpay webhook: invalid or missing X-Razorpay-Signature`.
   - Verify `RAZORPAY_WEBHOOK_SECRET` in `.env` matches the **Secret** in Razorpay Dashboard.

---

## 3. Case B: Failed Payment Log Checks

When a payment fails via callback (`PUT /owner/subscription/verify`), webhook (`payment.failed` / `payment_link.expired`), or 24h timeout (`reconcilePendingPayments`):

| Source | What Gets Recorded | Where to Check |
| :--- | :--- | :--- |
| **Callback verify fail** | `Status=..., code=..., reason=...` | `logs/error.log` + `subscription_request.failure_reason` |
| **Webhook `payment.failed`** | `error_code: error_description` | `logs/error.log` + `subscription_request.failure_reason` |
| **Webhook `payment_link.expired` / `cancelled`** | `Webhook event: payment_link.expired` | `logs/app.log` + `subscription_request.failure_reason` |
| **24h stale `PENDING` cleanup** | `Pending payment expired after 24 hours` | `logs/error.log` + `subscription_request.status = 'FAILED'` |
| **Admin Notification** | `"Subscription Failed"` with `failureReason` | Admin dashboard bell notifications |

---

## 4. API Verification & Manual Replay (`curl`)

### A. Check Owner Subscription & Billing History
```bash
# 1. Login as owner (saves HttpOnly cookies to cookies.txt)
curl -i -c cookies.txt -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"owner@example.com","password":"YourPassword"}'

# 2. Check current subscription (plan, status, expiry, billingCycle, paymentMethod)
curl -s -b cookies.txt "http://localhost:8080/owner/subscription?shopId=<SHOP_CODE>"

# 3. Check billing history (invoices & statuses)
curl -s -b cookies.txt "http://localhost:8080/owner/billing-history"
```

### B. Manually Verify a Payment Callback (Idempotent)
```bash
curl -i -b cookies.txt -X PUT \
  "http://localhost:8080/owner/subscription/verify?razorpay_payment_id=pay_XXXX&razorpay_payment_link_id=plink_XXXX"
```
- **First call:** Activates plan, sets `status = SUCCESS`, `shop.active = true`.
- **Second call (same IDs):** Returns `200 OK` without extending expiry twice (idempotent).
- **Replaying same `payment_id` on a different order:** Rejected with `Payment ID has already been used`.
- **Wrong owner/shop:** Rejected with `Unauthorized subscription verification`.

### C. Test Signed Razorpay Webhook Locally
```bash
PAYLOAD='{"event":"payment_link.paid","payload":{"payment_link":{"entity":{"id":"plink_XXXX"}},"payment":{"entity":{"id":"pay_XXXX","method":"upi"}}}}'
SECRET="<YOUR_RAZORPAY_WEBHOOK_SECRET>"
SIG=$(printf '%s' "$PAYLOAD" | openssl dgst -sha256 -hmac "$SECRET" | awk '{print $2}')

curl -i -X POST http://localhost:8080/api/webhooks/razorpay \
  -H "Content-Type: application/json" \
  -H "X-Razorpay-Signature: $SIG" \
  -d "$PAYLOAD"
```

### D. Test `payment.failed` Webhook Logging
```bash
PAYLOAD='{"event":"payment.failed","payload":{"payment":{"entity":{"id":"pay_fail1","order_id":"order_XXXX","error_code":"BAD_REQUEST_ERROR","error_description":"Insufficient funds"}}}}'
SECRET="<YOUR_RAZORPAY_WEBHOOK_SECRET>"
SIG=$(printf '%s' "$PAYLOAD" | openssl dgst -sha256 -hmac "$SECRET" | awk '{print $2}')

curl -i -X POST http://localhost:8080/api/webhooks/razorpay \
  -H "Content-Type: application/json" \
  -H "X-Razorpay-Signature: $SIG" \
  -d "$PAYLOAD"
```
Then confirm the failure appears in `logs/error.log` and `subscription_request.failure_reason`.

---

## 5. Automated Unit Test Verification

```bash
cd Qshopn-backend
./mvnw test -Dtest=SubscriptionWebhookAndIdempotencyTest
```
Verifies:
- Invalid webhook signature → `401 Unauthorized`
- Duplicate `payment_link.paid` webhook → idempotent (single activation)
- `payment.failed` webhook → `FAILED` status + `failureReason` + error log
- 5-minute `reconcilePendingPayments()` → expires `PENDING` requests older than 24h
- `verifyAndActivate()` → rejects cross-shop verification and replayed `paymentId`

---

## 6. Sample Log Output (`logs/app.log` & `logs/error.log`)

Logs follow `logback-spring.xml`:
`%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] [corrId=%X{correlationId:-none} user=%X{user:-anonymous}] %logger{36} - %msg%n`

### A. `logs/app.log` (Success, Duplicate Replay, & Signature Warnings)

```text
2026-12-27 10:54:17.739 INFO  [http-nio-8080-exec-4] [corrId=9f2c1a8b user=anonymous] c.s.u.s.SubscriptionServiceImpl - Activating subscription via webhook: orderId=plink_abc123, paymentId=pay_xyz, method=UPI

2026-12-27 10:55:02.114 WARN  [http-nio-8080-exec-7] [corrId=3b8e4d12 user=anonymous] c.s.u.c.RazorpayWebhookController - Rejected Razorpay webhook: invalid or missing X-Razorpay-Signature

2026-12-27 10:56:10.402 WARN  [http-nio-8080-exec-9] [corrId=7a1d5e21 user=anonymous] c.s.u.s.SubscriptionServiceImpl - Duplicate paymentId replay ignored in webhook: paymentId=pay_xyz, orderId=plink_other99

2026-12-27 10:57:45.019 WARN  [http-nio-8080-exec-2] [corrId=4c9b2f10 user=anonymous] c.s.u.c.RazorpayWebhookController - Razorpay webhook payment_link.expired: linkId=plink_old77
```

### B. `logs/error.log` (Payment Failures, Callback Errors, & 5-Min Cron Errors)

```text
2026-12-27 10:54:17.764 ERROR [http-nio-8080-exec-5] [corrId=6e2a9c41 user=anonymous] c.s.u.c.RazorpayWebhookController - Razorpay webhook payment.failed: ref=order_fail1, paymentId=pay_f1, reason=BAD_REQUEST_ERROR: Insufficient funds
2026-12-27 10:54:17.764 ERROR [http-nio-8080-exec-5] [corrId=6e2a9c41 user=anonymous] c.s.u.s.SubscriptionServiceImpl - Marking subscription payment FAILED: shop=SHOP02, orderId=order_fail1, paymentId=pay_f1, reason=BAD_REQUEST_ERROR: Insufficient funds

2026-12-27 10:58:12.330 ERROR [http-nio-8080-exec-8] [corrId=1d4f8a90 user=owner@qshopn.com] c.s.u.s.SubscriptionServiceImpl - Subscription payment verification failed: shop=SHOP01, orderId=plink_test1, paymentId=pay_fail9, Status=failed, code=GATEWAY_ERROR, reason=Payment declined by bank

2026-12-27 11:00:00.120 ERROR [scheduling-1] [corrId=none user=anonymous] c.s.u.s.SubscriptionServiceImpl - Marking subscription payment FAILED: shop=SHOP03, orderId=plink_old, paymentId=null, reason=Pending payment expired after 24 hours

2026-12-27 11:05:00.412 ERROR [scheduling-1] [corrId=none user=anonymous] c.s.u.s.SubscriptionServiceImpl - 5-min payment reconciliation error for orderId=plink_net1, shop=SHOP04: Read timed out
```


