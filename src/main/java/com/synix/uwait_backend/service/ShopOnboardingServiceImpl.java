package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.QrCodeGenerator;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.AdminRepository;
import com.synix.uwait_backend.repository.PaymentProofAuditRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.UserRepository;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.ImageUploadValidator;
import com.synix.uwait_backend.util.PaymentImageValidator;
import com.synix.uwait_backend.util.ShopInputRules;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ShopOnboardingServiceImpl implements ShopOnboardingService{

    /** The pages say "Max 2MB" for the logo and 1MB for the banner. */
    static final long LOGO_MAX_BYTES = 2L * 1024 * 1024;
    static final long BANNER_MAX_BYTES = 1024 * 1024;

    private final AdminNotificationService adminNotificationService;
    private final AdminRepository adminRepo;

    private final ShopRepository shopRepository;
    private final UserRepository userRepository;
    private final SubscriptionService subscriptionService;
   // private final EmailService emailService;
    private final FileStorageService fileStorageService;
    private final PaymentImageValidator paymentImageValidator;
    private final PaymentProofAuditRepository paymentProofAuditRepository;
    private static final String ALPHANUM = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    //smtp email service

    private final EmailNotificationService emailNotificationService;

    private String generatePublicCode() {
        int length = 6;
        StringBuilder sb = new StringBuilder(length);

        for (int i = 0; i < length; i++) {
            sb.append(ALPHANUM.charAt(RANDOM.nextInt(ALPHANUM.length())));
        }
        return sb.toString();
    }

    private Shop getOrCreate(String email) {
        return shopRepository.findByOwner_Email(email)
                .orElseGet(() -> {
                    Shop shop = new Shop();
                    shop.setOwnerEmail(email);
                    shop.setStatus(ShopStatus.DRAFT);
                    shop.setUpiVerified(false);
                    shop.setCreatedAt(LocalDateTime.now());
                    // ⚡ generate public code here
                    shop.setPublicCode(generatePublicCode());
                    return shopRepository.save(shop);
                });
    }

    // Save basic business info
    @Override
    public void saveBusinessInfo(String email, String name, String category, String whatsapp) {

        User owner = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // the same rules as the pages: a clear message instead of saving anything typed
        String cleanName = ShopInputRules.shopName(name);
        String cleanCategory = ShopInputRules.category(category);
        String cleanWhatsapp = ShopInputRules.whatsapp(whatsapp);

        Shop shop = getOrCreate(owner); // ✅ pass USER, not email

        shop.setShopName(cleanName);
        shop.setCategory(cleanCategory);
        shop.setWhatsappNumber(cleanWhatsapp);

        if (shop.getPublicCode() == null) {
            shop.setPublicCode(generatePublicCode());
        }

        shopRepository.save(shop);
    }

    private Shop getOrCreate(User owner) {
        return shopRepository.findByOwner(owner)
                .orElseGet(() -> {
                    Shop shop = new Shop();
                    shop.setOwner(owner);                 // 🔥 REQUIRED
                    shop.setOwnerEmail(owner.getEmail()); // optional
                    shop.setStatus(ShopStatus.DRAFT);
                    return shop;
                });
    }

    @Override
    public void saveAddress(String email, Shop s) {
        Shop shop = getOrCreate(email);
        shop.setFullAddress(s.getFullAddress());
        shop.setArea(s.getArea());
        shop.setCity(s.getCity());
        shop.setPincode(s.getPincode());
        shop.setUpiId(s.getUpiId());
        shopRepository.save(shop);
    }

    @Override
    @Transactional
    public Map<String, String> saveBranding(String email, MultipartFile logo, MultipartFile banner, String bio, String insta) {
        return saveBranding(email, logo, banner, bio, insta, false);
    }

    @Override
    @Transactional
    public Map<String, String> saveBranding(String email, MultipartFile logo, MultipartFile banner, String bio, String insta, Boolean removeBanner) {
        // check everything first, so a wrong value changes nothing (the old logo, banner and text stay)
        String cleanBio = ShopInputRules.bio(bio);
        String cleanInsta = ShopInputRules.instagram(insta);
        if (logo != null && !logo.isEmpty()) {
            ImageUploadValidator.validate(logo, LOGO_MAX_BYTES, false, "Logo");
        }
        if (!Boolean.TRUE.equals(removeBanner) && banner != null && !banner.isEmpty()) {
            ImageUploadValidator.validate(banner, BANNER_MAX_BYTES, false, "Banner image");
        }

        Shop shop = getOrCreate(email);

        // 1. Ensure publicCode exists (QR MUST depend on this)
        if (shop.getPublicCode() == null || shop.getPublicCode().isEmpty()) {
            shop.setPublicCode(generatePublicCode());
        }

        if (logo != null && !logo.isEmpty()) {
            // delete old logo
            if (shop.getLogoPath() != null) {
                fileStorageService.delete(shop.getLogoPath());
            }

            String path = fileStorageService.store(logo, "logos", shop.getPublicCode());
            shop.setLogoPath(path);
        }

        if (Boolean.TRUE.equals(removeBanner)) {
            if (shop.getHeaderBannerUrl() != null) {
                fileStorageService.delete(shop.getHeaderBannerUrl());
                shop.setHeaderBannerUrl(null);
            }
        } else if (banner != null && !banner.isEmpty()) {
            // delete old banner
            if (shop.getHeaderBannerUrl() != null) {
                fileStorageService.delete(shop.getHeaderBannerUrl());
            }

            String bannerPath = fileStorageService.store(banner, "banners", shop.getPublicCode());
            shop.setHeaderBannerUrl(bannerPath);
        }

        shop.setShortBio(cleanBio);
        shop.setInstagramId(cleanInsta);
        shopRepository.save(shop);

        Map<String, String> result = new HashMap<>();
        result.put("logoUrl", shop.getLogoPath() != null ? shop.getLogoPath() : "");
        result.put("bannerUrl", shop.getHeaderBannerUrl() != null ? shop.getHeaderBannerUrl() : "");
        return result;
    }

    @Override
    @Transactional
    public void submitLocation(String email, MultipartFile photo, String gpsLocation) {
        Shop shop = getOrCreate(email);

        if (photo != null && !photo.isEmpty()) {
            if (shop.getShopPhotoPath() != null) {
                fileStorageService.delete(shop.getShopPhotoPath());
            }

            shop.setShopPhotoPath(
                    fileStorageService.store(photo, "shop-photos", shop.getPublicCode())
            );
        }

        shop.setGpsLocation(gpsLocation); // ⭐ SAVE STRING "lat,lng"
        shop.setStatus(ShopStatus.SUBMITTED_FOR_REVIEW);
        shopRepository.save(shop);
    }


    @Override
    public String getUpiLink(String email) {
        Shop shop = getOrCreate(email);
        return "upi://pay?pa=dharanpostmail-1@oksbi" +
                "&pn=thulasidharanp" +
                "&am=1" +
                "&cu=INR" +
                "&tn=VERIFY_SHOP_" + shop.getId();
    }

    @Override
    @Transactional
    public void submitUpiProof(String email, MultipartFile screenshot) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Shop shop = getOrCreate(email);

        if (screenshot == null || screenshot.isEmpty()) {
            throw new IllegalArgumentException("UPI verification screenshot is required");
        }

        PaymentImageValidator.ValidationResult validation = paymentImageValidator.validate(
                screenshot,
                shop.getUpiId(),
                shop.getShopName(),
                null
        );

        if (!validation.isValid()) {
            recordOnboardingAudit(shop, VerificationStatus.REJECTED, validation.getSha256Hash(), 0, validation.getErrorMessage());
            throw new IllegalArgumentException(validation.getErrorMessage());
        }

        if (validation.getSha256Hash() != null
                && shop.getId() != null
                && shopRepository.existsByUpiScreenshotHashAndIdNot(validation.getSha256Hash(), shop.getId())) {
            String dupReason = "Duplicate UPI verification screenshot already used by another shop";
            recordOnboardingAudit(shop, VerificationStatus.REJECTED, validation.getSha256Hash(), 0, dupReason);
            throw new IllegalArgumentException(dupReason);
        }

        if (shop.getUpiScreenshotPath() != null) {
            fileStorageService.delete(shop.getUpiScreenshotPath());
        }

        shop.setUpiScreenshotPath(
                fileStorageService.store(screenshot, "upi-screenshots", shop.getPublicCode())
        );
        shop.setUpiScreenshotHash(validation.getSha256Hash());
        shop.setUpiVerificationStatus(validation.getStatus());
        shop.setUpiVerificationScore(validation.getScore());
        shop.setUpiVerificationNotes(validation.getNotes());

        recordOnboardingAudit(
                shop,
                validation.getStatus(),
                validation.getSha256Hash(),
                validation.getScore(),
                validation.getNotes()
        );

        shop.setStatus(ShopStatus.UPI_VERIFICATION_PENDING);
        shopRepository.save(shop);

        user.setOnboarded(true);
        userRepository.save(user);

        List<Admin> admins = adminRepo.findAll();
        String displayName =
                shop.getPublicCode() != null && !shop.getPublicCode().isBlank()
                        ? shop.getPublicCode()
                        : shop.getShopName();

        for (Admin admin : admins) {
            adminNotificationService.createNotification(
                    admin,
                    "Complete the OP & UPI Verification Submitted",
                    "Shop '" + displayName + "' submitted UPI verification proof.",
                    NotificationSourceType.SHOP_OWNER
            );
        }
    }

    // Activate shop & generate QR code
