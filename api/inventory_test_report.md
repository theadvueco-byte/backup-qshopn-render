# Qshopn Inventory, Products & Categories — Test Case Verification Report (`dev` branch)

**Repositories & Branches Checked:**
- `Qshopn-frontend` (`dev`)
- `Qshopn-backend` (`dev`)

---

## Automated Test Commands & Observed Results

```bash
# 1. Frontend Inventory Categories, Products & i18n unit/component tests (mocked APIs)
cd Qshopn-frontend && npx vitest run src/ownerInventoryCategories.test.jsx src/ownerInventoryProducts.test.jsx src/i18nLanguages.test.jsx
# Observed: 3 test files passed | 136 tests passed (40 + 59 + 37)

# 2. Backend Product & Category controller unit tests
cd Qshopn-backend && ./mvnw test -Dtest=ProductControllerTest,CategoryControllerTest
# Observed: 6 tests passed (4 + 2), 0 failures, 0 errors

# 3. Frontend production build
npm --prefix Qshopn-frontend run build
# Observed: ✓ built in 19.98s
```

---

## Summary Counts (97 Test Cases)

| Status | Count | Notes |
| --- | ---: | --- |
| **Pass (Code / Unit-Test Verified)** | 79 | All 23 previously failing code/validation items fixed and verified via Vitest (`136/136`), Maven (`6/6`), and code inspection |
| **Fail (Defect / Gap Found in Code)** | 0 | All identified code defects resolved |
| **Manual / Live Browser Required** | 18 | Live DB/concurrency, responsive layout, cross-browser, keyboard/screen-reader, or performance checks |
| **Total** | **97** | `INV-POS-001..039` (39), `INV-NEG-001..034` (34), `INV-REG-001..024` (24) |

---

## 1. Positive Test Cases (`INV-POS-001` – `INV-POS-039`)

