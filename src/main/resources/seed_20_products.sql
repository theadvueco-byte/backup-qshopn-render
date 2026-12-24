-- Seed 20 sample products for PostgreSQL (`products` table)
-- Usage:
--   Replace 'GNW1J8' with your target shop's public_code if needed.
--   Run with: psql "$DB_URL" -f src/main/resources/seed_20_products.sql

WITH target_shop AS (
    SELECT id AS shop_id
    FROM shops
    WHERE public_code = 'GNW1J8'
    LIMIT 1
),
target_cat AS (
    SELECT c.id AS category_id
    FROM categories c
    JOIN target_shop s ON c.shop_id = s.shop_id
    ORDER BY c.id ASC
    LIMIT 1
)
INSERT INTO products (
    name,
    description,
    mrp_price,
    selling_price,
    offer_percent,
    delivery_charge,
    stock,
    stock_threshold,
    active,
    best_seller,
    allow_upi,
    allow_cod,
    delivery_details,
    highlights,
    warranty_info,
    category_id,
    shop_id,
    created_at
)
SELECT
    v.name,
    v.description,
    v.mrp_price,
    v.selling_price,
    v.offer_percent,
    v.delivery_charge,
    v.stock,
    5,
    1,
    v.best_seller,
    1,
    1,
    'Delivered within 2-4 business days.',
    v.highlights,
    v.warranty_info,
    (SELECT category_id FROM target_cat),
    (SELECT shop_id FROM target_shop),
    NOW()
FROM (VALUES
    ('Wireless Bluetooth Earbuds', 'Compact TWS earbuds with deep bass and 24h charging case.', 2499.00, 1799.00, 28, 40.00, 25, 1, 'Bluetooth 5.3, ENC Mic, Type-C Fast Charge', '1 Year Warranty'),
    ('Fast Charging USB-C Cable 1.5m', 'Braided nylon USB-C cable supporting 65W PD charging.', 599.00, 349.00, 42, 0.00, 40, 1, '65W PD, Braided Nylon, 1.5m Length', '6 Months Warranty'),
    ('20W Dual Port Wall Adapter', 'Compact dual USB-C + USB-A fast charger.', 1299.00, 899.00, 31, 0.00, 18, 0, '20W PD, Surge Protection, BIS Certified', '1 Year Warranty'),
    ('Smart Fitness Watch', '1.83 inch HD display with heart rate & SpO2 tracking.', 3999.00, 2499.00, 38, 40.00, 12, 1, 'IP68 Waterproof, 7-Day Battery, Bluetooth Calling', '1 Year Warranty'),
    ('Portable Mini Bluetooth Speaker', '5W punchy speaker with built-in mic and SD slot.', 1499.00, 999.00, 33, 40.00, 4, 0, '5W Output, 8h Playtime, Splash Proof', '6 Months Warranty'),
    ('Ergonomic Wireless Mouse', 'Silent click 2.4GHz optical mouse with adjustable DPI.', 999.00, 649.00, 35, 0.00, 30, 0, '1600 DPI, Silent Click, Nano Receiver', '1 Year Warranty'),
    ('Aluminum Laptop Stand', 'Foldable ventilated stand for 11-17 inch laptops.', 1799.00, 1199.00, 33, 40.00, 15, 1, '6 Height Angles, Anti-Slip Silicone, Aluminum Alloy', 'No Warranty'),
    ('10000mAh Slim Power Bank', 'Pocket-size power bank with dual output ports.', 1999.00, 1399.00, 30, 40.00, 3, 1, '22.5W Fast Charge, Dual Output, LED Indicator', '1 Year Warranty'),
    ('Tempered Glass Screen Guard', '9H hardness edge-to-edge screen protector.', 499.00, 199.00, 60, 0.00, 60, 0, '9H Hardness, Anti-Fingerprint, Bubble Free', 'No Warranty'),
    ('Magnetic Car Phone Mount', '360-degree rotatable dashboard & vent phone holder.', 799.00, 449.00, 44, 0.00, 22, 0, 'Strong N52 Magnet, 360 Rotation, One-Hand Use', '6 Months Warranty'),
    ('Wired In-Ear Earphones', 'Clear stereo sound with inline mic and 3.5mm jack.', 699.00, 399.00, 43, 0.00, 0, 0, '10mm Driver, Tangle-Free Cable, Inline Mic', '6 Months Warranty'),
    ('Mechanical Gaming Keyboard', 'Compact TKL keyboard with rainbow backlight.', 3499.00, 2299.00, 34, 40.00, 9, 1, 'Blue Switches, Anti-Ghosting, Braided Cable', '1 Year Warranty'),
    ('LED Desk Study Lamp', 'Rechargeable touch-dimmer desk lamp with 3 color modes.', 1299.00, 849.00, 35, 40.00, 14, 0, '3 Color Modes, Eye-Care LED, USB Rechargeable', '6 Months Warranty'),
    ('4-Port USB 3.0 Hub', 'High-speed 5Gbps data hub for laptops & PCs.', 899.00, 549.00, 39, 0.00, 27, 0, '5Gbps Speed, Plug & Play, Slim Design', '6 Months Warranty'),
    ('Silicone Protective Phone Case', 'Shockproof matte-finish cover with raised camera lip.', 599.00, 299.00, 50, 0.00, 0, 0, 'Microfiber Lining, Drop Protection, Matte Grip', 'No Warranty'),
    ('128GB High-Speed MicroSD Card', 'Class 10 UHS-I memory card for phones & cameras.', 1599.00, 1099.00, 31, 0.00, 20, 1, 'Up to 100MB/s Read, Waterproof, Shockproof', '5 Years Warranty'),
    ('Noise Isolating Over-Ear Headphones', 'Soft cushioned earcups with foldable headband.', 2999.00, 1999.00, 33, 40.00, 2, 0, '40mm Drivers, 20h Battery, Aux Support', '1 Year Warranty'),
    ('Smart Wi-Fi LED Bulb 9W', 'App & voice controlled RGBWW smart bulb.', 899.00, 599.00, 33, 0.00, 35, 0, '16M Colors, Alexa & Google Home Ready, Schedule', '1 Year Warranty'),
    ('Laptop Sleeve Bag 15.6 inch', 'Water-resistant padded sleeve with front pocket.', 1199.00, 799.00, 33, 40.00, 11, 0, 'Water Resistant, Plush Lining, Smooth Zipper', '6 Months Warranty'),
    ('Multi-Angle Desktop Phone Stand', 'Sturdy foldable mobile & tablet desk stand.', 499.00, 279.00, 44, 0.00, 45, 1, 'Adjustable Height, Anti-Skid Base, Foldable', 'No Warranty')
) AS v(
    name,
    description,
    mrp_price,
    selling_price,
    offer_percent,
    delivery_charge,
    stock,
    best_seller,
    highlights,
    warranty_info
);