//    @Override
//    public void activateShop(Long shopId) {
//        Shop shop = shopRepository.findById(shopId)
//                .orElseThrow(() -> new RuntimeException("Shop not found"));
//
//        shop.setUpiVerified(true);
//        subscriptionService.createTrialSubscription(shop);
//        shop.setStatus(ShopStatus.APPROVE);
//        shopRepository.save(shop);
//        generateQrCodeForShop(shop);
//    }

    @Override
    public void activateShop(Shop shop) throws IOException {

        // SAFETY: prevent re-activation
        if (shop.getStatus() == ShopStatus.APPROVE) {
            return;
        }
        shop.setUpiVerified(true);
        shop.setStatus(ShopStatus.APPROVE);

        subscriptionService.createTrialSubscription(shop);
        generateQrCodeForShop(shop);
        // ✅ Welcome + Trial Subscription Email smtp
        emailNotificationService.sendMail(
                shop.getOwnerEmail(),
                " Welcome! Your Shop & Trial Subscription Are Active",
                "Dear " + shop.getShopName() + ",\n\n" +
                        "Congratulations! \n\n" +
                        "Your shop \"" + shop.getShopName() + "\" has been successfully verified and activated.\n\n" +
                        "Trial Subscription Activated\n" +
                        "You have been enrolled in a FREE trial subscription, giving you full access to all premium features.\n\n" +
                        "During this trial, you can:\n" +
                        "• Accept and manage customer orders\n" +
                        "• Add and update products\n" +
                        "• Track payments and settlements\n" +
                        "• Experience all premium tools\n\n" +
                        "We recommend exploring the dashboard to make the most of your trial period.\n\n" +
                        "If you have any questions or need support, our team is always here to help.\n\n" +
                        "Welcome aboard and wish you great success! \n\n" +
                        "Best Regards,\n" +
                        "TheAdvue Qshopn Team"
        );

//        emailService.sendOwnerWelcome(
//                shop.getOwnerEmail(),
//                shop.getShopName()
//        );

        List<Admin> admins = adminRepo.findAll();

        for (Admin admin : admins) {
            adminNotificationService.createNotification(
                    admin,
                    "A Shop Has Been Activated & Trial Subscription Created",
                    "Shop '" + shop.getPublicCode() + "' has been activated and trial subscription created.",
                    NotificationSourceType.SHOP_OWNER
            );
        }

        shopRepository.save(shop);
    }

    // Generate QR code for shop
    @Override
    public void generateQrCodeForShop(Shop shop) {

        // 1. Ensure publicCode exists (QR MUST depend on this)
        if (shop.getPublicCode() == null || shop.getPublicCode().isEmpty()) {
            shop.setPublicCode(generatePublicCode());
        }

        // 2. Optional: generate slug (SEO only)
        if (shop.getSlug() == null || shop.getSlug().isEmpty()) {
            shop.setSlug(
                    shop.getShopName()
                            .toLowerCase()
                            .replaceAll("[^a-z0-9]+", "-")
                            .replaceAll("(^-|-$)", "")
            );
        }

        // 3. QR URL → ALWAYS publicCode
        String shopUrl = "https://" + shop.getPublicCode().toLowerCase() + ".qshopn.com";

        // 4. Generate QR
        byte[] qrImage = QrCodeGenerator.generateQRCode(shopUrl, 300, 300);
        shop.setQrCode(qrImage);

        // 5. Save
        shopRepository.save(shop);
    }

    @Override
    public Map<String, Object> getFullShopOnboardingDetails(String shopCode) {
        Shop shop = shopRepository.findByPublicCode(shopCode).orElse(null);
        if (shop == null) return null;

        Map<String, Object> result = new HashMap<>();
        result.put("shopId", shop.getId());
        result.put("public_code",shop.getPublicCode());
        result.put("ownerEmail", shop.getOwnerEmail());
        result.put("ownerName", shop.getOwner().getFullName());

        result.put("shopName", shop.getShopName());
        result.put("category", shop.getCategory());
        result.put("mobileNumber", shop.getWhatsappNumber());
        result.put("slug", shop.getSlug());
        result.put("fullAddress", shop.getFullAddress());
        result.put("city", shop.getCity());
        result.put("geoLocation", shop.getGpsLocation());
        result.put("createdAt", shop.getCreatedAt());
        result.put("pinCode", shop.getPincode());
        result.put("logoUrl", shop.getLogoPath());
        result.put("bannerUrl", shop.getHeaderBannerUrl());
        result.put("offerBanners", shop.getBannerUrls());
        result.put("shortBio", shop.getShortBio());
        result.put("instagramId", shop.getInstagramId());
        result.put("shopPhotoUrl", shop.getShopPhotoPath());
        result.put("upiVerified", shop.getUpiVerified());
        result.put("upiId",shop.getUpiId());
        result.put("upiScreenshotUrl", shop.getUpiScreenshotPath());
        result.put("upiVerificationStatus", shop.getUpiVerificationStatus());
        result.put("upiVerificationScore", shop.getUpiVerificationScore());
        result.put("upiVerificationNotes", shop.getUpiVerificationNotes());
        result.put("status", shop.getStatus());

        return result;
    }

    private void recordOnboardingAudit(
            Shop shop,
            VerificationStatus status,
            String imageHash,
            int score,
            String notes
    ) {
        PaymentProofAudit audit = new PaymentProofAudit();
        audit.setFlow(PaymentProofFlow.ONBOARDING);
        audit.setStatus(status);
        audit.setShopId(shop.getId());
        audit.setShopName(shop.getShopName());
        audit.setImageHash(imageHash);
        audit.setScore(score);
        audit.setNotes(notes);
        paymentProofAuditRepository.save(audit);
    }
}