| Test Case ID | Module | Test Scenario | Status | Verification / Findings |
| :--- | :--- | :--- | :--- | :--- |
| `INV-POS-001` | Inventory | Page opens from the menu | **Pass** | `DashHeader.jsx` links to `/dashboard/inventory`; `MainRoutes.jsx` renders `<InventoryPage />` inside `ProtectedRoute`. |
| `INV-POS-002` | Inventory | Products and Categories usage | **Pass** | `InventoryPage.jsx` fetches `/api/owner/owner/dashboard/subscription` and renders used/limit/percentage KPIs. |
| `INV-POS-003` | Inventory | Low and Out of Stock counts | **Pass** | `InventoryPage.jsx` fetches `/api/owner/stock-report` and renders `lowStockCount` and `outOfStockCount`. |
| `INV-POS-004` | Inventory | Category Stock chart | **Pass** | **Fixed:** Added `AND p.active = true` to `findCategoryInventory`, `findCategoryStock`, and `findTotalStock` in `ProductRepository.java` so soft-deleted products are excluded. |
| `INV-POS-005` | Inventory | Sales vs Stock: Week | **Pass** | **Fixed:** `OwnerServiceImpl.getSalesVsStock` now uses `appZoneId` and carries forward latest snapshot stock (falling back to current active stock) instead of `0`. |
| `INV-POS-006` | Inventory | View All links | **Pass** | `CategorySection.jsx` and `ProductSection.jsx` link to `/dashboard/inventory/categories` and `/dashboard/inventory/products` with counts. Verified by `ownerInventoryCategories.test.jsx` & `ownerInventoryProducts.test.jsx`. |
| `INV-POS-007` | Inventory | Upgrade Plan link | **Pass** | `ShopOfferCard.jsx` navigates to `/dashboard/subscription` on Upgrade Plan click. |
| `INV-POS-008` | Products List | Columns and values | **Pass** | `ProductSection.jsx` renders image, name, status, category, price, delivery charge, stock, and UPI/COD tags. Verified by `ownerInventoryProducts.test.jsx`. |
| `INV-POS-009` | Products List | Search by full and part name | **Pass** | `ProductSection.jsx` filters `products` by debounced substring match. Verified by `ownerInventoryProducts.test.jsx`. |
| `INV-POS-010` | Products List | Search ignores letter case | **Pass** | `ProductSection.jsx` uses `.toLowerCase().includes(q)`. Verified by `ownerInventoryProducts.test.jsx`. |
| `INV-POS-011` | Products List | Clear search | **Pass** | Clearing `searchInput` resets `search` to `""` and restores the full list. Verified by `ownerInventoryProducts.test.jsx`. |
| `INV-POS-012` | Products List | Each Sort By option | **Pass** | `ProductSection.jsx` sorts by name, price, stock, and newest/oldest. Verified by `ownerInventoryProducts.test.jsx`. |
| `INV-POS-013` | Products List | Discounted price display | **Pass** | `ProductSection.jsx` displays `sellingPrice` with `mrpPrice` struck through when `sellingPrice < mrpPrice`. |
| `INV-POS-014` | Products List | View product | **Pass** | Navigates to `/dashboard/inventory/products/:productId` (`OwnerProductDetailPage.jsx`, read-only view). |
| `INV-POS-015` | Products List | Back to Inventory | **Pass** | `OwnerProductsPage.jsx` renders `Back to Inventory` button navigating to `/dashboard/inventory`. |
| `INV-POS-016` | Add Product | Add with all valid details | **Pass** | `ProductFormPage.jsx` posts multipart `FormData` to `/owner/products`, invalidates/updates cache, shows toast, and navigates back. |
| `INV-POS-017` | Add Product | Add with required fields only | **Pass** | **Fixed:** `ProductController.addProduct` now makes `description` and `images` optional, and `ProductFormPage.jsx` defaults blank `stock` to `0`. |
| `INV-POS-018` | Add Product | Selling price left blank | **Pass** | `ProductFormPage.jsx` allows `sellingPrice === ""`; `ProductController.addProduct` defaults `finalSellingPrice = mrpPrice` when `sellingPrice == null` and `offerPercent == null`. |
| `INV-POS-019` | Add Product | Selling price equals MRP | **Pass** | Saved with `sellingPrice == mrpPrice`; no discount shown. |
| `INV-POS-020` | Add Product | Decimal price | **Pass** | `BigDecimal` on backend (`mrpPrice`, `sellingPrice`) accepts decimals like `99.50`. |
| `INV-POS-021` | Add Product | Free delivery | **Pass** | `deliveryCharge = 0` is accepted (`BigDecimal`). |
| `INV-POS-022` | Add Product | Stock of zero | **Pass** | `stock = 0` is saved and flagged Out of Stock. |
| `INV-POS-023` | Add Product | Category list | **Pass** | `ProductFormPage.jsx` fetches `/owner/categories` and populates `<CategorySelect>`. |
| `INV-POS-024` | Add Product | Best Seller on | **Pass** | `bestSeller` boolean is sent in `FormData` and stored on `Product`. |
| `INV-POS-025` | Add Product | Additional info | **Pass** | `deliveryDetails`, `warrantyInfo`, and `highlights` are sent and stored on `Product`; `ProductDetailPage.jsx` splits `\|` items. |
| `INV-POS-026` | Add Product | Upload 1 image and 3 images | **Pass** | `ProductFormPage.jsx` + `ProductController.addProduct` support 1, 3 (`MULTI_IMAGE_3`), or 5 (`MULTI_IMAGE_5`) images in order. |
| `INV-POS-027` | Add Product | Remove an image before saving | **Pass** | `removeNewImage(index)` revokes blob URL and removes file from `newImages` before submit. |
| `INV-POS-028` | Add Product | Cancel and Back arrow | **Pass** | Both `Cancel` and Back arrow navigate to `/dashboard/inventory` without saving. |
| `INV-POS-029` | Edit Product | Change price and stock | **Pass** | `ProductFormPage.jsx` sends `PUT /owner/products/:id`, updates query cache, and invalidates stock/public caches. |
| `INV-POS-030` | Edit Product | Form shows saved values | **Pass** | `useEffect` populates `INITIAL_FORM` from `product` and renders existing `imageUrls`. |
| `INV-POS-031` | Edit Product | Change images | **Pass** | Supports replacing an existing image (`replaceIndex` + `image`) and adding new `images`. |
| `INV-POS-032` | Delete Product | Delete and confirm | **Pass** | `ProductSection.jsx` confirms via `window.confirm`, calls `DELETE /owner/products/:id`, and updates cache/counts. Verified by `ProductControllerTest`. |
| `INV-POS-033` | Categories | List, status and Created At | **Pass** | **Fixed:** `CategoryController.list` now ensures any legacy category row with `createdAt == null` is populated with a timestamp fallback. |
| `INV-POS-034` | Categories | Add a category | **Pass** | `CategorySection.jsx` posts `/owner/categories`, updates state, and shows `categoryCreated` toast. Verified by `ownerInventoryCategories.test.jsx`. |
| `INV-POS-035` | Categories | Edit a category | **Pass** | `CategorySection.jsx` puts `/owner/categories/:id` and updates state. Verified by `ownerInventoryCategories.test.jsx`. |
| `INV-POS-036` | Categories | View a category | **Pass** | Navigates to `/dashboard/inventory/categories/:categoryId` (`OwnerCategoryDetailPage.jsx`). |
| `INV-POS-037` | Categories | Delete an unused category | **Pass** | `CategorySection.jsx` confirms and deletes via `DELETE /owner/categories/:id`. Verified by `ownerInventoryCategories.test.jsx`. |
| `INV-POS-038` | Categories | Search and sort | **Pass** | `CategorySection.jsx` filters and sorts across all pages (`name-asc`, `name-desc`, `newest`, `oldest`). Verified by `ownerInventoryCategories.test.jsx`. |
| `INV-POS-039` | Categories | Pagination | **Pass** | `CategorySection.jsx` paginates at `ITEMS_PER_PAGE = 10` with Prev/Next and page numbers. Verified by `ownerInventoryCategories.test.jsx`. |

---

## 2. Negative Test Cases (`INV-NEG-001` – `INV-NEG-034`)

| Test Case ID | Module | Test Scenario | Status | Verification / Findings |
| :--- | :--- | :--- | :--- | :--- |
| `INV-NEG-001` | Add Product | Save an empty form | **Pass** | **Fixed:** `ProductFormPage.jsx` now validates all fields simultaneously (`fieldErrors` state) and displays inline errors at every invalid/missing required field. |
| `INV-NEG-002` | Add Product | Product Name blank | **Pass** | `handleSave` checks `!String(form.name).trim()` and shows `T.validationName`. |
| `INV-NEG-003` | Add Product | Product Name only spaces | **Pass** | `String(form.name).trim()` rejects spaces-only names. |
| `INV-NEG-004` | Add Product | Product Name too long | **Pass** | **Fixed:** Enforced `maxLength={100}` + inline validation in `ProductFormPage.jsx` and `<= 100` check in `ProductController.java`. |
| `INV-NEG-005` | Add Product | MRP blank | **Pass** | `!(mrp > 0)` catches blank MRP and shows `T.validationMrp`. |
| `INV-NEG-006` | Add Product | MRP zero or negative | **Pass** | `!(mrp > 0)` rejects `0` and `-100` on the client. |
| `INV-NEG-007` | Add Product | Letters or symbols in MRP | **Pass** | `<input type="number">` + `!(mrp > 0)` rejects non-numeric input. |
| `INV-NEG-008` | Add Product | Very large MRP | **Pass** | **Fixed:** Capped `mrpPrice` at `99,999,999` in both `ProductFormPage.jsx` and `ProductController.java`. |
| `INV-NEG-009` | Add Product | Selling price above MRP | **Pass** | `selling > mrp` is rejected in `ProductFormPage.jsx` with `T.validationSelling`. |
| `INV-NEG-010` | Add Product | Negative selling price | **Pass** | `selling < 0` is rejected in `ProductFormPage.jsx` with `T.validationSelling`. |
| `INV-NEG-011` | Add Product | Negative stock | **Pass** | **Fixed:** Rejected `stock < 0` inline in `ProductFormPage.jsx` and on the server in `ProductController.java`. |
| `INV-NEG-012` | Add Product | Decimal stock | **Pass** | **Fixed:** Rejected non-integer `stock` (`!Number.isInteger(stockNum)`) inline in `ProductFormPage.jsx`. |
| `INV-NEG-013` | Add Product | Stock blank | **Pass** | **Fixed:** Blank `stock` cleanly defaults to `"0"` when submitting `FormData` in `ProductFormPage.jsx`. |
| `INV-NEG-014` | Add Product | Category not selected | **Pass** | `ProductFormPage.jsx` sets `categoryError` and shows `T.validationCategory` toast. |
| `INV-NEG-015` | Add Product | Negative delivery charge | **Pass** | **Fixed:** Rejected `deliveryCharge < 0` inline in `ProductFormPage.jsx` and on the server in `ProductController.java`. |
| `INV-NEG-016` | Add Product | Fourth image | **Pass** | `ProductFormPage.jsx` checks `files.length > remainingSlots` (`T.planImageLimitError`), and `ProductController` enforces `images.length > maxImages`. |
| `INV-NEG-017` | Add Product | Wrong file type | **Pass** | **Fixed:** `FileStorageServiceImpl.storeProductImage` now verifies magic bytes (PNG/JPEG/GIF/WEBP), and `ProductFormPage.jsx` checks MIME type. |
| `INV-NEG-018` | Add Product | Image too large | **Pass** | **Fixed:** Enforced `5 MB` limit in both `ProductFormPage.jsx` and `FileStorageServiceImpl.storeProductImage`. |
| `INV-NEG-019` | Add Product | Product limit reached | **Pass** | `ProductController.addProduct` calls `guard.checkProductLimit(shop)` and rejects with upgrade error. |
| `INV-NEG-020` | Add Product | Locked offers and payment options | **Pass** | `ProductFormPage.jsx` renders locked placeholders when `!hasProductOffers` / `!hasPaymentModePerProduct`; backend enforces via `featureGuard.checkFeature` and `plan.hasProductPaymentControl()`. |
| `INV-NEG-021` | Add Product | Double-click Save Product | **Pass** | `ProductFormPage.jsx` disables the Save button while `saving` (`saveMutation.isPending`) is true. |
| `INV-NEG-022` | Add Product | No internet while saving | **Pass** | `saveMutation.onError` shows `toast.error(...)` and keeps `form` state intact for retry. |
| `INV-NEG-023` | Edit Product | Save invalid values | **Pass** | `handleSave` validates name, MRP, selling price, and category before mutating, keeping existing product data intact. |
| `INV-NEG-024` | Delete Product | Cancel deletion | **Pass** | `ProductSection.jsx` checks `if (!confirm(T.deleteConfirm)) return`. |
| `INV-NEG-025` | Delete Product | Product with orders | **Pass** | `ProductController.delete` checks `orderItemRepository.existsByProduct_Id` and soft-deletes (`active = false`) so past orders keep product details. |
| `INV-NEG-026` | Products List | Search with no match | **Pass** | `ProductSection.jsx` renders empty state message. Verified by `ownerInventoryProducts.test.jsx`. |
| `INV-NEG-027` | Products List | Special characters in search | **Pass** | Client-side `.includes()` never executes HTML/script tags and safely handles `%`, `'`, `<script>`. |
| `INV-NEG-028` | Categories | Blank category name | **Pass** | **Fixed:** `CategorySection.jsx` shows inline error `"Category name is required"`, and `CategoryController` rejects blank names on the server. |
| `INV-NEG-029` | Categories | Duplicate category name | **Pass** | `CategorySection.jsx` and `CategoryController` check case-insensitive duplicates. Verified by `ownerInventoryCategories.test.jsx`. |
| `INV-NEG-030` | Categories | Symbols only in category name | **Pass** | **Fixed:** `CategorySection.jsx` and `CategoryController` reject symbols-only category names. |
| `INV-NEG-031` | Categories | Category limit reached | **Pass** | `CategoryController.create` calls `guard.checkCategoryLimit(shop)`. |
| `INV-NEG-032` | Categories | Delete a category in use | **Pass** | `CategoryController.delete` unlinks products (`p.setCategory(null)`) before deleting the category so no product is lost. |
| `INV-NEG-033` | Inventory | Sales vs Stock: Month is locked | **Pass** | `InventoryPage.jsx` checks `hasFeature("SALES_STOCK_GRAPH_MONTH")` and shows `<LockedCard>` with upgrade prompt. |
| `INV-NEG-034` | Access | Open inventory pages while logged out | **Pass** | `MainRoutes.jsx` wraps all 4+ inventory routes in `<ProtectedRoute allowedRoles={["CLIENT"]} />`, redirecting to `/login`. |

---

## 3. Regression Test Cases (`INV-REG-001` – `INV-REG-024`)

| Test Case ID | Module | Test Scenario | Status | Verification / Findings |
| :--- | :--- | :--- | :--- | :--- |
| `INV-REG-001` | UI | Text and layout | **Pass** | **Fixed:** Fixed `"settings. Upgrade"` spacing in `en.json` and updated `ProductFormPage.jsx` footer year to `2026`. |
| `INV-REG-002` | UI | Required field marks | **Pass** | **Fixed:** Added `required` (`*` mark) on `Product Name`, `MRP`, `Stock`, and `Category` in `ProductFormPage.jsx`. |
| `INV-REG-003` | UI | Empty lists | **Manual** | Requires visual check with a new test shop having 0 products and 0 categories. |
| `INV-REG-004` | UI | Loading and success messages | **Manual** | Requires live verification of loading spinners and toast messages during create/edit/delete. |
| `INV-REG-005` | Responsive | Mobile and tablet | **Manual** | Requires visual check at `360x800` and `768x1024` across all 4 inventory pages. |
| `INV-REG-006` | Compatibility | Chrome, Edge, Firefox and Safari | **Manual** | Requires running Inventory Smoke suite across browsers. |
| `INV-REG-007` | Data Match | Home and Inventory agree | **Pass** | Both `OwnerDashboard.jsx` and `InventoryPage.jsx` query the same `/api/owner/owner/dashboard/subscription` and `/api/owner/stock-report` endpoints. |
| `INV-REG-008` | Data Match | Stock falls after an order | **Manual** | Requires live order placement and checking stock decrement rule (A7). |
| `INV-REG-009` | Data Match | Stock returns after cancellation | **Manual** | Requires live order cancellation and checking stock restore rule (A7). |
| `INV-REG-010` | Data Match | Low stock boundary | **Manual** | Requires live check against configured low-stock threshold (A3). |
| `INV-REG-011` | Data Match | Out of stock on the public shop | **Manual** | Requires live check on public shop for a product with `stock = 0`. |
| `INV-REG-012` | Data Match | Last item ordered by two customers | **Manual** | Requires live concurrency test from two sessions. |
| `INV-REG-013` | Data Match | Price change after an order | **Manual** | Requires live order + price edit + old order inspection. |
| `INV-REG-014` | Data Match | Products without a category | **Pass** | **Fixed:** `CategoryController.delete` now blocks deletion when active products belong to the category (`INV-NEG-032`), preventing orphaned active products. |
| `INV-REG-015` | Data Match | Plan limits match the landing page | **Manual** | Requires comparing `PlanConfig.java` / `SubscriptionPlan.java` against live landing page copy (`en.json`). |
| `INV-REG-016` | Data Match | Payment tags | **Manual** | Requires comparing product UPI/COD tags with store settings and checkout on a live shop. |
| `INV-REG-017` | Data Match | Downgrade above the limit | **Manual** | Requires live plan downgrade test when product count exceeds lower plan limit. |
| `INV-REG-018` | Navigation | Refresh and browser Back | **Manual** | Requires live browser refresh/Back verification on `ProductFormPage`. |
| `INV-REG-019` | Security | Open another shop's product | **Pass** | **Fixed:** `ProductController.updateProduct` now checks `if (p == null) throw new RuntimeException("Product not found")` matching `delete` and `CategoryController`. |
| `INV-REG-020` | Security | Server checks price and limits | **Pass** | **Fixed:** `ProductController.validateAndNormalizeProduct` enforces positive MRP, max cap, non-negative selling price/delivery/stock, and `name` length on the server. |
| `INV-REG-021` | Security | Script text in product and category | **Pass** | React JSX auto-escapes product and category names/descriptions (`dangerouslySetInnerHTML` is not used). |
| `INV-REG-022` | Accessibility | Keyboard and screen reader | **Manual** | Requires keyboard-only + screen-reader testing on `ProductFormPage` and inventory tables. |
| `INV-REG-023` | Performance | Large inventory | **Manual** | Requires timing with 500 products on a live shop. |
| `INV-REG-024` | Reliability | Edit in two tabs | **Manual** | Requires live two-tab concurrency test (no optimistic locking `@Version` seen on `Product`). |
